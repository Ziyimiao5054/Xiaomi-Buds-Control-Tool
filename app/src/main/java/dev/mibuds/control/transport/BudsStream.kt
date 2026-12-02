package dev.mibuds.control.transport

import java.io.InputStream
import java.io.OutputStream

/** Owns one serial stream pair. Failure revokes writes before notifying its owner. */
internal class BudsStream(
    private val input: InputStream,
    private val output: OutputStream,
    private val closeResource: () -> Unit,
    private val onClosed: (Throwable?) -> Unit,
) {
    @Volatile private var closed = false
    val isOpen: Boolean get() = !closed

    fun send(bytes: ByteArray) {
        try {
            synchronized(this) {
                if (closed) return
                output.write(bytes)
                output.flush()
            }
        } catch (error: Exception) {
            finish(error)
        }
    }

    fun read(onChunk: (ByteArray) -> Unit) {
        val buffer = ByteArray(1024)
        try {
            while (!closed) {
                val size = input.read(buffer)
                if (size < 0) {
                    finish(null)
                    return
                }
                if (size > 0 && !closed) onChunk(buffer.copyOf(size))
            }
        } catch (error: Exception) {
            finish(error)
        }
    }

    private fun finish(cause: Throwable?) {
        if (revoke()) {
            runCatching(closeResource)
            onClosed(cause)
        }
    }

    fun close() {
        if (revoke()) runCatching(closeResource)
    }

    private fun revoke(): Boolean = synchronized(this) {
        if (closed) false else { closed = true; true }
    }
}
