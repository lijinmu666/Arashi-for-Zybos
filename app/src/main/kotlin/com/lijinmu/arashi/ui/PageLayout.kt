package com.lijinmu.arashi.ui

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.extended.Info
import top.yukonga.miuix.kmp.icon.extended.Search
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val PageWidth = 880.dp
private val PageGutter = 16.dp
internal val SectionGap = 18.dp

// Constrain the reading column only. System insets and the Miuix overlay host stay full-screen.
@Composable
internal fun ReadingPane(modifier: Modifier = Modifier, maxWidth: Dp = PageWidth, content: @Composable () -> Unit) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = maxWidth).fillMaxSize()) { content() }
    }
}

@Composable
internal fun Page(
    activity: Activity,
    title: String,
    back: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    overlay: @Composable () -> Unit = {},
    pageBackground: @Composable BoxScope.() -> Unit = {},
    contentWidth: Dp = PageWidth,
    body: @Composable ColumnScope.() -> Unit,
) {
    val behavior = MiuixScrollBehavior()
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = snackbarHost,
        topBar = {
            if (back == null) {
                TitlePane(maxWidth = contentWidth) {
                    TopAppBar(title = title, largeTitle = title, scrollBehavior = behavior, actions = actions)
                }
            } else {
                DetailBar(title, back, actions)
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            pageBackground()
            ReadingPane(maxWidth = contentWidth) {
                Column(
                    modifier = Modifier.fillMaxSize()
                        .then(if (back == null) Modifier.nestedScroll(behavior.nestedScrollConnection) else Modifier)
                        .verticalScroll(rememberScrollState())
                        .padding(start = PageGutter, end = PageGutter, top = 10.dp,
                            bottom = LocalNavigationContentPadding.current),
                    verticalArrangement = Arrangement.spacedBy(SectionGap),
                    content = body,
                )
            }
            MiuixPages.MessageDialog(activity)
            overlay()
        }
    }
}

@Composable
private fun TitlePane(maxWidth: Dp = PageWidth, content: @Composable () -> Unit) {
    // Reserve the remaining status-bar inset once for both large and detail bars.
    // Children consume these insets, so Miuix does not add them a second time.
    Box(
        Modifier.fillMaxWidth()
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top))
            .padding(top = 8.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(Modifier.widthIn(max = maxWidth).fillMaxWidth()) { content() }
    }
}

@Composable
private fun DetailBar(title: String, back: () -> Unit, actions: @Composable RowScope.() -> Unit) = TitlePane {
    SmallTopAppBar(
        title = title,
        navigationIcon = {
            IconButton(onClick = back) { Icon(MiuixIcons.Back, contentDescription = "返回") }
        },
        actions = actions,
    )
}

@Composable
internal fun ListPage(
    title: String,
    back: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    overlay: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = { DetailBar(title, back, actions) },
        snackbarHost = snackbarHost,
        bottomBar = bottomBar,
    ) { padding ->
        content(padding)
        overlay()
    }
}

@Composable
internal fun PageList(content: LazyListScope.() -> Unit) {
    ReadingPane {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = PageGutter, end = PageGutter, top = 10.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
internal fun SearchListPane(
    query: String,
    onQueryChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    ReadingPane(modifier.imePadding()) {
        Column(Modifier.fillMaxSize().padding(horizontal = PageGutter)) {
            AppSearchBar(query, onQueryChange, label)
            Spacer(Modifier.height(8.dp))
            val backdrop = if (android.os.Build.VERSION.SDK_INT >= 33) rememberLayerBackdrop() else null
            val background = MiuixTheme.colorScheme.background
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                Box(Modifier.fillMaxSize().then(
                    if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier,
                )) { content() }
                val fade = Brush.verticalGradient(listOf(background, background.copy(alpha = 0f)))
                Box(
                    Modifier.fillMaxWidth().height(12.dp).then(
                        if (backdrop == null) Modifier.background(fade)
                        else Modifier
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                drawRect(
                                    brush = Brush.verticalGradient(listOf(Color.Black, Color.Transparent)),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                            .drawBackdrop(
                                backdrop = backdrop,
                                shape = { RectangleShape },
                                effects = { blur(6.dp.toPx(), 6.dp.toPx()) },
                                onDrawSurface = { drawRect(background.copy(alpha = 0.70f)) },
                            ),
                    ),
                )
            }
        }
    }
}

@Composable
internal fun SectionTitle(title: String, trailing: String? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, modifier = Modifier.weight(1f).semantics { heading() },
            style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Medium),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        if (trailing != null) Text(trailing, style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.primary)
    }
}

@Composable
internal fun Group(title: String, trailing: String? = null, body: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(title, trailing)
        Card(Modifier.fillMaxWidth()) { Column(content = body) }
    }
}

@Composable
internal fun InfoCard(text: String) {
    Text(text, modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp),
        style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
}

@Composable
internal fun warningColor(): Color =
    if (MiuixTheme.colorScheme.background.luminance() < 0.4f) Color(0xFFFFAB9F) else Color(0xFFB3261E)

@Composable
internal fun IntroCard(text: String, warning: Boolean = false) {
    val colors = MiuixTheme.colorScheme
    val accent = if (warning) warningColor() else colors.primary
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.defaultColors(
        color = accent.copy(alpha = 0.08f), contentColor = colors.onSurface,
    )) {
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(MiuixIcons.Info, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            Text(text, color = colors.onSurface, style = MiuixTheme.textStyles.body2)
        }
    }
}

@Composable
internal fun EmptyState(message: String, icon: ImageVector = MiuixIcons.Search) {
    Column(Modifier.fillMaxWidth().padding(vertical = 36.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = null, tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.background(MiuixTheme.colorScheme.surfaceContainer, CircleShape).padding(16.dp).size(30.dp))
        Text(message, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}

@Composable
internal fun PreferenceIcon(icon: ImageVector, tint: Color = MiuixTheme.colorScheme.primary) {
    Icon(icon, contentDescription = null, tint = tint,
        modifier = Modifier.padding(end = 14.dp).size(22.dp))
}

@Composable
internal fun MonochromePreferenceIcon(icon: ImageVector) {
    val iconTint = if (MiuixTheme.colorScheme.background.luminance() < 0.4f) Color.White else Color.Black
    PreferenceIcon(icon, tint = iconTint)
}

@Composable
internal fun Link(title: String, summary: String? = null, icon: ImageVector? = null, action: () -> Unit) {
    ArrowPreference(
        title = title,
        summary = summary,
        startAction = if (icon == null) null else { { MonochromePreferenceIcon(icon) } },
        onClick = action,
    )
}

// Two stable slots keep state and focus when a split-screen window changes width.
@Composable
internal fun AdaptiveSections(first: @Composable ColumnScope.() -> Unit, second: @Composable ColumnScope.() -> Unit) {
    androidx.compose.ui.layout.Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(SectionGap), content = first)
            Column(verticalArrangement = Arrangement.spacedBy(SectionGap), content = second)
        },
    ) { children, constraints ->
        val gap = SectionGap.roundToPx()
        val wide = constraints.maxWidth >= 720.dp.roundToPx() && fontScale <= 1.3f
        val width = if (wide) (constraints.maxWidth - gap) / 2 else constraints.maxWidth
        val column = constraints.copy(minWidth = width, maxWidth = width, minHeight = 0)
        val left = children[0].measure(column)
        val right = children[1].measure(column)
        val height = if (wide) maxOf(left.height, right.height) else left.height + gap + right.height
        layout(constraints.maxWidth, height) {
            left.placeRelative(0, 0)
            if (wide) right.placeRelative(width + gap, 0) else right.placeRelative(0, left.height + gap)
        }
    }
}

@Composable
internal fun RecordCard(
    title: String,
    metadata: String,
    warning: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(18.dp)) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MiuixTheme.textStyles.title3,
                color = if (warning) warningColor() else MiuixTheme.colorScheme.primary)
            Text(metadata, style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            Spacer(Modifier.height(2.dp))
            content()
        }
    }
}

/** Shared small trailing chevron used by existing information rows. */
internal val RowChevron: ImageVector by lazy {
    ImageVector.Builder(
        name = "RowChevron", defaultWidth = 10.dp, defaultHeight = 16.dp,
        viewportWidth = 10f, viewportHeight = 16f,
    ).apply {
        addPath(
            pathData = androidx.compose.ui.graphics.vector.PathParser()
                .parsePathString("M2 1 L9 8 L2 15 L1 14 L7 8 L1 2 Z").toNodes(),
            fill = androidx.compose.ui.graphics.SolidColor(Color.Black),
        )
    }.build()
}
