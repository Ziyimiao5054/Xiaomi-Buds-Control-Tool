package dev.mibuds.control.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import dev.mibuds.control.R
import dev.mibuds.control.data.BudsRepository
import dev.mibuds.control.data.ConnectionPhase
import dev.mibuds.control.permissions.hasConnectPermission
import dev.mibuds.control.util.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Keeps the RFCOMM control channel alive while the app is in the background.
 *
 * The socket lives in [BudsRepository]; this service only exists to hold a foreground
 * `connectedDevice` slot, which is what Android requires for that kind of link.
 */
class BudsControlService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var repository: BudsRepository
    private var idleSince = 0L

    override fun onCreate() {
        super.onCreate()
        repository = BudsRepository.get(this)
        createChannel()
        startInForeground(getString(R.string.notification_title))
        scope.launch {
            repository.state.collectLatest { state ->
                val text = when {
                    state.lastError != null -> state.lastError
                    state.deviceName != null -> "${state.deviceName} · ${state.connection.name}"
                    else -> getString(R.string.notification_title)
                }
                notify(text ?: getString(R.string.notification_title))
                trackIdle(state.connection == ConnectionPhase.Ready)
            }
        }
    }

    /**
     * 长时间没有可用控制通道就自行退出，否则 DAEMON 式的常驻通知会一直挂着。
     */
    private fun trackIdle(connected: Boolean) {
        if (connected) {
            idleSince = 0L
            return
        }
        val now = System.currentTimeMillis()
        if (idleSince == 0L) {
            idleSince = now
            return
        }
        if (now - idleSince >= IDLE_STOP_MS) {
            AppLog.i(TAG, "no earbud attached for ${IDLE_STOP_MS / 60000} min, stopping")
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

    /**
     * A `connectedDevice` foreground service requires BLUETOOTH_CONNECT at run time. Starting it
     * before the user grants that permission throws SecurityException and kills the process, so
     * the call is guarded and the service simply stops instead of taking the app down with it.
     */
    private fun startInForeground(text: String) {
        if (!hasConnectPermission(this)) {
            AppLog.w(TAG, "foreground start skipped: BLUETOOTH_CONNECT not granted")
            stopSelf()
            return
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        } else {
            0
        }
        val started = runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(text), type)
        }
        started.onFailure { error ->
            AppLog.e(TAG, "foreground start failed", error)
            stopSelf()
        }
    }

    private fun notify(text: String) {
        val manager = getSystemService(NotificationManager::class.java)
        runCatching { manager.notify(NOTIFICATION_ID, buildNotification(text)) }
    }

    companion object {
        private const val TAG = "BudsControlService"

        /** 空闲多久后退出前台服务。 */
        private const val IDLE_STOP_MS = 10 * 60 * 1000L
        private const val CHANNEL_ID = "buds_connection"
        private const val NOTIFICATION_ID = 1001
        const val ACTION_STOP = "dev.mibuds.control.action.STOP"

        /**
         * Only starts the service when the permissions its foreground type needs are present:
         * `startForegroundService` commits the process to calling `startForeground` within a few
         * seconds, and that call cannot succeed without them.
         */
        fun start(context: Context) {
            if (!hasConnectPermission(context)) {
                AppLog.w(TAG, "service not started: BLUETOOTH_CONNECT not granted")
                return
            }
            runCatching {
                context.startForegroundService(Intent(context, BudsControlService::class.java))
            }.onFailure { AppLog.e(TAG, "startForegroundService failed", it) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, BudsControlService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }
    }
}
