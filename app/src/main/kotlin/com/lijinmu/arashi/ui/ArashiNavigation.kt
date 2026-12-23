package com.lijinmu.arashi.ui

import android.content.res.Configuration
import android.graphics.RenderEffect
import android.graphics.Shader
import androidx.activity.ComponentActivity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cottage
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Handyman
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.lijinmu.arashi.ui.installerx.library.FloatingBottomBar
import com.lijinmu.arashi.ui.installerx.library.FloatingBottomBarMode
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val LocalNavigationContentPadding = compositionLocalOf { 28.dp }

internal enum class ArashiTab(
    val stateKey: Int,
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
) {
    Home(0, "主页", Icons.Rounded.Cottage),
    Features(5, "功能", Icons.Rounded.Extension),
    Tools(4, "工具", Icons.Rounded.Handyman),
    Settings(3, "设置", Icons.Rounded.Settings),
}

/** The backdrop contains only page content, never the bar itself. */
@Composable
internal fun ArashiNavigation(a: ComponentActivity, content: @Composable (ArashiTab) -> Unit) {
    val prefs = remember(a) { a.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE) }
    var style by remember { mutableIntStateOf(prefs.getInt("navigation_style", 0)) }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "navigation_style") style = prefs.getInt(key, 0)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val floating = !landscape && style == 1
    val pageBackground = MiuixTheme.colorScheme.background
    val pages = ArashiTab.entries
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val states = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val backdrop = if (android.os.Build.VERSION.SDK_INT >= 33) rememberLayerBackdrop() else null
    val legacyLayer = rememberGraphicsLayer()
    var pageOrigin by remember { mutableStateOf(Offset.Zero) }
    val labels = remember(pages) { pages.map { it.label } }
    val icons = remember(pages) { pages.map { it.icon } }
    val select: (Int) -> Unit = { index ->
        scope.launch { pager.animateScrollToPage(index, animationSpec = spring(dampingRatio = 0.9f, stiffness = 400f)) }
    }
    // Use the entry-scoped dispatcher so a covered tab cannot
    // intercept the detail page's predictive gesture or an open overlay's back.
    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backState,
        isBackEnabled = pager.currentPage != 0,
        onBackCompleted = { select(0) },
    )
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (!landscape && !floating) NavigationBar {
                labels.forEachIndexed { index, label ->
                    NavigationBarItem(
                        selected = pager.targetPage == index, onClick = { select(index) },
                        icon = icons[index], label = label,
                    )
                }
            }
        },
    ) { padding ->
        // Keep the floating bar inside the root Scaffold so its overlay host
        // draws dialogs and dimming above both navigation styles.
        Box(
            Modifier.fillMaxSize().then(
                if (landscape) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                else Modifier,
            ),
        ) {
            Box(Modifier.fillMaxSize()) {
                HorizontalPager(
                    state = pager,
                    key = { pages[it].stateKey },
                    modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
                        .onGloballyPositioned { pageOrigin = it.positionInRoot() }
                        .then(if (floating && backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)
                        .drawWithContent {
                            if (landscape || (floating && backdrop == null)) {
                                legacyLayer.record {
                                    if (landscape) drawRect(pageBackground)
                                    this@drawWithContent.drawContent()
                                }
                                drawLayer(legacyLayer)
                            } else drawContent()
                        },
                    verticalAlignment = Alignment.Top,
                ) { index ->
                    val page = pages[index]
                    states.SaveableStateProvider(page.stateKey) {
                        CompositionLocalProvider(LocalNavigationContentPadding provides if (floating) 124.dp else 28.dp) {
                            Box(Modifier.fillMaxSize().padding(start = if (landscape) 88.dp else 0.dp)) {
                                content(page)
                            }
                        }
                    }
                }
                if (floating && backdrop != null) Box(
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 12.dp).padding(bottom = 12.dp),
                ) {
                    FloatingBottomBar(
                        items = labels,
                        selectedIndex = { pager.targetPage.coerceIn(pages.indices) },
                        onSelected = select,
                        backdrop = backdrop,
                        mode = FloatingBottomBarMode.LiquidGlass,
                        iconContent = { _, index -> Icon(icons[index], contentDescription = null) },
                        labelContent = { label, _ ->
                            Text(label, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, softWrap = false)
                        },
                    )
                }
                if (floating && backdrop == null) LegacyGlassNavigationBar(
                    selected = pager.targetPage.coerceIn(pages.indices), onSelected = select, backdrop = legacyLayer,
                    labels = labels, icons = icons,
                    pageOrigin = pageOrigin,
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 12.dp).padding(bottom = 12.dp),
                )
            }
            if (landscape) ArashiNavigationRail(
                selected = pager.targetPage.coerceIn(pages.indices),
                onSelected = select,
                labels = labels,
                icons = icons,
                backdrop = legacyLayer,
                pageOrigin = pageOrigin,
                modifier = Modifier.align(Alignment.CenterStart),
            )
        }
    }
}

@Composable
private fun ArashiNavigationRail(
    selected: Int,
    onSelected: (Int) -> Unit,
    labels: List<String>,
    icons: List<androidx.compose.ui.graphics.vector.ImageVector>,
    backdrop: androidx.compose.ui.graphics.layer.GraphicsLayer,
    pageOrigin: Offset,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    var origin by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    val blur = remember(density) {
        val radius = with(density) { 20.dp.toPx() }
        RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP).asComposeRenderEffect()
    }
    BoxWithConstraints(
        modifier.width(88.dp).fillMaxHeight().clip(RectangleShape)
            .onGloballyPositioned { origin = it.positionInRoot() },
    ) {
        // Blur only the page behind the rail. Keep labels and touch feedback sharp.
        Canvas(Modifier.matchParentSize().graphicsLayer { renderEffect = blur }) {
            val offset = origin - pageOrigin
            drawContext.canvas.save()
            drawContext.canvas.translate(-offset.x, -offset.y)
            drawLayer(backdrop)
            drawContext.canvas.restore()
        }
        Box(Modifier.matchParentSize().background(
            Brush.horizontalGradient(listOf(
                colors.background.copy(alpha = 0.96f),
                colors.background.copy(alpha = 0.85f),
                colors.background.copy(alpha = 0.55f),
            )),
        ))
        // Center the destinations when possible; allow scrolling in short landscape windows.
        val densityInsets = LocalDensity.current
        val availableHeight = (maxHeight - with(densityInsets) {
            (WindowInsets.safeDrawing.getTop(this) + WindowInsets.safeDrawing.getBottom(this)).toDp()
        }).coerceAtLeast(0.dp)
        Column(
            Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))
                .verticalScroll(rememberScrollState())
                .heightIn(min = availableHeight).padding(vertical = 8.dp)
                .selectableGroup(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        ) {
            labels.forEachIndexed { index, label ->
                val active = selected == index
                val tint by animateColorAsState(
                    if (active) colors.primary else colors.onSurfaceVariantSummary,
                    label = "railTabColor",
                )
                val indicator by animateColorAsState(
                    if (active) colors.primary.copy(alpha = 0.10f) else Color.Transparent,
                    label = "railTabIndicator",
                )
                val interaction = remember { MutableInteractionSource() }
                Column(
                    Modifier.width(76.dp).heightIn(min = 64.dp)
                        .selectable(
                            selected = active,
                            interactionSource = interaction,
                            indication = null,
                            onClick = { onSelected(index) },
                            role = Role.Tab,
                        )
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    Box(
                        Modifier.size(width = 56.dp, height = 36.dp)
                            .clip(CircleShape).background(indicator)
                            .indication(interaction, LocalIndication.current),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(icons[index], contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
                    }
                    Text(label, color = tint, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun LegacyGlassNavigationBar(
    selected: Int,
    onSelected: (Int) -> Unit,
    backdrop: androidx.compose.ui.graphics.layer.GraphicsLayer,
    pageOrigin: Offset,
    labels: List<String>,
    icons: List<androidx.compose.ui.graphics.vector.ImageVector>,
    modifier: Modifier = Modifier,
) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    val blur = remember(density) {
        val radius = with(density) { 20.dp.toPx() }
        RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP).asComposeRenderEffect()
    }
    val position by animateFloatAsState(selected.toFloat(), spring(dampingRatio = 0.8f, stiffness = 380f), label = "glassIndicator")
    val surface = MiuixTheme.colorScheme.surfaceContainer
    val primary = MiuixTheme.colorScheme.primary
    val onSurface = MiuixTheme.colorScheme.onSurface
    BoxWithConstraints(modifier.widthIn(max = if (labels.size > 4) 392.dp else 336.dp).fillMaxWidth()) {
        val tabWidth = ((maxWidth - 12.dp) / labels.size).coerceAtLeast(0.dp)
        Box(
            Modifier.fillMaxWidth().height(76.dp)
                .shadow(12.dp, CircleShape).clip(CircleShape)
                .onGloballyPositioned { origin = it.positionInRoot() }
                .selectableGroup(),
        ) {
            Canvas(Modifier.matchParentSize().graphicsLayer { renderEffect = blur }) {
                val offset = origin - pageOrigin
                drawContext.canvas.save()
                drawContext.canvas.translate(-offset.x, -offset.y)
                drawLayer(backdrop)
                drawContext.canvas.restore()
            }
            Box(Modifier.matchParentSize()
                .background(surface.copy(alpha = 0.68f))
                .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent)))
                .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.5f), onSurface.copy(alpha = 0.08f))), CircleShape))
            Box(Modifier.padding(6.dp).offset(x = tabWidth * position)
                .width(tabWidth).fillMaxHeight().clip(CircleShape)
                .background(primary.copy(alpha = 0.16f))
                .border(0.75.dp, Color.White.copy(alpha = 0.25f), CircleShape))
            Row(Modifier.fillMaxSize().padding(6.dp)) {
                labels.forEachIndexed { index, label ->
                    val tint by animateColorAsState(if (selected == index) primary else onSurface, label = "glassTabColor")
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                            .selectable(selected == index, onClick = { onSelected(index) }, role = Role.Tab),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(icons[index], contentDescription = null,
                            tint = tint, modifier = Modifier.size(24.dp))
                        Text(label, color = tint, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}
