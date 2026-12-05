package dev.mibuds.control

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.mibuds.control.data.BudsRepository
import dev.mibuds.control.data.FeaturePreferences
import dev.mibuds.control.util.CrashGuard
import dev.mibuds.control.data.TraceExport
import dev.mibuds.control.data.ThemeMode
import dev.mibuds.control.data.ThemePreferences
import dev.mibuds.control.permissions.missingBudsPermissions
import dev.mibuds.control.service.BudsControlService
import dev.mibuds.control.data.UpdateChecker
import dev.mibuds.control.data.ReleaseInfo
import dev.mibuds.control.ui.UpdateDialog
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.mibuds.control.ui.BudsActions
import dev.mibuds.control.ui.BudsControlScreen
import dev.mibuds.control.ui.theme.MiBudsTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        CrashGuard.install(applicationContext)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val themePreferences = remember { ThemePreferences.get(context) }
            val dynamicColor by themePreferences.dynamicColor.collectAsStateWithLifecycle()
            val themeMode by themePreferences.themeMode.collectAsStateWithLifecycle()
            val darkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
            }

            MiBudsTheme(darkTheme = darkTheme, dynamicColor = dynamicColor) {
                // Creating the repository starts the system-link watcher: the app never connects
                // the earbuds itself, it only takes over the control channel once Android has
                // connected them.
                val appVersion = remember {
                    runCatching {
                        context.packageManager.getPackageInfo(context.packageName, 0).versionName
                    }.getOrNull().orEmpty()
                }
                val repository = remember { BudsRepository.get(context) }
                val state by repository.state.collectAsStateWithLifecycle()

                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions(),
                ) {
                    // 授权结果回调后权限才真正生效，此时再启动前台服务，否则首次启动会静默跳过。
                    if (missingBudsPermissions(context).isEmpty()) {
                        runCatching { BudsControlService.start(context) }
                    }
                }

                LaunchedEffect(Unit) {
                    val missing = missingBudsPermissions(context)
                    if (missing.isNotEmpty()) permissionLauncher.launch(missing)
                    runCatching { BudsControlService.start(context) }
                }

                // 启动即检查一次更新；失败静默处理，不打扰使用。
                var pendingUpdate by remember { mutableStateOf<ReleaseInfo?>(null) }
                LaunchedEffect(Unit) {
                    val release = UpdateChecker.latestRelease() ?: return@LaunchedEffect
                    if (UpdateChecker.shouldNotify(
                            release = release,
                            installedAtMillis = UpdateChecker.installedAt(context),
                            currentVersion = appVersion,
                            dismissedAtMillis = UpdateChecker.dismissedAt(context),
                        )
                    ) {
                        pendingUpdate = release
                    }
                }
                pendingUpdate?.let { release ->
                    UpdateDialog(
                        release = release,
                        currentVersion = appVersion,
                        onDownload = {
                            val target = release.apkUrl ?: release.htmlUrl
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse(target))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }
                            UpdateChecker.dismiss(context, release)
                            pendingUpdate = null
                        },
                        onDismiss = {
                            UpdateChecker.dismiss(context, release)
                            pendingUpdate = null
                        },
                    )
                }

                val featurePreferences = remember { FeaturePreferences(context) }
                val hiddenFeatures by featurePreferences.hidden.collectAsStateWithLifecycle()

                val actions = remember(repository) {
                    BudsActions(
                        setAncMode = repository::setAncMode,
                        setAncLevel = repository::setAncLevel,
                        setTransparencyLevel = repository::setTransparencyLevel,
                        setSmartAnc = repository::setSmartAnc,
                        setScene = repository::setScene,
                        setAdaptiveSound = repository::setAdaptiveSound,
                        setMultipoint = repository::setMultipoint,
                        setSoundMode = repository::setSoundMode,
                        setSoundPreset = repository::setSoundPreset,
                        setEqGain = repository::setEqGain,
                        setEqGains = repository::setEqGains,
                        resetEq = repository::resetEq,
                        setGesture = repository::setGesture,
                        toggleLongPressCycle = repository::toggleLongPressCycle,
                        setAudioMode = repository::setAudioMode,
                        setHeadTracking = repository::setHeadTracking,
                        setFindBuds = repository::setFindBuds,
                        refreshConfigs = repository::refreshConfigs,
                        sweepConfigs = repository::sweepConfigs,
                        clearMessages = repository::clearTransientMessages,
                    )
                }

                BudsControlScreen(
                    state = state,
                    actions = actions,
                    onOpenBluetoothSettings = { openBluetoothSettings(context) },
                    appVersion = appVersion,
                    onExportTrace = { TraceExport.share(context, state, appVersion) },
                    hiddenFeatures = hiddenFeatures,
                    onFeatureVisibilityChange = featurePreferences::setVisible,
                    themeMode = themeMode,
                    onThemeModeChange = themePreferences::setThemeMode,
                    dynamicColorEnabled = dynamicColor,
                    onDynamicColorChange = themePreferences::setDynamicColor,
                )
            }
        }
    }
}

/** Connection is the system's job, so the app only offers a shortcut to the system UI. */
private fun openBluetoothSettings(context: Context) {
    runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
}
