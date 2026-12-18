package com.zenlauncher.zenmode.widget.glance

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import com.zenlauncher.zenmode.AppConstants.PRODUCT_NAME
import com.zenlauncher.zenmode.R
import com.zenlauncher.zenmode.ui.components.BrandedText
import com.zenlauncher.zenmode.ui.components.SegmentOption
import com.zenlauncher.zenmode.ui.components.ZenSegmented
import com.zenlauncher.zenmode.ui.components.pressScale
import com.zenlauncher.zenmode.ui.components.rememberReduceMotion
import com.zenlauncher.zenmode.ui.components.rememberResumeCount
import com.zenlauncher.zenmode.ui.theme.DepartureMono
import com.zenlauncher.zenmode.ui.theme.Geist
import com.zenlauncher.zenmode.ui.theme.WidgetStyleColors
import com.zenlauncher.zenmode.ui.theme.ZenTheme
import com.zenlauncher.zenmode.ui.theme.rdp
import com.zenlauncher.zenmode.ui.theme.rsp
import com.zenlauncher.zenmode.widget.WidgetBloomLoader
import com.zenlauncher.zenmode.widget.WidgetData
import com.zenlauncher.zenmode.widget.WidgetDataLoader
import com.zenlauncher.zenmode.widget.WidgetRenderer
import com.zenlauncher.zenmode.widget.art.Backdrop
import com.zenlauncher.zenmode.widget.faces.FaceInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/*
 * The widgets as the app itself offers them: in Settings, in the gallery and at the end of
 * onboarding. How they look (drawn live, the way the home screen will draw them), how one gets
 * onto a home screen, and the style they all share.
 */

private const val TWO_BY_TWO = "2 × 2"
private const val FOUR_BY_TWO = "4 × 2"

/** One widget of the family, as the app offers it. */
internal class WidgetEntry(
    @StringRes val nameRes: Int,
    @StringRes val descriptionRes: Int,
    /** Its first-placed size in home-screen cells, the way a widget picker labels it. */
    val cells: String,
    val receiver: Class<out GlanceAppWidgetReceiver>,
    val widget: ZenGlanceWidget
) {
    /** Drawn at the size it is first placed. */
    val placed: WidgetTile get() = WidgetTile(this, widget.placedSize.width.value, widget.placedSize.height.value)
}

/** A widget drawn at a size, in dp. */
internal data class WidgetTile(val entry: WidgetEntry, val w: Float, val h: Float)

internal object WidgetFamily {
    val zeno = WidgetEntry(R.string.widget_zeno_name, R.string.widget_zeno_description, TWO_BY_TWO, ZenoWidgetReceiver::class.java, ZenoWidget())
    val week = WidgetEntry(R.string.widget_week_name, R.string.widget_week_description, FOUR_BY_TWO, WeekWidgetReceiver::class.java, WeekWidget())
    val screenTime = WidgetEntry(R.string.widget_screen_time_name, R.string.widget_screen_time_description, FOUR_BY_TWO, ScreenTimeWidgetReceiver::class.java, ScreenTimeWidget())
    val score = WidgetEntry(R.string.widget_score_name, R.string.widget_score_description, TWO_BY_TWO, ScoreWidgetReceiver::class.java, ScoreWidget())
    val quiet = WidgetEntry(R.string.widget_quiet_name, R.string.widget_quiet_description, "4 × 1", QuietWidgetReceiver::class.java, QuietWidget())
    val gold = WidgetEntry(R.string.widget_gold_name, R.string.widget_gold_description, TWO_BY_TWO, GoldWidgetReceiver::class.java, GoldWidget())
    val circle = WidgetEntry(R.string.widget_circle_name, R.string.widget_circle_description, FOUR_BY_TWO, CircleWidgetReceiver::class.java, CircleWidget())

    /** In the order Settings lists them. */
    val all = listOf(zeno, week, screenTime, score, quiet, gold, circle)
}

// ── Drawing, placing ────────────────────────────────────────────

/**
 * [tiles] drawn off the main thread in [style], redrawn when it changes: the person's own
 * numbers, or [WidgetDemo]'s week for someone with none yet ([demo]). Previews and screenshot
 * tests get the demo week of a fixed day, drawn at once.
 */
@Composable
internal fun rememberWidgetFaces(tiles: List<WidgetTile>, style: Backdrop, demo: Boolean = false): Map<WidgetTile, ImageBitmap> {
    val context = LocalContext.current
    if (LocalInspectionMode.current) {
        return remember(tiles, style) { drawFaces(context, tiles, style, WidgetDemo.data(WidgetDemo.FIXED_DAY)) }
    }
    var faces by remember { mutableStateOf<Map<WidgetTile, ImageBitmap>>(emptyMap()) }
    LaunchedEffect(tiles, style, demo) {
        faces = withContext(Dispatchers.Default) { drawFaces(context, tiles, style, if (demo) WidgetDemo.data() else null) }
    }
    return faces
}

private fun drawFaces(context: Context, tiles: List<WidgetTile>, style: Backdrop, demo: WidgetData?): Map<WidgetTile, ImageBitmap> {
    val data = demo ?: WidgetDataLoader.load(context)
    val bloom = when {
        tiles.none { it.entry.widget.needsBloom } -> null
        demo != null -> WidgetDemo.bloom
        else -> WidgetBloomLoader.load(context)
    }
    val dark = ZenGlanceWidget.systemIsDark()
    val radius = ZenGlanceWidget.widgetRadius(context)
    val density = context.resources.displayMetrics.density
    return tiles.associateWith { tile ->
        val input = FaceInput(data, tile.w, tile.h, dark, style, radius, bloom = bloom.takeIf { tile.entry.widget.needsBloom })
        WidgetRenderer.render(context, tile.entry.widget.face, input, density).bitmap.asImageBitmap()
    }
}

/**
 * Asks the home screen to place [entry]. The home screen confirms with the person itself.
 * Glance keeps the preview's state store in a process-wide cache that holds the context it was
 * given, so it gets the application's: an Activity here leaked Settings (LeakCanary, 4.0 QA).
 */
internal suspend fun pinWidget(context: Context, entry: WidgetEntry) {
    GlanceAppWidgetManager(context.applicationContext)
        .requestPinGlanceAppWidget(entry.receiver, entry.widget, entry.widget.placedSize, null, null)
}

/** Whether the home screen in use takes widgets placed from inside an app. $PRODUCT_NAME's own doesn't. */
@Composable
internal fun rememberCanPinWidgets(): Boolean {
    val context = LocalContext.current
    val inspecting = LocalInspectionMode.current
    val resumes = rememberResumeCount()
    return remember(resumes) { !inspecting && AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported }
}

/**
 * How many of the widgets are placed, null until first counted. Counted again whenever the
 * screen comes back, and once more a moment later: a home screen binds a widget just after its
 * confirmation closes.
 */
@Composable
internal fun rememberPlacedWidgets(): Int? {
    val context = LocalContext.current
    val inspecting = LocalInspectionMode.current
    val resumes = rememberResumeCount()
    var placed by remember { mutableStateOf(if (inspecting) 0 else null as Int?) }
    LaunchedEffect(resumes) {
        if (inspecting) return@LaunchedEffect
        repeat(2) {
            placed = ZenWidgets.placedCount(context.applicationContext)
            delay(1_500)
        }
    }
    return placed
}

// ── Style ───────────────────────────────────────────────────────

/**
 * The style every widget follows; [pick] saves it and redraws the widgets already placed, in the
 * widgets' own scope so leaving the screen at once doesn't cut the redraw short.
 */
@Stable
internal class WidgetStyleState(initial: Backdrop, private val context: Context) {
    var current by mutableStateOf(initial)
        private set

    fun pick(backdrop: Backdrop) {
        current = backdrop
        // Against the saved style, not this screen's copy: another screen may have changed it.
        if (backdrop == WidgetPrefs.style(context)) return
        WidgetPrefs.setStyle(context, backdrop)
        ZenWidgets.refresh(context, force = true)
    }
}

/** Read again each time the screen comes back, so Settings and the gallery agree. */
@Composable
internal fun rememberWidgetStyle(): WidgetStyleState {
    val context = LocalContext.current
    val resumes = rememberResumeCount()
    return remember(resumes) { WidgetStyleState(WidgetPrefs.style(context), context) }
}

/** Light, Glass or Plain for every widget at once, and a line on the one picked. */
@Composable
internal fun WidgetStylePicker(style: WidgetStyleState, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.rdp)) {
        ZenSegmented(
            options = backdropOptions.map { SegmentOption(it.backdrop, it.name) },
            selected = style.current,
            onSelect = { style.pick(it.value) },
            mono = false
        )
        Text(
            backdropOptions.first { it.backdrop == style.current }.note +
                " Every widget follows it; long-press one on your home screen to give it its own.",
            fontFamily = Geist,
            fontSize = 13.rsp,
            lineHeight = 18.rsp,
            color = ZenTheme.colors.textSecondary
        )
    }
}

// ── How it looks, how it works ──────────────────────────────────

/** The demo's beats: the three moves that put a widget on a home screen, then the result. */
private enum class HowTo(val millis: Long) { PRESS(1_500), MENU(1_600), DROP(1_100), SHOWN(2_600) }

/** Times the demo plays on each arrival before it holds the finished screen. */
private const val HOW_TO_PLAYS = 3

/** Pixel-like cells: the week is three across, the two small ones near-square. */
private const val SCREEN_W = 380f
private const val CELL_H = 184f
private const val GUTTER = 12f

private val showcaseTiles by lazy {
    listOf(
        WidgetTile(WidgetFamily.zeno, (SCREEN_W - GUTTER) / 2, CELL_H),
        WidgetTile(WidgetFamily.score, (SCREEN_W - GUTTER) / 2, CELL_H),
        WidgetTile(WidgetFamily.week, SCREEN_W, CELL_H)
    )
}

private val howToSteps = listOf(
    "Long-press an empty spot on your home screen.",
    "Tap Widgets, then find $PRODUCT_NAME.",
    "Drag one in. It keeps itself up to date."
)

/**
 * How the widgets look and how one gets there: a home screen in miniature with Zeno and the
 * score on it, and the steps under it. While [howTo] plays, a press lands on the empty row, the
 * home screen's menu offers Widgets and the week drops in; it plays a few times each time it
 * comes into view (a long page lays it out well before anyone scrolls to it), then holds the
 * finished screen, and a tap plays it again. Under Remove animations, and with
 * [howTo] off, it is the finished screen. [compact] leaves out the dock and narrows the screen,
 * so the steps fit under it on a page with a headline and a button.
 */
@Composable
internal fun WidgetShowcase(
    style: Backdrop,
    modifier: Modifier = Modifier,
    demo: Boolean = false,
    howTo: Boolean = true,
    compact: Boolean = false
) {
    val faces = rememberWidgetFaces(showcaseTiles, style, demo)
    val still = rememberReduceMotion() || LocalInspectionMode.current || !howTo
    val resumes = rememberResumeCount()
    var replays by remember { mutableIntStateOf(0) }
    var inView by remember { mutableStateOf(false) }
    var phase by remember { mutableStateOf(if (still) HowTo.SHOWN else HowTo.PRESS) }
    LaunchedEffect(still, resumes, replays, inView) {
        if (still) {
            phase = HowTo.SHOWN
            return@LaunchedEffect
        }
        if (!inView) return@LaunchedEffect
        repeat(if (replays == 0) HOW_TO_PLAYS else 1) {
            HowTo.entries.forEach { beat ->
                phase = beat
                delay(beat.millis)
            }
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.rdp), horizontalAlignment = Alignment.CenterHorizontally) {
        MiniHomeScreen(
            faces,
            phase,
            onReplay = if (still) null else ({ replays++ }),
            dock = !compact,
            modifier = Modifier
                .fillMaxWidth(if (compact) 0.84f else 1f)
                .onGloballyPositioned { inView = it.boundsInWindow().height > it.size.height * 0.6f }
        )
        if (howTo) HowToSteps(phase)
    }
}

@Composable
private fun MiniHomeScreen(faces: Map<WidgetTile, ImageBitmap>, phase: HowTo, onReplay: (() -> Unit)?, dock: Boolean, modifier: Modifier) {
    val shape = RoundedCornerShape(24.rdp)
    BoxWithConstraints(
        modifier
            .clip(shape)
            .background(Brush.linearGradient(WidgetStyleColors.wallpaper))
            // Always in the chain, only switched off: taking a layer out mid-screen drops the wallpaper.
            .pressScale(onClick = { onReplay?.invoke() }, enabled = onReplay != null, onClickLabel = "Play again", pressedScale = 0.98f)
            .semantics { contentDescription = "A home screen with $PRODUCT_NAME widgets on it" }
            .padding(14.rdp)
    ) {
        val unit = maxWidth / SCREEN_W
        Column(verticalArrangement = Arrangement.spacedBy(unit * GUTTER)) {
            Row(horizontalArrangement = Arrangement.spacedBy(unit * GUTTER)) {
                showcaseTiles.take(2).forEach { tile -> PlacedFace(faces[tile], tile, unit) }
            }
            WeekSlot(faces[showcaseTiles[2]], showcaseTiles[2], unit, phase)
            if (dock) {
                Row(
                    Modifier.fillMaxWidth().padding(top = unit * 6f, start = unit * 32f, end = unit * 32f),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    repeat(4) { Box(Modifier.size(unit * 38f).clip(CircleShape).background(Color.White.copy(alpha = 0.22f))) }
                }
            }
        }
    }
}

@Composable
private fun PlacedFace(face: ImageBitmap?, tile: WidgetTile, unit: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(unit * tile.w, unit * tile.h)) {
        if (face != null) Image(face, contentDescription = null, modifier = Modifier.fillMaxSize())
    }
}

/** The empty row the demo fills: a press, the home screen's menu, then the week dropping in. */
@Composable
private fun WeekSlot(face: ImageBitmap?, tile: WidgetTile, unit: Dp, phase: HowTo) {
    val placed = phase == HowTo.DROP || phase == HowTo.SHOWN
    val shown by animateFloatAsState(if (placed) 1f else 0f, spring(dampingRatio = 0.62f, stiffness = 420f), label = "weekDrop")
    val touching by animateFloatAsState(if (phase == HowTo.PRESS || phase == HowTo.MENU) 1f else 0f, tween(220), label = "touch")
    val ring = remember { Animatable(0f) }
    LaunchedEffect(phase) {
        if (phase != HowTo.PRESS) return@LaunchedEffect
        ring.snapTo(0f)
        ring.animateTo(1f, tween(1_000, easing = FastOutSlowInEasing))
    }
    val w = unit * tile.w
    val h = unit * tile.h
    // The press lands a third of the way in, so the menu has room to its right.
    val pressX = w * 0.3f
    Box(Modifier.size(w, h)) {
        if (shown < 1f) {
            Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - shown }) {
                val inset = 1.5.dp.toPx()
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.55f),
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2, size.height - inset * 2),
                    cornerRadius = CornerRadius(20.dp.toPx()),
                    style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx())))
                )
            }
        }
        PlacedFace(
            face,
            tile,
            unit,
            Modifier.graphicsLayer {
                alpha = shown.coerceIn(0f, 1f)
                scaleX = 0.86f + 0.14f * shown
                scaleY = 0.86f + 0.14f * shown
            }
        )
        if (touching > 0f) {
            Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = touching }) {
                val c = Offset(pressX.toPx(), size.height / 2)
                drawCircle(Color.White.copy(alpha = 0.5f * (1f - ring.value)), radius = (12.dp + 22.dp * ring.value).toPx(), center = c)
                drawCircle(Color.White.copy(alpha = 0.92f), radius = 10.dp.toPx(), center = c)
            }
        }
        AnimatedVisibility(
            visible = phase == HowTo.MENU,
            enter = fadeIn(tween(160)) + scaleIn(tween(220), initialScale = 0.85f),
            exit = fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.92f),
            modifier = Modifier.align(Alignment.CenterStart).offset(x = pressX + 18.dp)
        ) {
            HomeMenu()
        }
    }
}

/** A home screen's long-press menu, as most of them draw it. */
@Composable
private fun HomeMenu() {
    val colors = ZenTheme.colors
    Column(
        Modifier
            .width(136.rdp)
            .clip(RoundedCornerShape(16.rdp))
            .background(colors.surfaceElevated)
            .padding(6.rdp)
    ) {
        Text(
            "Wallpaper",
            Modifier.padding(horizontal = 10.rdp, vertical = 7.rdp),
            fontFamily = Geist,
            fontSize = 13.rsp,
            color = colors.textSecondary
        )
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.rdp)).background(colors.surfaceTint).padding(horizontal = 10.rdp, vertical = 7.rdp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WidgetsGlyph(colors.textBrand)
            Spacer(Modifier.width(8.rdp))
            Text("Widgets", fontFamily = Geist, fontWeight = FontWeight.SemiBold, fontSize = 13.rsp, color = colors.textPrimary)
        }
    }
}

/** Four rounded squares: the widgets icon most home screens use. */
@Composable
private fun WidgetsGlyph(color: Color) {
    Canvas(Modifier.size(12.rdp)) {
        val gap = size.width * 0.14f
        val cell = (size.width - gap) / 2
        for (row in 0..1) for (col in 0..1) {
            drawRoundRect(color, Offset(col * (cell + gap), row * (cell + gap)), Size(cell, cell), CornerRadius(cell * 0.3f))
        }
    }
}

@Composable
private fun HowToSteps(phase: HowTo) {
    val colors = ZenTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.rdp)) {
        howToSteps.forEachIndexed { i, text ->
            val active = phase.ordinal == i
            val tone by animateColorAsState(if (active || phase == HowTo.SHOWN) colors.textPrimary else colors.textTertiary, tween(240), label = "stepTone")
            val badge by animateColorAsState(if (active) colors.textBrand else colors.borderSubtle, tween(240), label = "stepBadge")
            val number by animateColorAsState(if (active) colors.textOnBrand else colors.textSecondary, tween(240), label = "stepNumber")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(24.rdp).clip(CircleShape).background(badge), contentAlignment = Alignment.Center) {
                    Text("${i + 1}", fontFamily = DepartureMono, fontSize = 12.rsp, color = number)
                }
                Spacer(Modifier.width(12.rdp))
                BrandedText(text, style = TextStyle(fontFamily = Geist, fontSize = 14.rsp, lineHeight = 20.rsp, color = tone))
            }
        }
    }
}
