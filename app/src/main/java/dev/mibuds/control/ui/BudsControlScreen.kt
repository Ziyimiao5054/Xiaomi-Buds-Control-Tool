@file:OptIn(
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalLayoutApi::class,
)

package dev.mibuds.control.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.draw.alpha
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.material3.MaterialTheme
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
import dev.mibuds.control.data.AncLevels
import dev.mibuds.control.data.AncMode
import dev.mibuds.control.data.AudioMode
import dev.mibuds.control.data.BatteryStatus
import dev.mibuds.control.data.BudsUiState
import dev.mibuds.control.data.ConnectionPhase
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
    dynamicColorEnabled: Boolean = true,
    onDynamicColorChange: (Boolean) -> Unit = {},
) {
    var selectedTab by rememberSaveable { mutableStateOf(0) }
    val titles = listOf("耳机控制", "音效", "设置")
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val snackbarHostState = remember { SnackbarHostState() }
    val pageSpatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val pageEffects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

    LaunchedEffect(state.lastError, state.lastEvent) {
        val message = state.lastError ?: state.lastEvent ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        actions.clearMessages()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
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
            // Fade-through: outgoing page fades out and shrinks to 92 %, incoming fades in from 92 %.
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    // Fade-through between the four related tabs: outgoing page fades out and
                    // shrinks to 92 %, incoming fades in from 92 % (no cross-fade of unrelated pages).
                    (fadeIn(pageEffects) + scaleIn(pageSpatial, initialScale = 0.92f))
                        .togetherWith(fadeOut(pageEffects) + scaleOut(pageSpatial, targetScale = 0.92f))
                },
                label = "page",
            ) { tab ->
                when (tab) {
                    0 -> HomePage(state, actions, onOpenBluetoothSettings, pageModifier)
                    1 -> SoundPage(state, actions, pageModifier)
                    else -> SettingsPage(
                        state = state,
                        actions = actions,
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
    modifier: Modifier,
) {
    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StatusHeroCard(state = state, onClick = onOpenBluetoothSettings)
        AmbientControls(state = state, actions = actions)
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
private fun AmbientControls(state: BudsUiState, actions: BudsActions) {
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    modes.forEachIndexed { index, mode ->
                        val selected = state.ancMode == mode
                        ToggleButton(
                            checked = selected,
                            onCheckedChange = { if (it) actions.setAncMode(mode) },
                            shapes = groupItemShapes(index, modes.size),
                            modifier = Modifier.weight(1f),
                            enabled = !state.ambientControlsLocked,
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
                                            if (state.smartAnc) "智能降噪开启，档位锁定" else "设备未就绪",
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
            }
        }

        // 通勤场景。
        Surface(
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

        // 智能降噪：只在降噪模式下有意义（关闭/通透时耳机不响应这个开关）。
        if (state.ancMode == AncMode.NOISE_CANCELLING) {
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(0, 1),
                onClick = { actions.setSmartAnc(!state.smartAnc) },
                supportingContent = {
                    Text(
                        if (state.smartAnc) "已开启：手动档位由耳机接管" else "按环境自动调整，开启后档位锁定",
                    )
                },
                trailingContent = {
                    Switch(
                        checked = state.smartAnc,
                        onCheckedChange = null,
                        thumbContent = {
                            Icon(
                                imageVector = if (state.smartAnc) Icons.Filled.Check else Icons.Filled.Close,
                                contentDescription = null,
                                modifier = Modifier.size(SwitchDefaults.IconSize),
                            )
                        },
                    )
                },
                content = { Text("智能降噪") },
            )
        }
    }
}
@Composable
private fun SoundPage(state: BudsUiState, actions: BudsActions, modifier: Modifier) {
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
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(0, 4),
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
            Box {
                var audioMenuOpen by remember { mutableStateOf(false) }
                SegmentedListItem(
                    shapes = ListItemDefaults.segmentedShapes(1, 4),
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
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(2, 4),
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
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(3, 4),
                onClick = {},
                supportingContent = { Text("耳机上报的均衡曲线") },
                trailingContent = {
                    Text(
                        if (state.eqCurveHex != null) "已读取" else "未读取",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                content = { Text("均衡器曲线") },
            )
        }
    }
}

@Composable
private fun SettingsPage(
    state: BudsUiState,
    actions: BudsActions,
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
            text = "外观",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
        )
        // The switch is overlaid so it stays vertically centred next to two lines of supporting text.
        Box(Modifier.fillMaxWidth()) {
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(0, 1),
                onClick = { onDynamicColorChange(!dynamicColorEnabled) },
                supportingContent = {
                    Text(
                        if (dynamicColorEnabled) {
                            "使用壁纸取色（Android 12+），关闭后改用品牌 Primary95"
                        } else {
                            "已关闭：使用品牌 Primary95 配色"
                        },
                    )
                },
                content = { Text("跟随系统取色") },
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
    val accentColor = if (ready) {
        // Same tint the rings used.
        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f)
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
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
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
                    labelColor = MaterialTheme.colorScheme.onSurface.readableOn(
                        MaterialTheme.colorScheme.primary,
                    ),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = {},
                        label = { Text(state.deviceName ?: "未知型号") },
                        colors = chipColors,
                    )
                    if (state.batteries.isNotEmpty()) {
                        AssistChip(
                            onClick = {},
                            label = { Text("电量 " + batterySummary(state)) },
                            colors = chipColors,
                        )
                    }
                    state.scene?.takeIf { it != Scene.OFF }?.let {
                        AssistChip(
                            onClick = {},
                            label = { Text(it.label) },
                            colors = chipColors,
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
            color = MaterialTheme.colorScheme.surfaceBright,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 188.dp)
                    .drawBehind { drawAccentPolygon(accentShape, accentColor, rotation.value) }
                    .padding(22.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    )
                    state.leftBattery?.let {
                        AssistChip(
                            onClick = {},
                            label = { Text("电量 ${it.level}%") },
                            colors = chipColors,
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

private fun batterySummary(state: BudsUiState): String {
    fun item(battery: BatteryStatus?): String =
        if (battery == null) "--" else "${battery.level}%${if (battery.charging) "+" else ""}"

    return "${item(state.leftBattery)} / ${item(state.rightBattery)} / ${item(state.caseBattery)}"
}
