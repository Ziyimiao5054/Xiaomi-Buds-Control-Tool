package dev.mibuds.control.transport

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.util.Log
import dev.mibuds.control.util.AppLog
import dev.mibuds.control.protocol.BudsFrame
import dev.mibuds.control.protocol.BudsMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.IOException
import java.util.UUID

/**
 * Independent RFCOMM byte pipe, derived from captures + RE report (§2).
 *
 * The Xiaomi control channel is a **Bluetooth Classic serial port**, not a BLE GATT service:
 * the buds advertise the vendor UUID `0000fd2d-…` in their SDP record. Android's standard
 * socket API opens that serial service. The earbuds must be bonded for SDP to resolve.
 */
class BudsLink(
    private val scope: CoroutineScope,
    private val onMessage: (BudsMessage) -> Unit,
    private val onClosed: (cause: Throwable?) -> Unit,
    private val uuid: UUID = CONTROL_UUID,
) {
    @Volatile private var socket: BluetoothSocket? = null
    @Volatile private var stream: BudsStream? = null
    private var readJob: Job? = null

    @Volatile
    private var closed = false

    suspend fun open(device: BluetoothDevice) = withContext(Dispatchers.IO) {
        close()
        closed = false
        val socket = connectWithRetry(device)
        currentCoroutineContext().ensureActive()
        if (closed) {
            socket.close()
            throw CancellationException("Control channel was closed during connect")
        }
        AppLog.d("BudsLink", "socket connected to ${device.address}")
        this@BudsLink.socket = socket
        val pipe = BudsStream(socket.inputStream, socket.outputStream, { socket.close() }, onClosed)
        stream = pipe
        val accumulator = BudsFrame.Accumulator()
        readJob = scope.launch(Dispatchers.IO) {
            pipe.read { bytes ->
                ChannelTrace.rx(bytes)
                accumulator.feed(bytes).forEach { message ->
                    if (pipe.isOpen) {
                        // One malformed frame must not tear the session down.
                        runCatching { onMessage(message) }
                            .onFailure { AppLog.w("BudsLink", "dropped frame: ${it.message}") }
                    }
                }
            }
        }
    }

    /**
     * SDP for the vendor UUID only resolves while the earbuds are awake (out of the case or
     * lid open); a sleeping pair answers with `SDP ... FAILURE` and `connect()` throws.
     * Retry a few times, secure channel first, then the insecure one.
     */
    private suspend fun connectWithRetry(device: BluetoothDevice): BluetoothSocket {
        var lastError: IOException? = null
        for (attempt in 0 until CONNECT_ATTEMPTS) {
            if (attempt > 0) delay(CONNECT_BACKOFF_MS * attempt)
            for (insecure in listOf(false, true)) {
                currentCoroutineContext().ensureActive()
                if (closed) throw CancellationException("Control channel closed")
                try {
                    val candidate = if (insecure) {
                        device.createInsecureRfcommSocketToServiceRecord(uuid)
                    } else {
                        device.createRfcommSocketToServiceRecord(uuid)
                    }
                    socket = candidate
                    if (closed) {
                        candidate.close()
                        throw CancellationException("Control channel closed")
                    }
                    return try {
                        candidate.connect()
                        candidate
                    } catch (e: IOException) {
                        runCatching { candidate.close() }
                        lastError = e
                        continue
                    }
                } catch (e: IOException) {
                    lastError = e
                }
            }
        }
        throw IOException(
            "SDP 未找到控制服务：耳机可能还在充电盒里或已休眠（已重试 $CONNECT_ATTEMPTS 次）",
            lastError,
        )
    }

    fun send(bytes: ByteArray) {
        val pipe = stream?.takeIf { it.isOpen } ?: return
        AppLog.d("BudsLink", "tx " + bytes.joinToString("") { "%02x".format(it) })
        ChannelTrace.tx(bytes)
        pipe.send(bytes)
    }

    fun close() {
        closed = true
        stream?.close()
        stream = null
        readJob?.cancel()
        readJob = null
        runCatching { socket?.close() }
        socket = null
    }

    companion object {
        /** Vendor serial-port UUID advertised by Xiaomi / Redmi earbuds. */
        val CONTROL_UUID: UUID = UUID.fromString("0000fd2d-0000-1000-8000-00805f9b34fb")

        private const val CONNECT_ATTEMPTS = 3
        private const val CONNECT_BACKOFF_MS = 900L
    }
}
