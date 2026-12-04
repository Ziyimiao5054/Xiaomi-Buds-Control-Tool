package dev.mibuds.control.data

import dev.mibuds.control.util.AppLog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Watches the **system** Bluetooth link and reports when a target earbud becomes connected.
 *
 * The app never establishes the audio/ACL connection itself. Three sources are combined because
 * broadcasts alone proved unreliable on MIUI/HyperOS (a connection that happens while the app is
 * backgrounded, or before it starts, produced no callback):
 *
 * 1. `ACTION_ACL_CONNECTED` / `ACTION_ACL_DISCONNECTED` broadcasts;
 * 2. a profile query (A2DP + HEADSET) at start and on [checkNow];
 * 3. a light poll while nothing is attached, which re-runs the profile query when the adapter
 *    reports a connected A2DP/HEADSET profile.
 */
class SystemLinkWatcher(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onTargetConnected: (BluetoothDevice) -> Unit,
    private val onTargetDisconnected: (address: String) -> Unit,
) {
    private val adapter: BluetoothAdapter? =
        (context.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private var registered = false
    private var pollJob: Job? = null
    private var querying = false
    private var queryStartedAt = 0L
    /** 广播线程写、轮询线程读，必须是并发安全的集合。 */
    private val seen = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    val attachedAddresses: Set<String> get() = seen.toSet()

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            // Powering off does not always produce per-device ACL_DISCONNECTED on this ROM.
            // Forget the old attachment before a later ACL_CONNECTED can arrive.
            if (intent?.action == BluetoothAdapter.ACTION_STATE_CHANGED) {
                val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                if (state == BluetoothAdapter.STATE_TURNING_OFF || state == BluetoothAdapter.STATE_OFF) {
                    val detached = seen.toList()
                    seen.clear()
                    querying = false
                    detached.forEach(onTargetDisconnected)
                } else if (state == BluetoothAdapter.STATE_ON) {
                    checkNow()
                }
                return
            }
            val device: BluetoothDevice =
                (intent?.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE) as? BluetoothDevice) ?: return
            val name = runCatching { device.name }.getOrNull()
            AppLog.d(TAG, "broadcast ${intent.action} ${device.address} name=$name target=${BudsDeviceMatcher.isTargetName(name)}")
            when (intent.action) {
                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    if (!BudsDeviceMatcher.isTargetName(name)) return
                    if (seen.add(device.address)) onTargetConnected(device)
                }

                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    if (seen.remove(device.address)) onTargetDisconnected(device.address)
                }
            }
        }
    }

    fun start() {
        if (!registered) {
            val filter = IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
                addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            }
            runCatching {
                ContextCompat.registerReceiver(
                    context,
                    receiver,
                    filter,
                    // Bluetooth broadcasts come from a privileged app with a separate UID.
                    // These ACL and adapter state actions are protected system broadcasts.
                    ContextCompat.RECEIVER_EXPORTED,
                )
            }.onSuccess {
                registered = true
                AppLog.d(TAG, "receiver registered")
            }.onFailure {
                registered = false
                AppLog.e(TAG, "receiver registration failed", it)
            }
        }
        checkNow()
        if (pollJob == null) {
            pollJob = scope.launch(Dispatchers.IO) {
                while (isActive) {
                    delay(POLL_INTERVAL_MS)
                    if (seen.isEmpty()) checkNow()
                }
            }
        }
    }

    fun stop() {
        pollJob?.cancel()
        pollJob = null
        if (registered) {
            runCatching { context.unregisterReceiver(receiver) }
            registered = false
        }
        seen.clear()
    }

    /** Queries A2DP and HEADSET for already-connected matching devices. */
    fun checkNow() {
        val btAdapter = adapter ?: return
        // 上一次查询的回调若没来（适配器切换、系统繁忙），标志会永久卡在 true，
        // 之后再也不 attach。这里加超时兜底。
        if (querying) {
            val waited = android.os.SystemClock.elapsedRealtime() - queryStartedAt
            if (waited < QUERY_TIMEOUT_MS) return
            AppLog.w(TAG, "profile query timed out after ${waited}ms, retrying")
        }
        querying = true
        queryStartedAt = android.os.SystemClock.elapsedRealtime()
        val a2dpState = runCatching {
            btAdapter.getProfileConnectionState(BluetoothProfile.A2DP)
        }.getOrDefault(BluetoothProfile.STATE_DISCONNECTED)
        val headsetState = runCatching {
            btAdapter.getProfileConnectionState(BluetoothProfile.HEADSET)
        }.getOrDefault(BluetoothProfile.STATE_DISCONNECTED)
        AppLog.d(TAG, "checkNow a2dp=$a2dpState headset=$headsetState attached=${seen.size}")

        listOf(BluetoothProfile.A2DP to a2dpState, BluetoothProfile.HEADSET to headsetState)
            .filter { it.second == BluetoothProfile.STATE_CONNECTED }
            .forEach { (profile, _) ->
                val listener = object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(p: Int, proxy: BluetoothProfile) {
                        val connected = runCatching { proxy.connectedDevices }.getOrDefault(emptyList())
                        AppLog.d(TAG, "profile $p connected=${connected.map { it.address + "/" + it.name }}")
                        connected.forEach { device ->
                            if (BudsDeviceMatcher.isTargetName(runCatching { device.name }.getOrNull()) &&
                                seen.add(device.address)
                            ) {
                                AppLog.d(TAG, "attach target ${device.address} ${device.name}")
                                onTargetConnected(device)
                            }
                        }
                        runCatching { btAdapter.closeProfileProxy(p, proxy) }
                        querying = false
                    }

                    override fun onServiceDisconnected(p: Int) {
                        querying = false
                        AppLog.d(TAG, "profile $p disconnected")
                    }
                }
                runCatching { btAdapter.getProfileProxy(context, listener, profile) }
            }

        if (a2dpState != BluetoothProfile.STATE_CONNECTED &&
            headsetState != BluetoothProfile.STATE_CONNECTED
        ) {
            querying = false
        }
    }

    private companion object {
        const val TAG = "BudsLinkWatcher"
        const val POLL_INTERVAL_MS = 4_000L
        const val QUERY_TIMEOUT_MS = 5_000L
    }
}
