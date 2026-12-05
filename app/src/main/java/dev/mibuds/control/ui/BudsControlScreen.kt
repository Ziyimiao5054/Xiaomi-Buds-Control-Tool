@file:OptIn(
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalLayoutApi::class,
)

package dev.mibuds.control.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.draw.alpha
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import androidx.compose.ui.draw.blur
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith

import androidx.compose.foundation.clickable
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialShapes
import androidx.activity.compose.BackHandler
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.Image
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.navigation.compose.rememberNavController
import androidx.navigation.compose.composable
import androidx.navigation.compose.NavHost
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import dev.mibuds.control.data.Ear
import dev.mibuds.control.data.Feature
import dev.mibuds.control.data.ThemeMode
import android.net.Uri
import android.content.Intent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import dev.mibuds.control.R
import dev.mibuds.control.ui.theme.readableOn
import androidx.compose.material3.Slider
import androidx.compose.ui.draw.rotate
import dev.mibuds.control.data.Eq
import dev.mibuds.control.data.SoundPreset
import dev.mibuds.control.data.GestureAction
import dev.mibuds.control.data.GestureBinding
import dev.mibuds.control.data.GestureType
import dev.mibuds.control.data.LongPressMask
import dev.mibuds.control.data.AncLevels
import dev.mibuds.control.ui.theme.isDarkSurface
import dev.mibuds.control.protocol.ConfigIds
import dev.mibuds.control.data.AncMode
import dev.mibuds.control.data.AudioMode
import dev.mibuds.control.data.BatteryStatus
import dev.mibuds.control.data.BudsUiState
import dev.mibuds.control.data.ConnectionPhase
import dev.mibuds.control.data.ReleaseInfo
import dev.mibuds.control.data.Scene
import dev.mibuds.control.data.TransparencyLevel
import kotlin.math.roundToInt

private data class NavItem(
    val label: String,
    val icon: ImageVector? = null,
    val painter: Painter? = null,
)

/**
 * Destinations behind the native navigation bar:
 * 64 dp capsule, 32 dp radius, `surfaceContainerHighest`, 6 dp shadow, 24 dp side margins and
 * 20 dp above the system navigation inset. Selected item is a `primary` pill with icon + label;
 * unselected items are icons only.
 */
@Composable
fun BudsControlScreen(
    state: BudsUiState,
    actions: BudsActions,
    onOpenBluetoothSettings: () -> Unit,
    modifier: Modifier = Modifier,
    appVersion: String = "",
    onExportTrace: () -> Unit = {},
    hiddenFeatures: Set<Feature> = emptySet(),
    onFeatureVisibilityChange: (Feature, Boolean) -> Unit = { _, _ -> },
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onThemeModeChange: (ThemeMode) -> Unit = {},
    dynamicColorEnabled: Boolean = true,
    onDynamicColorChange: (Boolean) -> Unit = {},
) {
    var selectedTab by rememberSaveable { mutableStateOf(0) }
    val titles = listOf("耳机控制", "音效", "设置")
    val navController = rememberNavController()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val snackbarHostState = remember { SnackbarHostState() }
    val pageSpatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val pageEffects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    // 页面转场统一用固定时长：弹簧曲线在不同起始条件下会给出不同手感，
    // 这里固定成同一份（较快的那一档），保证顶部与滚动后表现一致。
    val navFade = tween<Float>(durationMillis = 180, easing = FastOutSlowInEasing)
    val navSlide = tween<IntOffset>(durationMillis = 180, easing = FastOutSlowInEasing)

    LaunchedEffect(state.lastError, state.lastEvent) {
        val message = state.lastError ?: state.lastEvent ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        actions.clearMessages()
    }

    // 单一导航宿主：返回栈、页面转场与预见性返回都由库负责，
    // 页面里不再手写 gesture.progress、位移或缩放。
    NavHost(
        navController = navController,
        startDestination = ROUTE_MAIN,
        // 转场期间会露出宿主底色，必须用主题色，否则显示窗口的白色默认背景。
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer),
        enterTransition = {
            slideInHorizontally(navSlide) { width -> width / 5 } + fadeIn(navFade)
        },
        exitTransition = {
            slideOutHorizontally(navSlide) { width -> -width / 12 } + fadeOut(navFade)
        },
        popEnterTransition = {
            slideInHorizontally(navSlide) { width -> -width / 12 } + fadeIn(navFade)
        },
        popExitTransition = {
            slideOutHorizontally(navSlide) { width -> width / 5 } + fadeOut(navFade)
        },
    ) {
        composable(ROUTE_MAIN) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    LargeFlexibleTopAppBar(
                        title = { TypewriterTitle(text = titles[selectedTab]) },
                        scrollBehavior = scrollBehavior,
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                        actions = {
                            IconButton(onClick = actions.refreshConfigs) {
                                Icon(Icons.Filled.Refresh, contentDescription = "重新读取设备配置")
                            }
                        },
                    )
                },
                contentWindowInsets = WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                ),
            ) { padding ->
                Box(Modifier.fillMaxSize()) {
                    val pageModifier = Modifier.fillMaxSize().padding(padding)
                    // Fade-through between related tabs: outgoing page shrinks to 92 %, incoming
                    // grows back from 92 % (no cross-fade of unrelated pages).
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = {
                            (fadeIn(pageEffects) + scaleIn(pageSpatial, initialScale = 0.92f))
                                .togetherWith(
                                    fadeOut(pageEffects) + scaleOut(pageSpatial, targetScale = 0.92f),
                                )
                        },
                        label = "page",
                    ) { tab ->
                        when (tab) {
                            0 -> HomePage(
                                state,
                                actions,
                                onOpenBluetoothSettings,
                                hiddenFeatures,
                                pageModifier,
                            )
                            1 -> SoundPage(state, actions, hiddenFeatures, pageModifier)
                            else -> SettingsPage(
                                state = state,
                                actions = actions,
                                appVersion = appVersion,
                                onOpenGestures = { navController.navigate(ROUTE_GESTURES) },
                                onExportTrace = onExportTrace,
                                        hiddenFeatures = hiddenFeatures,
                                onFeatureVisibilityChange = onFeatureVisibilityChange,
                                themeMode = themeMode,
                                onThemeModeChange = onThemeModeChange,
                                dynamicColorEnabled = dynamicColorEnabled,
                                onDynamicColorChange = onDynamicColorChange,
                                modifier = pageModifier,
                            )
                        }
                    }

                    AppNavigationBar(
                        selectedIndex = selectedTab,
                        onSelect = { selectedTab = it },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }

        composable(ROUTE_GESTURES) {
            // 由本页自己消费返回：不依赖 NavHost 的预测性预览，避免滚动后落到库的默认缩放转场。
            BackHandler(enabled = true) { navController.popBackStack() }
            GestureSettingsScreen(
                state = state,
                actions = actions,
                onBack = { navController.popBackStack() },
            )
        }
    }
}

private const val ROUTE_MAIN = "main"
private const val ROUTE_GESTURES = "gestures"
// ---------------------------------------------------------------------------------------
// Top bar title
// ---------------------------------------------------------------------------------------

/**
 * Types the destination title in: the previous title is deleted character by character, then the
 * new one is typed from zero. Total is bounded to roughly the 150 + 90 ms the plain fade used, so
 * it reads as a motion accent rather than a wait.
 */
@Composable
private fun TypewriterTitle(text: String) {
    var shown by remember { mutableStateOf(text) }
    var started by remember { mutableStateOf(false) }
    val alpha = remember { Animatable(1f) }
    val focus = remember { Animatable(0f) }

    LaunchedEffect(text) {
        if (!started) {
            // First composition must land sharp: the focus animation only runs on title changes.
            started = true
            shown = text
            alpha.snapTo(1f)
            focus.snapTo(1f)
            return@LaunchedEffect
        }
        // Outgoing title leaves softly as a whole.
        alpha.animateTo(0f, tween(90, easing = FastOutSlowInEasing))
        shown = ""
        alpha.snapTo(1f)
        focus.snapTo(0f)

        // Incoming title materialises: characters land on an eased cadence while the line itself
        // comes into focus (alpha + blur), so the reveal reads as soft rather than mechanical.
        val typeMillis = (text.length * 34).coerceAtMost(150)
        val typeSpec = tween<Float>(typeMillis, easing = FastOutSlowInEasing)
        coroutineScope {
            launch {
                val cursor = Animatable(0f)
                cursor.animateTo(text.length.toFloat(), typeSpec) {
                    shown = text.take(value.toInt())
                }
                shown = text
            }
            launch { focus.animateTo(1f, typeSpec) }
        }
        focus.snapTo(1f)
    }

    Text(
        text = shown,
        modifier = Modifier
            .alpha(alpha.value)
            .graphicsLayer { this.alpha = 0.35f + 0.65f * focus.value }
            .blur(((1f - focus.value) * 4f).dp),
    )
}

// ---------------------------------------------------------------------------------------
// Pages
// ---------------------------------------------------------------------------------------

@Composable
private fun HomePage(
    state: BudsUiState,
    actions: BudsActions,
    onOpenBluetoothSettings: () -> Unit,
    hiddenFeatures: Set<Feature>,
    modifier: Modifier,
) {
    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StatusHeroCard(state = state, onClick = onOpenBluetoothSettings)
        AmbientControls(state = state, actions = actions, hiddenFeatures = hiddenFeatures)
    }
}

/** Icon in front of each ambient mode: the owner-supplied Material Symbols for that state. */
private fun modeIconRes(mode: AncMode): Int = when (mode) {
    AncMode.OFF -> R.drawable.ic_noise_control_off
    AncMode.NOISE_CANCELLING -> R.drawable.ic_noise_aware
    AncMode.TRANSPARENCY -> R.drawable.ic_hearing
}

/** Icon in front of each commuting scene: airplane, subway, and the "off" symbol. */
private fun sceneIconRes(scene: Scene): Int = when (scene) {
    Scene.OFF -> R.drawable.ic_noise_control_off
    Scene.AIRPLANE -> R.drawable.ic_travel
    Scene.TRANSIT -> R.drawable.ic_subway
}

/** Icon in front of each transparency preset; 标准 reuses the 通透 symbol. */
private fun levelIconRes(level: TransparencyLevel): Int = when (level) {
    TransparencyLevel.STANDARD -> R.drawable.ic_hearing
    TransparencyLevel.VOICE -> R.drawable.ic_voice_boost
    TransparencyLevel.AMBIENT -> R.drawable.ic_environment
}

@Composable
private fun AmbientControls(state: BudsUiState, actions: BudsActions, hiddenFeatures: Set<Feature>) {
    val sizeSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    val offsetSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val fadeSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = ListItemDefaults.colors().containerColor,
        ) {
            Column(Modifier.padding(16.dp)) {
                val modes = listOf(AncMode.OFF, AncMode.NOISE_CANCELLING, AncMode.TRANSPARENCY)
                val controlsEnabled = state.ambientControlsEnabled
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        // 耳机在盒里或模式未读到时整体变灰，且不高亮任何一项。
                        .alpha(if (controlsEnabled) 1f else 0.38f),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    modes.forEachIndexed { index, mode ->
                        val selected = controlsEnabled && state.ancMode == mode
                        ToggleButton(
                            checked = selected,
                            onCheckedChange = { if (it && controlsEnabled) actions.setAncMode(mode) },
                            shapes = groupItemShapes(index, modes.size),
                            modifier = Modifier.weight(1f),
                            enabled = controlsEnabled && !state.ambientControlsLocked,
                        ) {
                            Icon(
                                painter = painterResource(modeIconRes(mode)),
                                contentDescription = null,
                                modifier = Modifier.size(ToggleButtonDefaults.IconSize),
                            )
                            Spacer(Modifier.width(ToggleButtonDefaults.IconSpacing))
                            Text(mode.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                // 档位区：三种模式共用一个 AnimatedContent，高度用 SizeTransform 从旧高度平滑过渡到
                // 新高度（不叠放、不预留空白；关闭时收到 0）。内容在动画盒里垂直居中。
                AnimatedContent(
                    targetState = state.ancMode,
                    modifier = Modifier.alpha(if (controlsEnabled) 1f else 0.38f),
                    transitionSpec = {
                        (fadeIn(fadeSpec) + slideInVertically(offsetSpec) { h -> -h / 6 })
                            .togetherWith(fadeOut(fadeSpec) + slideOutVertically(offsetSpec) { h -> h / 6 })
                            .using(SizeTransform(clip = true) { _, _ -> sizeSpec })
                    },
                    label = "level-area",
                ) { mode ->
                            when (mode) {
                                AncMode.NOISE_CANCELLING -> Column {
                                    Spacer(Modifier.height(16.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("降噪档位", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            if (state.ancLevelKnown) AncLevels.describe(state.ancLevel) else "未读到",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    val editable = state.ancLevelEditable
                                    var draft by remember(state.ancLevel) {
                                        mutableStateOf(state.ancLevel.toFloat())
                                    }
                                    androidx.compose.material3.Slider(
                                        value = draft,
                                        onValueChange = { draft = it },
                                        onValueChangeFinished = { actions.setAncLevel(draft.roundToInt()) },
                                        valueRange = AncLevels.MIN.toFloat()..AncLevels.MAX.toFloat(),
                                        steps = AncLevels.MAX - AncLevels.MIN - 1,
                                        enabled = editable,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        listOf(
                                            "轻 ${AncLevels.LIGHT}",
                                            "均衡 ${AncLevels.BALANCED}",
                                            "深度 ${AncLevels.DEEP}",
                                        ).forEach {
                                            Text(
                                                it,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    if (!editable) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            when {
                                                state.bothBudsInCase -> "耳机在盒中，降噪由耳机接管"
                                                state.bothBudsOffEar -> "耳机已摘下，戴上后可调整"
                                                state.smartAnc -> "智能降噪开启，档位锁定"
                                                else -> "设备未就绪"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }

                                AncMode.TRANSPARENCY -> Column {
                                    Spacer(Modifier.height(16.dp))
                                    Text(
                                        "通透档位",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    val levels = TransparencyLevel.entries
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                                    ) {
                                        levels.forEachIndexed { index, level ->
                                            val selected = state.transparencyLevel == level
                                            ToggleButton(
                                                checked = selected,
                                                onCheckedChange = { if (it) actions.setTransparencyLevel(level) },
                                                shapes = groupItemShapes(index, levels.size),
                                                modifier = Modifier.weight(1f),
                                                enabled = !state.ambientControlsLocked,
                                            ) {
                                                // 4-character labels ("人声增强") must not ellipsize inside a
                                                // third of the width, so this row runs a smaller icon and type
                                                // scale than the mode row above it.
                                                Icon(
                                                    painter = painterResource(levelIconRes(level)),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    text = level.label,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                )
                                            }
                                        }
                                    }
                                }

                                AncMode.OFF -> Spacer(Modifier.height(0.dp))
                            }
                }

                // 智能降噪：只在降噪模式下有意义，所以跟着档位区一起展开/收起。
                AnimatedVisibility(
                    visible = state.ancMode == AncMode.NOISE_CANCELLING &&
                        Feature.SMART_ANC !in hiddenFeatures,
                    enter = fadeIn(fadeSpec) + expandVertically(sizeSpec, expandFrom = Alignment.Top),
                    exit = fadeOut(fadeSpec) + shrinkVertically(sizeSpec, shrinkTowards = Alignment.Bottom),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("智能降噪", style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (state.smartAnc) {
                                    "已开启：手动档位由耳机接管"
                                } else {
                                    "按环境自动调整，开启后档位锁定"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.smartAnc,
                            onCheckedChange = { actions.setSmartAnc(it) },
                            thumbContent = {
                                Icon(
                                    imageVector = if (state.smartAnc) Icons.Filled.Check else Icons.Filled.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize),
                                )
                            },
                        )
                    }
                }
            }
        }

        // 通勤场景（可在设置 → 功能显示里隐藏）。
        if (Feature.COMMUTE_SCENE !in hiddenFeatures) Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = ListItemDefaults.colors().containerColor,
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "通勤场景",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                val scenes = Scene.entries
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    scenes.forEachIndexed { index, scene ->
                        val selected = state.scene == scene
                        ToggleButton(
                            checked = selected,
                            onCheckedChange = { if (it) actions.setScene(scene) },
                            shapes = groupItemShapes(index, scenes.size),
                            modifier = Modifier.weight(1f),
                        ) {
                            // Four-character labels ("公交地铁") must not ellipsize inside a third
                            // of the card width, so this row uses the compact icon and type scale.
                            Icon(
                                painter = painterResource(sceneIconRes(scene)),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = scene.label,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "开启场景会强制关闭降噪，关闭时耳机恢复原模式",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
@Composable
private fun SoundPage(
    state: BudsUiState,
    actions: BudsActions,
    hiddenFeatures: Set<Feature>,
    modifier: Modifier,
) {
    val sizeSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    val fadeSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 112.dp),
    ) {
        Text(
            text = "音效",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
        )
        val soundRows = listOf(
            Feature.ADAPTIVE_SOUND,
            Feature.SPATIAL_AUDIO,
            Feature.HEAD_TRACKING,
            Feature.SOUND_PRESET,
        ).filter { it !in hiddenFeatures }
        val soundRowCount = soundRows.size
        var soundSlot = 0
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            if (Feature.ADAPTIVE_SOUND !in hiddenFeatures) SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(soundSlot++, soundRowCount),
                onClick = { actions.setAdaptiveSound(!state.adaptiveSound) },
                supportingContent = { Text("根据环境与佩戴状态自动调整听感") },
                trailingContent = {
                    Switch(
                        checked = state.adaptiveSound,
                        onCheckedChange = null,
                        thumbContent = {
                            Icon(
                                imageVector = if (state.adaptiveSound) Icons.Filled.Check else Icons.Filled.Close,
                                contentDescription = null,
                                modifier = Modifier.size(SwitchDefaults.IconSize),
                            )
                        },
                    )
                },
                content = { Text("自适应听感") },
            )
            if (Feature.SPATIAL_AUDIO !in hiddenFeatures) Box {
                var audioMenuOpen by remember { mutableStateOf(false) }
                SegmentedListItem(
                    shapes = ListItemDefaults.segmentedShapes(soundSlot++, soundRowCount),
                    onClick = { audioMenuOpen = true },
                    supportingContent = { Text("在杜比与小米空间音频之间切换") },
                    trailingContent = {
                        Text(
                            state.audioMode?.label ?: "未读取",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    content = { Text("空间音频") },
                )
                // Anchor the popup at the row's trailing edge so it opens toward the right.
                Box(Modifier.align(Alignment.BottomEnd).padding(top = 56.dp)) {
                    DropdownMenu(
                        expanded = audioMenuOpen,
                        onDismissRequest = { audioMenuOpen = false },
                        shape = MaterialTheme.shapes.large,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        AudioMode.selectable.forEach { mode ->
                            val selected = state.audioMode == mode
                            DropdownMenuItem(
                                text = { Text(mode.label) },
                                onClick = {
                                    audioMenuOpen = false
                                    actions.setAudioMode(mode)
                                },
                                trailingIcon = {
                                    if (selected) {
                                        Icon(Icons.Filled.Check, contentDescription = null)
                                    }
                                },
                                colors = MenuDefaults.itemColors(
                                    trailingIconColor = MaterialTheme.colorScheme.primary,
                                ),
                            )
                        }
                    }
                }
            }
            if (Feature.HEAD_TRACKING !in hiddenFeatures) SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(soundSlot++, soundRowCount),
                onClick = {
                    if (state.headTrackingAvailable) {
                        actions.setHeadTracking(!(state.headTracking ?: false))
                    }
                },
                enabled = state.headTrackingAvailable,
                supportingContent = {
                    Text(
                        if (state.headTrackingAvailable) {
                            "转动头部时保持声音方向固定"
                        } else {
                            "仅小米空间音频下可用"
                        },
                    )
                },
                trailingContent = {
                    Switch(
                        checked = state.headTracking == true,
                        onCheckedChange = null,
                        enabled = state.headTrackingAvailable,
                        thumbContent = {
                            Icon(
                                imageVector = if (state.headTracking == true) Icons.Filled.Check else Icons.Filled.Close,
                                contentDescription = null,
                                modifier = Modifier.size(SwitchDefaults.IconSize),
                            )
                        },
                    )
                },
                content = { Text("头部追踪") },
            )
            if (Feature.SOUND_PRESET !in hiddenFeatures) Box {
                var presetMenuOpen by remember { mutableStateOf(false) }
                SegmentedListItem(
                    shapes = ListItemDefaults.segmentedShapes(soundSlot++, soundRowCount),
                    onClick = { presetMenuOpen = true },
                    supportingContent = { Text("选择预设，或切到自定义手调十段均衡") },
                    trailingContent = {
                        Text(
                            state.soundPreset?.label ?: "未读取",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    content = { Text("音效模式") },
                )
                // Same popup shape/anchor as the spatial-audio menu above.
                Box(Modifier.align(Alignment.BottomEnd).padding(top = 56.dp)) {
                    DropdownMenu(
                        expanded = presetMenuOpen,
                        onDismissRequest = { presetMenuOpen = false },
                        shape = MaterialTheme.shapes.large,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        SoundPreset.entries.forEach { preset ->
                            val selected = state.soundPreset == preset
                            DropdownMenuItem(
                                text = { Text(preset.label) },
                                onClick = {
                                    presetMenuOpen = false
                                    actions.setSoundPreset(preset)
                                },
                                trailingIcon = {
                                    if (selected) {
                                        Icon(Icons.Filled.Check, contentDescription = null)
                                    }
                                },
                                colors = MenuDefaults.itemColors(
                                    trailingIconColor = MaterialTheme.colorScheme.primary,
                                ),
                            )
                        }
                    }
                }
            }
        }

        // 自定义曲线：只在预设切到「自定义」时展开，动画与档位区同一套 spec。
        AnimatedVisibility(
            visible = state.soundPreset == SoundPreset.CUSTOM && Feature.EQUALIZER !in hiddenFeatures,
            enter = fadeIn(fadeSpec) + expandVertically(sizeSpec, expandFrom = Alignment.Top),
            exit = fadeOut(fadeSpec) + shrinkVertically(sizeSpec, shrinkTowards = Alignment.Bottom),
        ) {
            Column {
                Spacer(Modifier.height(12.dp))
                EqCurveCard(state = state, actions = actions)
            }
        }

    }
}


/**
 * Separate screen for touch gestures: every gesture kind is configured per earbud, and the
 * long-press noise cycle is edited for the selected side. Reached from Settings.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GestureSettingsScreen(
    state: BudsUiState,
    actions: BudsActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gestures = state.gestures
    var side by rememberSaveable { mutableStateOf(Ear.LEFT) }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        topBar = {
            TopAppBar(
                title = { Text("触控") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
        contentWindowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
        ),
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
        ) {
            if (gestures == null) {
                Text(
                    "耳机尚未返回手势设置。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
                return@Column
            }

            GestureType.entries.forEach { type ->
                Text(
                    text = type.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    Ear.entries.forEachIndexed { index, ear ->
                        val binding = gestures[type]
                        val current = if (ear == Ear.LEFT) binding?.leftAction else binding?.rightAction
                        Box {
                            var menuOpen by remember { mutableStateOf(false) }
                            SegmentedListItem(
                                shapes = ListItemDefaults.segmentedShapes(index, Ear.entries.size),
                                onClick = { menuOpen = true },
                                trailingContent = {
                                    Text(
                                        current?.label ?: "未读取",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                },
                                content = { Text(ear.label) },
                            )
                            Box(Modifier.align(Alignment.BottomEnd).padding(top = 56.dp)) {
                                DropdownMenu(
                                    expanded = menuOpen,
                                    onDismissRequest = { menuOpen = false },
                                    shape = MaterialTheme.shapes.large,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                ) {
                                    GestureType.actionsFor(type).forEach { action ->
                                        DropdownMenuItem(
                                            text = { Text(action.label) },
                                            onClick = {
                                                menuOpen = false
                                                actions.setGesture(type, ear, action)
                                            },
                                            trailingIcon = {
                                                if (current == action) {
                                                    Icon(Icons.Filled.Check, contentDescription = null)
                                                }
                                            },
                                            colors = MenuDefaults.itemColors(
                                                trailingIconColor = MaterialTheme.colorScheme.primary,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val holdAction = gestures[GestureType.HOLD]
            val showCycle = holdAction != null && (
                holdAction.left == GestureAction.NOISE_CONTROL.wire ||
                    holdAction.right == GestureAction.NOISE_CONTROL.wire
                )
            val mask = state.longPressMask
            if (showCycle && mask != null) {
                Spacer(Modifier.height(20.dp))
                Text(
                    text = "长按切换范围",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
                )
                SingleChoiceSegmentedRow(side, onSelect = { side = it })
                Spacer(Modifier.height(8.dp))
                val currentMask = if (side == Ear.LEFT) mask.first else mask.second
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    listOf(
                        Triple("关闭", LongPressMask.OFF, LongPressMask.hasOff(currentMask)),
                        Triple("降噪", LongPressMask.ANC, LongPressMask.hasAnc(currentMask)),
                        Triple("通透", LongPressMask.TRANSPARENCY, LongPressMask.hasTransparency(currentMask)),
                    ).forEachIndexed { index, (label, bit, on) ->
                        SegmentedListItem(
                            shapes = ListItemDefaults.segmentedShapes(index, 3),
                            onClick = { actions.toggleLongPressCycle(side, bit) },
                            trailingContent = {
                                Switch(
                                    checked = on,
                                    onCheckedChange = null,
                                    thumbContent = {
                                        Icon(
                                            imageVector = if (on) Icons.Filled.Check else Icons.Filled.Close,
                                            contentDescription = null,
                                            modifier = Modifier.size(SwitchDefaults.IconSize),
                                        )
                                    },
                                )
                            },
                            content = { Text(label) },
                        )
                    }
                }
            }
        }
    }
}


/**
 * 更新提示：标题取 Release 标题，正文是该 Release 的介绍。
 * 正文固定最大高度并可滚动，避免长文把弹窗顶出屏幕。
 */
@Composable
fun UpdateDialog(
    release: ReleaseInfo,
    currentVersion: String,
    onDownload: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(release.title.ifBlank { "发现新版本" }, style = MaterialTheme.typography.titleLarge)
                Text(
                    "当前版本 " + currentVersion.ifBlank { "未知" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            val body = release.body.ifBlank { "该版本没有提供更新内容。" }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(body, style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = { TextButton(onClick = onDownload) { Text("前往下载") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("稍后") } },
    )
}
/**
 * 硬编码的更新日志，文案按仓库约定书写：一条一个问题，句末统一「…的问题」。
 */
private object Changelog {
    val added = listOf(
        "双设备连接开关与说明",
    )

    val fixed = listOf(
        "“手势”页面返回动画在向下滑动后始终异常的问题",
    )
}
@Composable
private fun ChangelogSection(version: String) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("更新日志", style = MaterialTheme.typography.titleMedium)
            Text(
                version.ifBlank { "未知" },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        ChangelogGroup("新增", Changelog.added)
        ChangelogGroup("修复", Changelog.fixed)

    }
}

@Composable
private fun ChangelogGroup(title: String, items: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        items.forEach { line ->
            Text(
                "· $line",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** Feature visibility: noise cancelling and transparency are fixed, everything else can be hidden. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FeatureVisibilitySheet(
    hiddenFeatures: Set<Feature>,
    onChange: (Feature, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("显示内容", style = MaterialTheme.typography.headlineSmall)
            Text(
                "关闭某项后，对应的卡片或开关会从界面上移除；设置本身不会被改写。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                Feature.entries.forEachIndexed { index, feature ->
                    val visible = feature !in hiddenFeatures
                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(index, Feature.entries.size),
                        onClick = { onChange(feature, !visible) },
                        trailingContent = {
                            Switch(
                                checked = visible,
                                onCheckedChange = null,
                                thumbContent = {
                                    Icon(
                                        imageVector = if (visible) Icons.Filled.Check else Icons.Filled.Close,
                                        contentDescription = null,
                                        modifier = Modifier.size(SwitchDefaults.IconSize),
                                    )
                                },
                            )
                        },
                        content = { Text(feature.label) },
                    )
                }
            }
        }
    }
}

/** Left / right selector used by the long-press cycle section. */
@Composable
private fun SingleChoiceSegmentedRow(selected: Ear, onSelect: (Ear) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        Ear.entries.forEachIndexed { index, ear ->
            ToggleButton(
                checked = ear == selected,
                onCheckedChange = { if (it) onSelect(ear) },
                shapes = groupItemShapes(index, Ear.entries.size),
                modifier = Modifier.weight(1f),
            ) {
                Text(ear.label, maxLines = 1)
            }
        }
    }
}

/**
 * Ten-band equaliser. Material has no vertical slider, so each Material3 slider is rotated by
 * −90°: the track turns vertical and its thumb becomes the thin horizontal grab the design calls
 * for. Values are integer dB, snapped, and every drag resends the whole curve.
 */
@Composable
private fun EqCurveCard(state: BudsUiState, actions: BudsActions) {
    var drafts by remember(state.eqGains) { mutableStateOf(state.eqGains ?: Eq.flat()) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("自定义均衡器", style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = { actions.resetEq() }) { Text("重置") }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Eq.FREQUENCIES.forEachIndexed { index, frequency ->
                    val gain = drafts.getOrElse(index) { 0 }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (gain > 0) "+$gain" else "$gain",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        EqBandSlider(
                            gain = gain,
                            onGainChange = { value ->
                                if (value != drafts.getOrElse(index) { 0 }) {
                                    drafts = drafts.toMutableList().also { it[index] = value }
                                }
                            },
                            onGainCommitted = { actions.setEqGain(index, drafts.getOrElse(index) { 0 }) },
                        )
                        Text(
                            text = eqFreqLabel(frequency),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/**
 * A single band: vertical track with the active part filled from the bottom and a thin horizontal
 * grab, matching the design. Material has no vertical slider, and rotating a horizontal one would
 * only rotate its drawing — pointer input would stay horizontal, which is why a rotated Slider
 * could only ever move one step. This owns the pointer mapping instead.
 */
@Composable
private fun EqBandSlider(
    gain: Int,
    onGainChange: (Int) -> Unit,
    onGainCommitted: () -> Unit,
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.surfaceVariant
    val thumbColor = MaterialTheme.colorScheme.onSurfaceVariant
    var heightPx by remember { mutableStateOf(1f) }

    fun valueAt(y: Float): Int {
        val fraction = (1f - (y / heightPx).coerceIn(0f, 1f))
        val span = Eq.MAX_GAIN - Eq.MIN_GAIN
        return Eq.coerce(Eq.MIN_GAIN + (fraction * span).roundToInt())
    }

    Box(
        modifier = Modifier
            .width(26.dp)
            .height(132.dp)
            .onSizeChanged { heightPx = it.height.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onGainChange(valueAt(offset.y))
                    onGainCommitted()
                }
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { offset -> onGainChange(valueAt(offset.y)) },
                    onDragEnd = { onGainCommitted() },
                    onDragCancel = { onGainCommitted() },
                ) { change, _ ->
                    onGainChange(valueAt(change.position.y))
                    change.consume()
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val trackWidth = 4.dp.toPx()
            val thumbHeight = 6.dp.toPx()
            val thumbWidth = size.width
            val centerX = size.width / 2f
            val span = (Eq.MAX_GAIN - Eq.MIN_GAIN).toFloat()
            val fraction = ((gain - Eq.MIN_GAIN) / span).coerceIn(0f, 1f)
            val thumbY = size.height * (1f - fraction)

            drawRoundRect(
                color = inactiveColor,
                topLeft = Offset(centerX - trackWidth / 2f, 0f),
                size = Size(trackWidth, size.height),
                cornerRadius = CornerRadius(trackWidth / 2f),
            )
            drawRoundRect(
                color = activeColor,
                topLeft = Offset(centerX - trackWidth / 2f, thumbY),
                size = Size(trackWidth, (size.height - thumbY).coerceAtLeast(0f)),
                cornerRadius = CornerRadius(trackWidth / 2f),
            )
            drawRoundRect(
                color = thumbColor,
                topLeft = Offset(0f, thumbY - thumbHeight / 2f),
                size = Size(thumbWidth, thumbHeight),
                cornerRadius = CornerRadius(thumbHeight / 2f),
            )
        }
    }
}

private fun eqFreqLabel(hz: Int): String =
    if (hz >= 1000) "${hz / 1000}K" else "$hz"

@Composable
private fun SettingsPage(
    state: BudsUiState,
    actions: BudsActions,
    appVersion: String,
    onOpenGestures: () -> Unit,
    onExportTrace: () -> Unit,
    hiddenFeatures: Set<Feature>,
    onFeatureVisibilityChange: (Feature, Boolean) -> Unit,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    dynamicColorEnabled: Boolean,
    onDynamicColorChange: (Boolean) -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 112.dp),
    ) {
        Text(
            text = "设备",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
        )
        val multipoint = state.multipoint
        Box(Modifier.fillMaxWidth()) {
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(0, 1),
                onClick = { if (multipoint != null) actions.setMultipoint(multipoint != true) },
                supportingContent = {
                    Text(
                        when (multipoint) {
                            null -> "未读取到当前状态"
                            true -> "已开启：可同时连接两台设备"
                            false -> "已关闭：仅连接当前设备"
                        },
                        modifier = Modifier.padding(end = 64.dp),
                    )
                },
                content = { Text("双设备连接", modifier = Modifier.padding(end = 64.dp)) },
            )
            Switch(
                checked = multipoint == true,
                onCheckedChange = null,
                enabled = multipoint != null,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 16.dp),
                thumbContent = {
                    Icon(
                        imageVector = if (multipoint == true) Icons.Filled.Check else Icons.Filled.Close,
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize),
                    )
                },
            )
        }
        Text(
            "打开开关，连接第一个设备后长按耳机底部按钮直到机身LED白光闪烁，" +
                "绑定第二台设备（此时第一台设备断开为正常行为），后将第一台设备重新连接即可使用双设备。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
        )

        Spacer(Modifier.height(20.dp))
        Text(
            text = "外观",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            // 深色模式：与音效模式同一套下拉菜单。
            Box(Modifier.fillMaxWidth()) {
                var themeMenuOpen by remember { mutableStateOf(false) }
                SegmentedListItem(
                    shapes = ListItemDefaults.segmentedShapes(0, 2),
                    onClick = { themeMenuOpen = true },
                    supportingContent = { Text("跟随系统设置，或强制使用深色 / 浅色") },
                    trailingContent = {
                        Text(
                            themeMode.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    content = { Text("深色模式") },
                )
                Box(Modifier.align(Alignment.BottomEnd).padding(top = 56.dp)) {
                    DropdownMenu(
                        expanded = themeMenuOpen,
                        onDismissRequest = { themeMenuOpen = false },
                        shape = MaterialTheme.shapes.large,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            DropdownMenuItem(
                                text = { Text(mode.label) },
                                onClick = {
                                    themeMenuOpen = false
                                    onThemeModeChange(mode)
                                },
                                trailingIcon = {
                                    if (themeMode == mode) {
                                        Icon(Icons.Filled.Check, contentDescription = null)
                                    }
                                },
                                colors = MenuDefaults.itemColors(
                                    trailingIconColor = MaterialTheme.colorScheme.primary,
                                ),
                            )
                        }
                    }
                }
            }

            // The switch is overlaid so it stays vertically centred; the text keeps a matching right
            // inset so a wrapped line never runs underneath it.
            Box(Modifier.fillMaxWidth()) {
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(1, 2),
                onClick = { onDynamicColorChange(!dynamicColorEnabled) },
                supportingContent = {
                    Text(
                        if (dynamicColorEnabled) {
                            "使用壁纸取色（Android 12+），关闭后改用品牌 Primary95"
                        } else {
                            "已关闭：使用品牌 Primary95 配色"
                        },
                        modifier = Modifier.padding(end = 64.dp),
                    )
                },
                content = {
                    Text("跟随系统取色", modifier = Modifier.padding(end = 64.dp))
                },
            )
            Switch(
                checked = dynamicColorEnabled,
                onCheckedChange = null,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 16.dp),
                thumbContent = {
                    Icon(
                        imageVector = if (dynamicColorEnabled) Icons.Filled.Check else Icons.Filled.Close,
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize),
                    )
                },
            )
            }
        }

        Spacer(Modifier.height(20.dp))
        Text(
            text = "功能显示",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
        )
        var featuresOpen by remember { mutableStateOf(false) }
        Box(Modifier.fillMaxWidth()) {
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(0, 1),
                onClick = { featuresOpen = true },
                supportingContent = {
                    Text(
                        "在不支持某些功能的旧耳机上，可隐藏对应的卡片与开关",
                        modifier = Modifier.padding(end = 64.dp),
                    )
                },
                content = { Text("自定义显示内容", modifier = Modifier.padding(end = 64.dp)) },
            )
            // 箭头用覆盖层放在垂直中线，避免跟随多行文字贴顶。
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 16.dp),
            )
        }
        if (featuresOpen) {
            FeatureVisibilitySheet(
                hiddenFeatures = hiddenFeatures,
                onChange = onFeatureVisibilityChange,
                onDismiss = { featuresOpen = false },
            )
        }

        if (Feature.FIND_BUDS !in hiddenFeatures) {
        Spacer(Modifier.height(20.dp))
        Text(
            text = "找回耳机",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(0, 2),
                onClick = { actions.setFindBuds(true) },
                supportingContent = { Text("让耳机响铃，便于找回") },
                content = { Text("查找耳机") },
            )
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(1, 2),
                onClick = { if (state.findingBuds) actions.setFindBuds(false) },
                enabled = state.findingBuds,
                supportingContent = {
                    Text(if (state.findingBuds) "响铃中，点此停止" else "未在查找，先点上方「查找耳机」")
                },
                content = { Text("停止查找") },
            )
        }
        }

        Spacer(Modifier.height(20.dp))
        if (Feature.GESTURES !in hiddenFeatures) {
        Text(
            text = "触控",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
        )
        Box(Modifier.fillMaxWidth()) {
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(0, 1),
                onClick = onOpenGestures,
                supportingContent = {
                    Text(
                        "分别设置左右耳的单击、双击、三击、长按与滑动",
                        modifier = Modifier.padding(end = 64.dp),
                    )
                },
                content = { Text("手势", modifier = Modifier.padding(end = 64.dp)) },
            )
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 16.dp),
            )
        }
        }

        Spacer(Modifier.height(20.dp))
        Text(
            text = "诊断",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(0, 2),
                onClick = actions.sweepConfigs,
                supportingContent = { Text("向耳机询问所有配置项，未识别的会写进导出日志") },
                content = { Text("扫描配置项") },
            )
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(1, 2),
                onClick = onExportTrace,
            supportingContent = { Text("把控制通道的收发记录保存为文件，便于反馈问题") },
            trailingContent = {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
                content = { Text("导出调试日志") },
            )
        }

        Spacer(Modifier.height(20.dp))
        Text(
            text = "关于",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
        )
        var aboutOpen by remember { mutableStateOf(false) }
        SegmentedListItem(
            shapes = ListItemDefaults.segmentedShapes(0, 1),
            onClick = { aboutOpen = true },
            supportingContent = { Text("版本信息、许可与项目主页") },
            trailingContent = {
                Text(
                    appVersion.ifBlank { "—" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            content = { Text("关于本应用") },
        )
        if (aboutOpen) {
            AboutSheet(appVersion = appVersion, onDismiss = { aboutOpen = false })
        }
    }
}

/**
 * About sheet: version, licence and the project home. Everything stays local — the app never
 * uploads anything — so the sheet also states that in one line.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AboutSheet(appVersion: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val projectUrl = "https://github.com/Ziyimiao5054/Xiaomi-Buds-Control-Tool"
    var licencesOpen by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 顶部图标：ic_launcher 是 adaptive-icon，painterResource 读不了，
            // 这里用矢量前景 + 品牌底色自己拼一个。
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(64.dp)
                    .clip(MaterialTheme.shapes.large)
                    .background(colorResource(R.color.ic_launcher_background)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = "小米耳机控制",
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("小米耳机控制", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "版本 " + appVersion.ifBlank { "未知" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Text(
                "一款 MIT 开源的小米耳机控制软件。",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "非小米官方产品，名称与界面中的「小米」「REDMI」仅用于说明所适用的产品对象，与小米、红米无隶属或背书关系。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ChangelogSection(appVersion)

            OutlinedButton(
                onClick = { licencesOpen = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("开源许可")
            }

            OutlinedButton(
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(projectUrl)).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            },
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("打开项目主页")
            }

            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("关闭") }
        }
    }

    if (licencesOpen) {
        LicencesSheet(onDismiss = { licencesOpen = false })
    }
}

private data class LicenceEntry(val name: String, val licence: String, val note: String)

private val LICENCED_COMPONENTS = listOf(
    LicenceEntry(
        "AndroidX / Jetpack Compose",
        "Apache License 2.0",
        "material3、ui、foundation、activity、lifecycle、core",
    ),
    LicenceEntry("Kotlin / kotlinx.coroutines", "Apache License 2.0", "JetBrains s.r.o."),
    LicenceEntry(
        "Material Symbols",
        "Apache License 2.0",
        "界面图标与项目 logo（noise_aware、hearing、travel、subway、graphic_eq 等）",
    ),
)

/** Licence list: every shipped component plus the project's own MIT grant. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LicencesSheet(onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("开源许可", style = MaterialTheme.typography.headlineSmall)
            Text(
                "本应用包含以下第三方组件，按各自许可证使用。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            LICENCED_COMPONENTS.forEach { entry ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(entry.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                        entry.licence,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        entry.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                "协议实现来自实机抓包与逆向分析，为独立实现；未包含任何第三方实现的源码。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("关闭") }
        }
    }
}

// ---------------------------------------------------------------------------------------
// Navigation bar (native Material 3 NavigationBar + NavigationBarItem).
// ---------------------------------------------------------------------------------------

@Composable
private fun AppNavigationBar(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = listOf(
        NavItem(label = "主页", icon = Icons.Filled.Home),
        NavItem(label = "音效", painter = painterResource(R.drawable.ic_equalizer)),
        NavItem(label = "设置", icon = Icons.Filled.Settings),
    )

    NavigationBar(
        modifier = modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 0.dp,
    ) {
        items.forEachIndexed { index, item ->
            NavigationBarItem(
                selected = index == selectedIndex,
                onClick = { onSelect(index) },
                icon = {
                    if (item.icon != null) {
                        Icon(item.icon, contentDescription = item.label)
                    } else {
                        Icon(
                            painter = requireNotNull(item.painter),
                            contentDescription = item.label,
                        )
                    }
                },
                label = { Text(item.label) },
            )
        }
    }
}

// ---------------------------------------------------------------------------------------
// Status hero card — the one product-specific surface the design system mandates.
// ---------------------------------------------------------------------------------------

@Composable
private fun StatusHeroCard(state: BudsUiState, onClick: () -> Unit) {
    val ready = state.connection == ConnectionPhase.Ready
    // The card stays a rounded box; a MD3E burst sits where the decorative rings used to be.
    val heroShape = RoundedCornerShape(28.dp)
    val accentShape = MaterialShapes.SoftBurst.toShape()
    // 深色模式：卡片取纯黑，装饰形状用主题色（深色），文字取 onSurface；
    // 浅色模式维持原来的主题色底 + onPrimary 字。
    val darkScheme = MaterialTheme.colorScheme.surface.isDarkSurface()
    val heroContainer = when {
        ready && darkScheme -> Color.Black
        ready -> MaterialTheme.colorScheme.primary
        darkScheme -> MaterialTheme.colorScheme.surfaceContainerLowest
        else -> MaterialTheme.colorScheme.surfaceBright
    }
    val heroContent = when {
        ready && darkScheme -> MaterialTheme.colorScheme.onSurface
        ready -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val accentColor = if (ready) {
        if (darkScheme) {
            // 黑底上用主题色的深色形状，保持「形状可见但不发白」。
            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f)
        }
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    }
    val outlineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
    val rotation = remember { Animatable(-120f) }
    val spatialFloat = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(Unit) {
        rotation.animateTo(0f, animationSpec = spatialFloat)
    }

    if (ready) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(heroShape)
                .clickable(onClick = onClick),
            shape = heroShape,
            color = heroContainer,
            contentColor = heroContent,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 188.dp)
                    .drawBehind { drawAccentPolygon(accentShape, accentColor, rotation.value) }
                    .padding(22.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                val chipColors = AssistChipDefaults.assistChipColors(
                    containerColor = Color.Transparent,
                    labelColor = MaterialTheme.colorScheme.onSurface.readableOn(heroContainer),
                )
                // 芯片原本是纯透明，压在装饰形状上时边缘分辨不出来，这里补一圈描边。
                val chipBorder = BorderStroke(1.dp, heroContent.copy(alpha = 0.35f))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    // 换行后的行间距默认偏大，收紧一半。
                    verticalArrangement = Arrangement.spacedBy((-6).dp),
                ) {
                    AssistChip(
                        onClick = {},
                        label = { Text(state.deviceName ?: "未知型号") },
                        colors = chipColors,
                        border = chipBorder,
                    )
                    if (state.batteries.isNotEmpty()) {
                        AssistChip(
                            onClick = {},
                            // 电量不允许换行：去掉「电量」文字，改用闪电图标 + 纯数值。
                            label = {
                                Text(
                                    batterySummary(state),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Clip,
                                )
                            },
                            colors = chipColors,
                            border = chipBorder,
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(R.drawable.ic_battery_charging),
                                    contentDescription = "电量",
                                    modifier = Modifier.size(AssistChipDefaults.IconSize),
                                )
                            },
                        )
                    }
                    state.scene?.takeIf { it != Scene.OFF }?.let {
                        AssistChip(
                            onClick = {},
                            label = { Text(it.label) },
                            colors = chipColors,
                            border = chipBorder,
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "已连接",
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Black,
                    )
                    state.wear?.let { wear ->
                        Text(
                            text = wear.summary,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    } else {
        val chipColor = MaterialTheme.colorScheme.onSurface.readableOn(
            MaterialTheme.colorScheme.surfaceBright,
        )
        val chipColors = AssistChipDefaults.assistChipColors(
            containerColor = Color.Transparent,
            labelColor = chipColor,
        )
        val chipBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f))
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(heroShape)
                .drawWithContent {
                    drawContent()
                    // The dashed outline follows the polygon, so it stays on the shape edge.
                    val outline = heroShape.createOutline(size, layoutDirection, this)
                    val path = Path().apply { addOutline(outline) }
                    drawPath(
                        path = path,
                        color = outlineColor,
                        style = Stroke(
                            width = 2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(
                                floatArrayOf(8.dp.toPx(), 6.dp.toPx()),
                            ),
                        ),
                    )
                }
                .clickable(onClick = onClick),
            shape = heroShape,
            color = heroContainer,
            contentColor = heroContent,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 188.dp)
                    .drawBehind { drawAccentPolygon(accentShape, accentColor, rotation.value) }
                    .padding(22.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    // 换行后的行间距默认偏大，收紧一半。
                    verticalArrangement = Arrangement.spacedBy((-6).dp),
                ) {
                    AssistChip(
                        onClick = {},
                        label = {
                            Text(
                                when (state.connection) {
                                    ConnectionPhase.Idle -> "待配对"
                                    ConnectionPhase.Handshaking -> "连接中"
                                    ConnectionPhase.Ready -> "已连接"
                                    ConnectionPhase.Failed -> "需要重试"
                                },
                            )
                        },
                        colors = chipColors,
                        border = chipBorder,
                    )
                    state.leftBattery?.let {
                        AssistChip(
                            onClick = {},
                            label = {
                                Text(
                                    "${it.level}%",
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            },
                            colors = chipColors,
                            border = chipBorder,
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(R.drawable.ic_battery_charging),
                                    contentDescription = "电量",
                                    modifier = Modifier.size(AssistChipDefaults.IconSize),
                                )
                            },
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = when (state.connection) {
                            ConnectionPhase.Idle -> "未连接"
                            ConnectionPhase.Handshaking -> "握手中"
                            ConnectionPhase.Ready -> "已连接"
                            ConnectionPhase.Failed -> "连接异常"
                        },
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Black,
                    )
                    Text(
                        text = state.lastError ?: "请在系统蓝牙中连接耳机",
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (state.connection == ConnectionPhase.Handshaking) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

/**
 * MD3E burst drawn where the decorative rings used to sit: top-right corner, bleeding off the
 * card edge. The shape comes from `MaterialShapes`; only placement and the entry spin are ours.
 */
private fun DrawScope.drawAccentPolygon(shape: Shape, color: Color, rotation: Float) {
    val side = 200.dp.toPx()
    val outline = shape.createOutline(Size(side, side), layoutDirection, this)
    val path = Path().apply { addOutline(outline) }
    val centerX = size.width - 26.dp.toPx()
    val centerY = 22.dp.toPx()
    withTransform({
        translate(centerX - side / 2f, centerY - side / 2f)
        rotate(rotation, pivot = Offset(side / 2f, side / 2f))
    }) {
        drawPath(path, color)
    }
}

/** Connected shapes for the item at [index] of [count] inside a button group. */
@Composable
private fun groupItemShapes(index: Int, count: Int): ToggleButtonShapes = when {
    count <= 1 || index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
    index == count - 1 -> ButtonGroupDefaults.connectedTrailingButtonShapes()
    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
}

/** 只保留左右耳：三项一起写必然换行，耳机盒电量放在关于页更合适。 */
private fun batterySummary(state: BudsUiState): String {
    fun item(battery: BatteryStatus?): String =
        if (battery == null) "--" else "${battery.level}%${if (battery.charging) "+" else ""}"

    return "${item(state.leftBattery)} / ${item(state.rightBattery)}"
}
