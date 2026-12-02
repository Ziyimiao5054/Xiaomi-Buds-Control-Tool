package dev.mibuds.control.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import dev.mibuds.control.transport.ChannelTrace
import dev.mibuds.control.util.AppLog
import dev.mibuds.control.util.CrashGuard
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Writes a support dump and hands it to the system share sheet.
 *
 * The point is to let someone on another earbud model send back what the app actually saw, without
 * developer options or root: device identity, the decoded summary and the raw serial traffic.
 */
object TraceExport {

    fun share(context: Context, state: BudsUiState, appVersion: String) {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val file = File(context.getExternalFilesDir(null) ?: context.filesDir, "mibuds-trace-$stamp.txt")
        runCatching { file.writeText(buildDump(state, appVersion)) }
            .onFailure { return }
        ChannelTrace.note("trace exported to ${file.name}")

        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        }.getOrNull() ?: return

        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "MiBuds Control 调试日志")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(
                Intent.createChooser(share, "导出调试日志").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /**
     * `logcat` for this process only: without the READ_LOGS permission the command may return
     * nothing, which is fine — the in-app ring above already holds our own messages.
     */
    private fun readOwnLogcat(): String = runCatching {
        val process = ProcessBuilder("logcat", "-d", "-t", "400", "-v", "time").redirectErrorStream(true).start()
        val text = process.inputStream.bufferedReader().readText()
        process.waitFor()
        text.lineSequence().filter { it.contains("mibuds") }.take(400).joinToString("\n")
    }.getOrElse { "（不可用：${it.javaClass.simpleName}）" }.ifBlank { "（无）" }

    private fun buildDump(state: BudsUiState, appVersion: String): String = buildString {
        appendLine("MiBuds Control 调试日志")
        appendLine("版本: ${appVersion.ifBlank { "未知" }}")
        appendLine("时间: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
        appendLine("设备名: ${state.deviceName ?: "—"}")
        appendLine("地址: ${state.address ?: "—"}")
        appendLine("产品串: ${state.productString ?: "—"}")
        appendLine("固件版本: ${state.firmwareVersion ?: "—"}")
        appendLine("连接状态: ${state.connection}")
        appendLine("模式: ${state.ancMode.label}  档位: ${state.ancLevel}  已知: ${state.ancLevelKnown}")
        appendLine("场景: ${state.scene?.label ?: "—"}  智能降噪: ${state.smartAnc}")
        appendLine("空间音频: ${state.audioMode?.label ?: "—"}  头部追踪: ${state.headTracking}")
        appendLine("音效预设: ${state.soundPreset?.label ?: "—"}")
        appendLine("均衡: ${state.eqGains?.joinToString(",") ?: "—"}")
        appendLine("手势: ${state.gestures?.values?.joinToString("; ") { "${it.type.label} L=${it.left} R=${it.right}" } ?: "—"}")
        appendLine("长按掩码: ${state.longPressMask?.let { "L=${it.first} R=${it.second}" } ?: "—"}")
        appendLine("最近错误: ${state.lastError ?: "—"}")
        appendLine()
        appendLine("== 未识别配置项（id → 原始字节）==")
        if (state.extraConfigs.isEmpty()) {
            appendLine("(无)")
        } else {
            state.extraConfigs.forEach { (id, hex) -> appendLine("0x%02X: %s".format(id, hex)) }
        }
        appendLine()
        appendLine("== 控制通道收发（${ChannelTrace.size()} 行）==")
        appendLine(ChannelTrace.dump())
        appendLine()
        val crashes = CrashGuard.reports()
        appendLine("== 崩溃记录（磁盘上 ${crashes.size} 份）==")
        if (crashes.isEmpty()) {
            appendLine("(无)")
        } else {
            CrashGuard.latestText()?.let { appendLine(it) } ?: appendLine("(读取失败)")
        }
        appendLine()
        appendLine("== 应用日志（${AppLog.size()} 行）==")
        appendLine(AppLog.dump())
        appendLine()
        appendLine("== 系统日志（本进程，尽力而为）==")
        appendLine(readOwnLogcat())
    }
}
