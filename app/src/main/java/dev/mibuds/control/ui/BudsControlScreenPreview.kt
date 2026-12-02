package dev.mibuds.control.ui

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import dev.mibuds.control.data.AncMode
import dev.mibuds.control.data.BatterySlot
import dev.mibuds.control.data.BatteryStatus
import dev.mibuds.control.data.BudsUiState
import dev.mibuds.control.data.ConnectionPhase
import dev.mibuds.control.data.Scene
import dev.mibuds.control.data.SoundMode
import dev.mibuds.control.data.TransparencyLevel
import dev.mibuds.control.data.WearState
import dev.mibuds.control.ui.theme.MiBudsTheme

/**
 * Studio previews for the two hero-card branches. Geometry checks are meant to be done against
 * `refs/AndroidUI.skill/zh_cn/assets/previews/` at 411×891.
 */
private fun connectedState(): BudsUiState = BudsUiState(
    connection = ConnectionPhase.Ready,
    deviceName = "REDMI Buds 8 Pro",
    productString = "vela os earbuds",
    macLeft = "24:B2:31:DD:C0:EE",
    macRight = "24:B2:31:DD:C0:EF",
    batteries = mapOf(
        BatterySlot.LEFT to BatteryStatus(100, false),
        BatterySlot.RIGHT to BatteryStatus(100, true),
        BatterySlot.CASE to BatteryStatus(85, false),
    ),
    wear = WearState(rightInCase = true, leftWorn = true),
    ancMode = AncMode.NOISE_CANCELLING,
    ancLevel = 10,
    ancLevelKnown = true,
    transparencyLevel = TransparencyLevel.STANDARD,
    smartAnc = false,
    scene = Scene.OFF,
    adaptiveSound = true,
    soundMode = SoundMode(0x01, 0x01),
    eqCurveHex = "00".repeat(40),
    gestureConfigHex = "0102030405060708",
    longGestureConfigHex = "010203040506",
    extraConfigs = mapOf(0x1E to "0a", 0x47 to "00", 0x5D to "0100"),
)

@Preview(name = "已连接 · 浅色", widthDp = 411, heightDp = 891, showBackground = true)
@Composable
private fun PreviewConnectedLight() {
    MiBudsTheme(dynamicColor = false) {
        BudsControlScreen(state = connectedState(), actions = BudsActions(), onOpenBluetoothSettings = {})
    }
}

@Preview(
    name = "已连接 · 深色",
    widthDp = 411,
    heightDp = 891,
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun PreviewConnectedDark() {
    MiBudsTheme(dynamicColor = false) {
        BudsControlScreen(state = connectedState(), actions = BudsActions(), onOpenBluetoothSettings = {})
    }
}

@Preview(name = "未连接 · 浅色", widthDp = 411, heightDp = 891, showBackground = true)
@Composable
private fun PreviewDisconnected() {
    MiBudsTheme(dynamicColor = false) {
        BudsControlScreen(state = BudsUiState(), actions = BudsActions(), onOpenBluetoothSettings = {})
    }
}

@Preview(name = "连接异常 · 深色", widthDp = 411, heightDp = 891, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewFailed() {
    MiBudsTheme(dynamicColor = false) {
        BudsControlScreen(
            state = BudsUiState(
                connection = ConnectionPhase.Failed,
                lastError = "socket closed by peer",
            ),
            actions = BudsActions(),
            onOpenBluetoothSettings = {},
        )
    }
}
