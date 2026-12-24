package com.lijinmu.arashi.ui

import android.content.res.Configuration
import android.graphics.RenderEffect
import android.graphics.Shader
import androidx.activity.ComponentActivity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.All
import top.yukonga.miuix.kmp.icon.extended.Home
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.icon.extended.Tune
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
    Home(0, "主页", ArashiSymbols.HomeScreen),
    Features(5, "功能", MiuixIcons.All),
    Tools(4, "工具", ArashiSymbols.Maintenance),
    Settings(3, "设置", ArashiSymbols.AppSettings),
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
    var railExpanded by rememberSaveable { mutableStateOf(false) }
    val floating = !landscape && style == 1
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
        Box(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxSize()) {
                if (landscape) {
                    LandscapeNavigationRail(
                        expanded = railExpanded,
                        onToggle = { railExpanded = !railExpanded },
                        tabs = pages,
                        selected = pager.targetPage,
                        onSelected = select,
                    )
                }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    HorizontalPager(
                        state = pager,
                        key = { pages[it].stateKey },
                        modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
                            .onGloballyPositioned { pageOrigin = it.positionInRoot() }
                            .then(if (floating && backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)
                            .drawWithContent {
                                if (floating && backdrop == null) {
                                    legacyLayer.record { this@drawWithContent.drawContent() }
                                    drawLayer(legacyLayer)
                                } else drawContent()
                            },
                        verticalAlignment = Alignment.Top,
                    ) { index ->
                        val page = pages[index]
                        states.SaveableStateProvider(page.stateKey) {
                            CompositionLocalProvider(LocalNavigationContentPadding provides if (floating) 124.dp else 28.dp) {
                                content(page)
                            }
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

@Composable
private fun LandscapeNavigationRail(
    expanded: Boolean,
    onToggle: () -> Unit,
    tabs: List<ArashiTab>,
    selected: Int,
    onSelected: (Int) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val width by animateDpAsState(
        targetValue = if (expanded) 192.dp else 80.dp,
        animationSpec = tween(220),
        label = "Navigation rail width",
    )
    Column(
        Modifier.fillMaxHeight()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical))
            .width(width)
            .clip(RectangleShape)
            .padding(top = 12.dp),
    ) {
        Box(Modifier.width(80.dp).height(48.dp), contentAlignment = Alignment.Center) {
            IconButton(onClick = onToggle) {
                RailToggleIcon(expanded, colors.onSurface)
            }
        }
        Column(
            Modifier.fillMaxWidth().selectableGroup()
                .verticalScroll(rememberScrollState())
                .padding(top = 24.dp, bottom = 8.dp, start = 12.dp, end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            tabs.forEachIndexed { index, tab ->
                LandscapeRailItem(tab, expanded, selected == index) { onSelected(index) }
            }
        }
    }
}

@Composable
private fun LandscapeRailItem(tab: ArashiTab, expanded: Boolean, selected: Boolean, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val indicator by animateColorAsState(
        when {
            pressed -> colors.primary.copy(alpha = 0.22f)
            selected -> colors.primary.copy(alpha = 0.14f)
            else -> Color.Transparent
        },
        label = "Navigation selection",
    )
    val tint = if (selected) colors.primary else colors.onSurface
    val click = Modifier.selectable(
        selected = selected, interactionSource = interaction, indication = null,
        role = Role.Tab, onClick = onClick,
    )
    if (expanded) {
        Row(
            Modifier.width(120.dp).height(48.dp).clip(CircleShape)
                .background(indicator).then(click).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(tab.icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
            Text(tab.label, color = tint, fontSize = 14.sp, maxLines = 1, softWrap = false)
        }
    } else {
        Column(
            Modifier.fillMaxWidth().height(60.dp).clip(CircleShape).then(click),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.size(52.dp, 30.dp).background(indicator, CircleShape), contentAlignment = Alignment.Center) {
                Icon(tab.icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.height(3.dp))
            Text(tab.label, color = tint, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun RailToggleIcon(expanded: Boolean, tint: Color) {
    Canvas(
        Modifier.size(24.dp).semantics {
            contentDescription = if (expanded) "收起侧边栏" else "展开侧边栏"
        },
    ) {
        val stroke = 2.dp.toPx()
        for (y in listOf(0.28f, 0.5f, 0.72f)) {
            drawLine(tint, Offset(size.width * 0.12f, size.height * y),
                Offset(size.width * (if (expanded) 0.55f else 0.88f), size.height * y), stroke)
        }
        if (expanded) {
            val arrow = Path().apply {
                moveTo(size.width * 0.87f, size.height * 0.28f)
                lineTo(size.width * 0.65f, size.height * 0.5f)
                lineTo(size.width * 0.87f, size.height * 0.72f)
            }
            drawPath(arrow, tint, style = Stroke(stroke))
        }
    }
}
