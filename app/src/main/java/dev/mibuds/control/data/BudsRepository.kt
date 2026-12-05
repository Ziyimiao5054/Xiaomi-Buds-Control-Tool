package dev.mibuds.control.data

import dev.mibuds.control.util.AppLog
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.util.Log
import dev.mibuds.control.protocol.BudsMessage
import dev.mibuds.control.session.BudsSession
import dev.mibuds.control.transport.BudsLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CancellationException

/**
 * Owns the control session, but never the Bluetooth link itself.
 *
 * Connection policy: the user connects the earbuds in **system** Bluetooth settings;
 * [SystemLinkWatcher] reports when a matching earbud is up, and only then does this repository
 * open the RFCOMM control channel and hand it to [BudsSession]. When the system link drops, the
 * channel is closed. The app therefore never initiates pairing or profile connection.
 */
class BudsRepository private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val session = BudsSession(scope = scope)
    private var link: BudsLink? = null
    private var attachedAddress: String? = null
    private var targetDevice: BluetoothDevice? = null
    private val connectionLock = Any()
    private var generation = 0L
    private var openJob: Job? = null
    private var retryJob: Job? = null
    private var handshakeJob: Job? = null

    val state: StateFlow<BudsUiState> = session.state

    private val watcher = SystemLinkWatcher(
        context = appContext,
        scope = scope,
        onTargetConnected = { device -> attachTo(device) },
        onTargetDisconnected = { address -> detachFrom(address) },
    )

    init {
        watcher.start()
    }

    @SuppressLint("MissingPermission")
    private fun attachTo(device: BluetoothDevice): Unit = synchronized(connectionLock) {
        if (attachedAddress == device.address && link != null) return
        detach()
        attachedAddress = device.address
        targetDevice = device
        openChannel(device, 0)
    }

    @SuppressLint("MissingPermission")
    private fun openChannel(device: BluetoothDevice, attempt: Int) {
        val ticket = ++generation

        val newLink = BudsLink(
            scope = scope,
            onMessage = { message -> synchronized(connectionLock) {
                if (generation == ticket) session.handle(message)
            } },
            onClosed = { cause ->
                channelFailed(ticket, device, attempt, cause)
            },
        )
        link = newLink
        session.attach(newLink::send)
        openJob = scope.launch {
            runCatching { newLink.open(device) }
                // The handshake starts only once the socket streams exist (BudsLink.send drops
                // frames before that), and only because the system already connected the earbuds.
                .onSuccess {
                    synchronized(connectionLock) {
                        if (ticket == generation) {
                            // The name is read from the Bluetooth stack on every attach: it is not a
                            // constant, and a different earbud must not inherit the previous one.
                            val label = deviceLabel(device)
                            AppLog.d("BudsRepository", "control channel open, handshaking with $label")
                            session.onConnected(label, device.address)
                            startHandshakeWatchdog(ticket, device, attempt)
                        } else newLink.close()
                    }
                }
                .onFailure { error ->
                    if (error !is CancellationException) channelFailed(ticket, device, attempt, error)
                }
        }
    }

    /**
     * 握手超时兜底：套接字建立后耳机若不回应，会话会一直停在 Handshaking，
     * 既没有错误提示也没有重连。超过时限就按通道失败处理。
     */
    private fun startHandshakeWatchdog(ticket: Long, device: BluetoothDevice, attempt: Int) {
        handshakeJob?.cancel()
        handshakeJob = scope.launch {
            delay(HANDSHAKE_TIMEOUT_MS)
            val ready = state.value.connection == ConnectionPhase.Ready
            if (!ready) {
                AppLog.w("BudsRepository", "handshake timed out after ${HANDSHAKE_TIMEOUT_MS}ms")
                channelFailed(ticket, device, attempt, java.io.IOException("握手超时"))
            }
        }
    }

    /** Bluetooth name of the connected earbud, falling back to the system alias. */
    @SuppressLint("MissingPermission")
    private fun deviceLabel(device: BluetoothDevice): String? =
        runCatching { device.name }.getOrNull()
            ?: runCatching { device.alias }.getOrNull()
            ?: device.address

    private fun channelFailed(ticket: Long, device: BluetoothDevice, attempt: Int, cause: Throwable?): Unit =
        synchronized(connectionLock) {
            if (ticket != generation) return
            val failedGeneration = ++generation
            AppLog.w("BudsRepository", "control channel closed (attempt $attempt): ${cause?.message ?: "EOF"}")
            session.detach()
            link?.close()
            link = null
            session.onDisconnected(cause?.message?.takeIf { it.isNotBlank() } ?: "耳机已关闭控制通道")
            retryJob?.cancel()
            // Re-handshaking costs a full query burst, so back off further on every attempt: the
            // earbuds drop an idle control channel, and hammering them hides UI actions.
            if (attachedAddress == device.address) {
                // 三次退避用尽后不再放弃：耳机可能只是暂时忙，挂一个长周期重试继续尝试。
                val giveUp = attempt >= REOPEN_DELAYS_MS.size
                val wait = if (giveUp) LONG_RETRY_MS else REOPEN_DELAYS_MS[attempt]
                retryJob = scope.launch {
                    delay(wait)
                    synchronized(connectionLock) {
                        if (generation == failedGeneration &&
                            device.address in watcher.attachedAddresses && attachedAddress == device.address
                        ) {
                            val nextAttempt = if (giveUp) 0 else attempt + 1
                            AppLog.d("BudsRepository", "reopening control channel, attempt $nextAttempt")
                            openChannel(device, nextAttempt)
                        }
                    }
                }
            }
        }

    private fun detachFrom(address: String): Unit = synchronized(connectionLock) {
        if (attachedAddress != address) return
        detach()
        session.onDisconnected(null)
    }

    private fun detach() {
        ++generation
        retryJob?.cancel()
        retryJob = null
        handshakeJob?.cancel()
        handshakeJob = null
        openJob?.cancel()
        openJob = null
        session.detach()
        link?.close()
        link = null
        attachedAddress = null
        targetDevice = null
    }

    /** Refresh is also the retry action: a failed session requires a fresh socket + handshake. */
    /** Control-centre helpers: each one reads the current state and applies the next value. */
    /** Tile toggle: noise cancelling on/off only. */
    fun toggleAncMode() {
        val next = ModeCycles.nextAncToggle(state.value.ancMode)
        AppLog.d("BudsRepository", "toggleAncMode -> $next")
        session.setAncMode(next)
    }

    /** Tile toggle: commuting scene on/off. */
    fun toggleScene() {
        val next = ModeCycles.nextSceneToggle(state.value.scene)
        AppLog.d("BudsRepository", "toggleScene -> $next")
        session.setScene(next)
    }

    fun cycleSoundPreset() = session.setSoundPreset(ModeCycles.nextSoundPreset(state.value.soundPreset))

    /**
     * Runs [action] as soon as the control channel is up.
     *
     * A tile tap can arrive while the process is only just starting, so the action has to wait for
     * the handshake instead of being dropped; the caller renders the intended result immediately.
     */
    fun runWhenConnected(timeoutMs: Long = CONNECT_WAIT_MS, action: (BudsRepository) -> Unit) {
        if (state.value.connection == ConnectionPhase.Ready) {
            action(this)
            return
        }
        scope.launch {
            val ready = withTimeoutOrNull(timeoutMs) {
                state.first { it.connection == ConnectionPhase.Ready }
            }
            if (ready == null) {
                AppLog.w("BudsRepository", "action dropped: control channel not ready")
            } else {
                AppLog.d("BudsRepository", "queued action running (channel ready)")
                action(this@BudsRepository)
            }
        }
    }

    /**
     * Head tracking only works under Xiaomi spatial audio, so enabling it switches the mode first;
     * switching to Dolby later turns tracking off again inside the session.
     */
    fun setHeadTrackingWithExclusive(enabled: Boolean) {
        if (enabled && state.value.audioMode != AudioMode.XIAOMI) {
            session.setAudioMode(AudioMode.XIAOMI)
        }
        session.setHeadTracking(enabled)
    }

    fun refreshConfigs() = synchronized(connectionLock) {
        if (state.value.connection == ConnectionPhase.Ready && link != null) {
            session.refreshConfigs()
        } else {
            val device = targetDevice
            if (device != null && device.address in watcher.attachedAddresses) {
                detach()
                attachedAddress = device.address
                targetDevice = device
                openChannel(device, 0)
            } else watcher.checkNow()
        }
    }

    fun setAncMode(mode: AncMode) = session.setAncMode(mode)

    fun setAncLevel(level: Int) = session.setAncLevel(level)

    fun setTransparencyLevel(level: TransparencyLevel) = session.setTransparencyLevel(level)

    fun setSmartAnc(enabled: Boolean) = session.setSmartAnc(enabled)

    fun setScene(scene: Scene) = session.setScene(scene)

    fun setAdaptiveSound(enabled: Boolean) = session.setAdaptiveSound(enabled)

    fun setMultipoint(enabled: Boolean) = session.setMultipoint(enabled)

    fun setSoundMode(mode: SoundMode) = session.setSoundMode(mode)

    fun setSoundPreset(preset: SoundPreset) = session.setSoundPreset(preset)

    fun setEqGain(index: Int, gainDb: Int) = session.setEqGain(index, gainDb)

    fun setEqGains(gains: List<Int>) = session.setEqGains(gains)

    fun resetEq() = session.resetEq()

    fun setGesture(type: GestureType, ear: Ear, action: GestureAction) =
        session.setGesture(type, ear, action)

    fun toggleLongPressCycle(ear: Ear, bit: Int) = session.toggleLongPressCycle(ear, bit)

    fun setAudioMode(mode: AudioMode) = session.setAudioMode(mode)

    fun setHeadTracking(enabled: Boolean) = session.setHeadTracking(enabled)

    fun setFindBuds(start: Boolean) = session.setFindBuds(start)

    /** Discovery helper for other models: ask every configuration id and keep the answers. */
    fun sweepConfigs() = session.sweepConfigs()

    fun clearTransientMessages() = session.clearTransientMessages()

    /** Debug hook: feed a synthetic frame (screenshot/preview or replay path). */
    fun injectMessage(message: BudsMessage) = session.handle(message)

    companion object {
        /** Backoff per reopen attempt; the earbuds close an idle control channel by themselves. */
        private val REOPEN_DELAYS_MS = longArrayOf(2_000, 6_000, 20_000)

        /** How long a tile tap waits for the channel to come up before giving up. */
        private const val CONNECT_WAIT_MS = 20_000L

        /** 握手不应超过这个时间，超过即视为失败并进入重连退避。 */
        private const val HANDSHAKE_TIMEOUT_MS = 4_000L

        /** 退避用尽后的长周期重试间隔。 */
        private const val LONG_RETRY_MS = 60_000L

        @Volatile
        private var instance: BudsRepository? = null

        fun get(context: Context): BudsRepository =
            instance ?: synchronized(this) {
                instance ?: BudsRepository(context).also { instance = it }
            }
    }
}
