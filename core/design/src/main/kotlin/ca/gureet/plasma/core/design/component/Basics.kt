// SPDX-License-Identifier: GPL-3.0-or-later
package ca.gureet.plasma.core.design.component

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import ca.gureet.plasma.core.design.ColorKeyLabel
import ca.gureet.plasma.core.design.Hairline
import ca.gureet.plasma.core.design.LocalReduceMotion
import ca.gureet.plasma.core.design.LocalRemoteMirror
import ca.gureet.plasma.core.design.LocalSaidAbove
import ca.gureet.plasma.core.design.PlasmaColors
import ca.gureet.plasma.core.design.PlasmaMotion
import ca.gureet.plasma.core.design.PlasmaShapes
import ca.gureet.plasma.core.design.PlasmaText
import ca.gureet.plasma.core.design.PlasmaType
import ca.gureet.plasma.core.design.forTalkBack
import ca.gureet.plasma.core.design.icon.PlasmaIcon
import ca.gureet.plasma.core.design.icon.PlasmaIcons
import ca.gureet.plasma.core.design.keptWhileStill
import ca.gureet.plasma.core.design.outline
import ca.gureet.plasma.core.design.plasmaStyle
import ca.gureet.plasma.core.design.px
import ca.gureet.plasma.core.model.Formats
import ca.gureet.plasma.core.model.PlasmaClock
import java.time.ZonedDateTime
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.delay

// ---- Time --------------------------------------------------------------------------------------

/** The clock everything reads. Tests and previews provide a fixed one. */
val LocalPlasmaClock = staticCompositionLocalOf { PlasmaClock.System }

/** The current time, updated at the start of every minute. */
@Composable
fun rememberNow(): State<ZonedDateTime> {
    val clock = LocalPlasmaClock.current
    val state = remember(clock) { mutableStateOf(clock.nowZoned()) }
    LaunchedEffect(clock) {
        while (true) {
            val now = clock.nowZoned()
            state.value = now
            delay((60 - now.second) * 1_000L - now.nano / 1_000_000L + 50L)
        }
    }
    return state
}

/** The 24-hour clock at the top right of most screens: 30 px, weight 500. */
@Composable
fun ClockText(modifier: Modifier = Modifier, style: TextStyle = PlasmaType.Clock) {
    val now by rememberNow()
    PlasmaText(Formats.time(now), style, modifier)
}

// ---- Images ------------------------------------------------------------------------------------

/**
 * Turns an image reference (a URL, or `fixture://name` for sample art) into a painter.
 * The app provides the resolver; Coil-backed URL loading arrives with real sources.
 */
fun interface ImageResolver {
    @Composable
    fun painter(model: String): Painter?
}

/**
 * An [ImageResolver] that decodes pictures, and can decode one no larger than it's drawn: a poster
 * from the network is often several times the size of its place on the screen (docs/decisions.md,
 * Snappier).
 */
interface SizedImageResolver : ImageResolver {
    /** [model]'s painter for a picture drawn within [size] (pixels) as [contentScale] places it there. */
    @Composable
    fun painter(model: String, size: IntSize, contentScale: ContentScale): Painter?
}

/**
 * An [ImageResolver] that can say when one of its pictures covers its place with nothing showing
 * through it (#127): the picture is there, every pixel of it is opaque, and any fade it arrives
 * with is over. What's drawn under such a picture is never seen.
 */
interface CoveringImageResolver : ImageResolver {
    /**
     * For [painter], which this resolver gave for [model]: null while its picture isn't there, or
     * lets what's under it show; otherwise how long after the picture is first drawn it's fully in,
     * in milliseconds, 0 for one that's simply there.
     */
    @Composable
    fun coversAfter(model: String, painter: Painter): Long?
}

/**
 * Whether a picture now covers the place it fills ([PlasmaImage]'s `cover`), for whatever is
 * drawn under it to read as it draws: a fill that nothing of would show needn't be painted (#127).
 */
@Stable
class PictureCover {
    var covers by mutableStateOf(false)
        internal set
}

/**
 * An [ImageResolver] that can say whether one of its pictures has come (#228): one from the network
 * takes a moment, or never comes, and words can stand in for it until it does ([wordsStandIn]).
 */
interface ArrivalImageResolver : ImageResolver {
    /** Whether [painter]'s picture, which this resolver gave for [model], is there to draw. */
    @Composable
    fun arrived(model: String, painter: Painter): Boolean
}

/**
 * An [ImageResolver] that can enlarge a picture there are smaller copies of on screen, and follow
 * focus among them without a wait ([PreviewImage]).
 */
interface PreviewImageResolver : ImageResolver {
    /**
     * [model]'s painter for a picture cropped to cover [size] (pixels). Until focus has [rested]
     * on it, the copy in memory, at once: the grid's, most often, and null when there's none.
     * Nothing is fetched or decoded for it, so it can change with every press. Once focus has, the
     * picture decoded for [size], taking the copy's place as it comes in.
     */
    @Composable
    fun preview(model: String, size: IntSize, rested: Boolean): Painter?
}

/**
 * Whether [PlasmaImage]'s picture has come ([PlasmaImage]'s `arrival`), for words that stand in for
 * it until it does (#228): a poster's title.
 */
@Stable
class PictureArrival {
    var there by mutableStateOf(false)
        internal set
}

/**
 * How long a picture can be on its way before words stand in for it (#228). One in memory or on
 * the TV's storage comes well within it, and never shows them.
 */
const val WORDS_AFTER_MS = 400L

/**
 * Whether words stand in for [model]'s picture (#228): a title or a name, set where the picture
 * goes. With no picture, always. One that isn't [there] [WORDS_AFTER_MS] after it was asked for,
 * or never comes, has them until it is; one that comes sooner never shows them.
 */
@Composable
fun wordsStandIn(model: String?, there: Boolean): Boolean {
    if (model == null) return true
    var late by remember(model) { mutableStateOf(false) }
    if (!there && !late) {
        LaunchedEffect(model) {
            delay(WORDS_AFTER_MS)
            late = true
        }
    }
    return late && !there
}

/** Whether [painter]'s picture, [model]'s, has come: always, where the resolver can't tell. */
@Composable
private fun arrived(model: String, painter: Painter): Boolean =
    (LocalImageResolver.current as? ArrivalImageResolver)?.arrived(model, painter) ?: true

val LocalImageResolver = staticCompositionLocalOf { ImageResolver { null } }

/** How much larger than its place a picture is decoded: room for focus to grow it (posters by 8 %). */
private const val DECODE_ROOM = 1.25f

/**
 * [model]'s painter for a picture drawn within [width] × [height] as [contentScale] places it: a
 * [SizedImageResolver] decodes it no larger than that needs, with [DECODE_ROOM] to spare.
 */
@Composable
private fun sizedPainter(model: String, width: Dp, height: Dp, contentScale: ContentScale): Painter? {
    val resolver = LocalImageResolver.current
    if (resolver !is SizedImageResolver) return resolver.painter(model)
    val size = with(LocalDensity.current) {
        IntSize((width.toPx() * DECODE_ROOM).roundToInt().coerceAtLeast(1), (height.toPx() * DECODE_ROOM).roundToInt().coerceAtLeast(1))
    }
    return resolver.painter(model, size, contentScale)
}

/**
 * An image from [model], cropped like CSS `object-fit: cover` around [alignment]; [placeholder] fills
 * while there's none. [colorFilter] darkens or tints it, as the boards' `filter: brightness()`.
 * [zoom] enlarges the crop around [zoomPivot], by default the same point, for a closer frame from
 * a wide shot (boards 03, 17 and 18 show the match at 2×). [drawnSize], when the caller knows the
 * size it's drawn at, lets a picture from the network be decoded no larger than that.
 *
 * [cover] is told when the picture covers all of this place with nothing showing through it, where
 * the resolver can say so ([CoveringImageResolver]): for a picture that fills what it's in.
 * [arrival] is told whether the picture has come ([ArrivalImageResolver]), for words that stand in
 * for it until it does (#228).
 */
@Composable
fun PlasmaImage(
    model: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
    placeholder: Color = PlasmaColors.Surface2,
    colorFilter: ColorFilter? = null,
    zoom: Float = 1f,
    zoomPivot: TransformOrigin? = null,
    drawnSize: DpSize? = null,
    cover: PictureCover? = null,
    arrival: PictureArrival? = null,
) {
    val painter = model?.let {
        if (drawnSize != null) sizedPainter(it, drawnSize.width * zoom, drawnSize.height * zoom, contentScale) else LocalImageResolver.current.painter(it)
    }
    Painted(model, painter, modifier, contentScale, alignment, placeholder, colorFilter, zoom, zoomPivot, cover, arrival)
}

/**
 * The picture of what has focus, enlarged beside the smaller pictures focus moves among: the
 * poster in Movies' and Series' preview, filling [size]. While focus moves, held keys included,
 * it's the copy in memory, which changes in the frame that focus does; once focus has [rested] on
 * it, it's decoded for its own size and takes the copy's place, where the resolver can do so
 * ([PreviewImageResolver]). [cover] and [arrival] are told as [PlasmaImage] tells them. While
 * there's no picture it draws nothing, so what's under it shows.
 */
@Composable
fun PreviewImage(
    model: String?,
    rested: Boolean,
    size: DpSize,
    modifier: Modifier = Modifier,
    cover: PictureCover? = null,
    arrival: PictureArrival? = null,
) {
    val resolver = LocalImageResolver.current
    val painter = model?.let {
        if (resolver is PreviewImageResolver) {
            resolver.preview(it, with(LocalDensity.current) { IntSize(size.width.roundToPx(), size.height.roundToPx()) }, rested)
        } else {
            resolver.painter(it)
        }
    }
    Painted(model, painter, modifier.size(size), placeholder = Color.Transparent, cover = cover, arrival = arrival)
}

/** [painter], which is [model]'s, drawn as [PlasmaImage] says, or [placeholder] while there's none. */
@Composable
private fun Painted(
    model: String?,
    painter: Painter?,
    modifier: Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
    placeholder: Color = PlasmaColors.Surface2,
    colorFilter: ColorFilter? = null,
    zoom: Float = 1f,
    zoomPivot: TransformOrigin? = null,
    cover: PictureCover? = null,
    arrival: PictureArrival? = null,
) {
    if (arrival != null) {
        val there = model != null && painter != null && arrived(model, painter)
        SideEffect { arrival.there = there }
    }
    // Cropped to fill its place, at its own size or larger, and drawn as it is: then an opaque picture covers the place.
    val fills = contentScale == ContentScale.Crop && zoom >= 1f && colorFilter == null
    val watched = if (cover != null) watchCover(cover, model?.takeIf { painter != null && fills }, painter) else Modifier
    if (painter == null) {
        Box(modifier.background(placeholder))
    } else {
        Image(
            painter,
            contentDescription = null,
            modifier = (if (zoom == 1f) modifier else modifier.clipToBounds().zoomed(zoom, zoomPivot ?: alignment.origin())).then(watched),
            contentScale = contentScale,
            alignment = alignment,
            colorFilter = colorFilter,
        )
    }
}

/**
 * Tells [cover] whether [painter]'s picture, [model]'s, covers its place: at once for one that's
 * simply there, and for one that fades in as it arrives, once that fade has had its time since
 * the picture's first frame. A fade starts when the picture is first drawn, which for a row made
 * ahead of its turn on screen can be long after the picture arrived; so the first frame is watched
 * for, with the modifier this gives the picture. With no [model], nothing covers.
 */
@Composable
private fun watchCover(cover: PictureCover, model: String?, painter: Painter?): Modifier {
    val after = if (model != null && painter != null) (LocalImageResolver.current as? CoveringImageResolver)?.coversAfter(model, painter) else null
    val drawn = remember(painter, after) { mutableStateOf(false) }
    val fullyIn = remember(painter, after) { mutableStateOf(after == 0L) }
    LaunchedEffect(fullyIn, drawn.value) {
        if (after != null && after > 0L && drawn.value) {
            delay(after)
            fullyIn.value = true
        }
    }
    val covers = after != null && fullyIn.value
    // Before this frame is drawn: a picture that has just given way to another covers nothing.
    SideEffect { cover.covers = covers }
    DisposableEffect(cover) { onDispose { cover.covers = false } }
    return if (after != null && after > 0L && !drawn.value) {
        Modifier.drawWithContent {
            drawContent()
            drawn.value = true
        }
    } else {
        Modifier
    }
}

/**
 * A picture and how it's framed: cropped around [alignment] and [zoom]ed in about the same point.
 * Recordings, catch-up programmes and other thumbnails carry one.
 */
@Immutable
data class Art(val image: String?, val alignment: Alignment = Alignment.Center, val zoom: Float = 1f)

/** [art] filling [modifier]'s bounds, framed as it says. */
@Composable
fun PlasmaImage(art: Art, modifier: Modifier = Modifier, placeholder: Color = PlasmaColors.Surface2) {
    PlasmaImage(art.image, modifier, alignment = art.alignment, placeholder = placeholder, zoom = art.zoom)
}

private fun Modifier.zoomed(zoom: Float, pivot: TransformOrigin): Modifier = graphicsLayer {
    scaleX = zoom
    scaleY = zoom
    transformOrigin = pivot
}

/** The point an alignment crops around: zooming in about `object-position: 50% 71%` keeps that point still. */
private fun Alignment.origin(): TransformOrigin = (this as? BiasAlignment)
    ?.let { TransformOrigin((it.horizontalBias + 1f) / 2f, (it.verticalBias + 1f) / 2f) }
    ?: TransformOrigin.Center

/** CSS `filter: brightness(b)`: scales the colour channels by [brightness]. */
fun brightness(brightness: Float): ColorFilter = ColorFilter.colorMatrix(
    ColorMatrix().apply { setToScale(brightness, brightness, brightness, 1f) },
)

/** A focal-point alignment like CSS `object-position: 60% 40%`. */
fun focal(xPercent: Float, yPercent: Float): Alignment = BiasAlignment(
    horizontalBias = xPercent / 50f - 1f,
    verticalBias = yPercent / 50f - 1f,
)

/**
 * A channel logo on a plate (brief 2.7): logos fit within 80 % of the plate's width and 55 % of its
 * height. When there's no logo, the channel name is set on the plate instead, as it is while the
 * logo is on its way, or if it never comes (#228).
 */
@Composable
fun LogoPlate(
    logo: String?,
    name: String,
    width: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
    logoSize: LogoSize? = null,
    logoHeight: Dp = height * 0.62f,
    color: Color = PlasmaColors.Plate,
    shape: Shape = PlasmaShapes.Plate,
    fallbackStyle: TextStyle = plasmaStyle(15f, 600),
    fallbackColor: Color = PlasmaColors.TextSoft2,
) {
    Box(
        modifier.size(width, height).clip(shape).background(color),
        contentAlignment = Alignment.Center,
    ) {
        // One painter for the logo, the size it's drawn at.
        val painter = logo?.let { if (logoSize != null) logoPainter(it, logoSize) else sizedPainter(it, width * 0.86f, logoHeight, ContentScale.Fit) }
        when {
            painter == null -> PlateName(name, fallbackStyle, fallbackColor)
            // Sized by its picture, it has the name until the picture's known.
            logoSize != null -> SizedLogo(painter, name, logoSize)
            else -> {
                Image(
                    painter, contentDescription = name,
                    modifier = Modifier.widthIn(max = width * 0.86f).height(logoHeight).forTalkBack(LocalSaidAbove.current),
                    contentScale = ContentScale.Fit,
                )
                // The name, over a logo that hasn't come: it draws nothing until it does.
                if (wordsStandIn(logo, logo != null && arrived(logo, painter))) PlateName(name, fallbackStyle, fallbackColor)
            }
        }
    }
}

/** A channel's name set on its plate, in place of its logo. */
@Composable
private fun PlateName(name: String, style: TextStyle, color: Color) {
    PlasmaText(name, style, Modifier.padding(horizontal = 8.px), color = color, maxLines = 2, align = TextAlign.Center)
}

/**
 * A logo straight on imagery or video (no plate), [height] tall; the channel's name in its place
 * while there's none, as while it's on its way or if it never comes (#228).
 */
@Composable
fun LogoImage(logo: String?, name: String, height: Dp, modifier: Modifier = Modifier) {
    val painter = logo?.let { LocalImageResolver.current.painter(it) }
    // The painter is asked for either way, so the logo keeps coming while the name stands in.
    val there = logo != null && painter != null && arrived(logo, painter)
    if (painter != null && !wordsStandIn(logo, there)) {
        Image(painter, contentDescription = name, modifier = modifier.height(height).forTalkBack(LocalSaidAbove.current), contentScale = ContentScale.FillHeight)
    } else {
        PlasmaText(name, plasmaStyle(22f, 700), modifier)
    }
}

/**
 * How big a logo is drawn on imagery. Logos come in every shape, so they're sized by area rather
 * than height: a wide logo is drawn shorter and a squarer one taller, so they all look the same
 * size. This is what the boards do by hand (Wildframe 24 px tall, Northline 31, Cinema Prime 36).
 * All values are board pixels.
 */
@Immutable
class LogoSize(val areaPx: Float, val maxHeightPx: Float, val maxWidthPx: Float) {
    companion object {
        /** Favorite Channels and other 352 × 198 live thumbnails. */
        val Thumbnail = LogoSize(2_800f, 36f, 150f)

        /** 400 × 225 cards: Continue Watching, Search. */
        val Card = LogoSize(3_100f, 38f, 160f)

        /** The Home hero (Arena Sports 1 at 56 px tall). */
        val Hero = LogoSize(6_400f, 64f, 260f)

        /** On a 150 × 66 plate in the Live TV list (Arena Sports 1 at 42 px tall, Velocity at 26). */
        val Plate = LogoSize(3_550f, 44f, 136f)

        /** The Guide's channel column and selected programme (Arena Sports 1 at 46–48 px tall). */
        val Guide = LogoSize(4_300f, 48f, 190f)

        /** The player overlay (Arena Sports 1 at 50 px tall). */
        val Player = LogoSize(5_100f, 56f, 220f)

        /** On a 104 × 52 plate: the zap banner's neighbouring channels (Courtside+ at 24 px tall). */
        val Small = LogoSize(2_200f, 36f, 92f)

        /** Inline with a line of text, as in the reminder toast (Arena Sports 1 at 30 px tall). */
        val Inline = LogoSize(1_830f, 32f, 96f)

        /** On a Multiview tile (Arena Sports 1 at 40 px tall, Velocity at 24). */
        val Multiview = LogoSize(3_250f, 40f, 160f)

        /** On a 327 × 184 recording (Arena Sports 1 at 34 px tall, Wildframe at 22, Velocity at 21). */
        val Recording = LogoSize(2_350f, 36f, 120f)

        /** Alone on a catch-up row's 192 × 108 thumbnail (Arena Sports 1 at 44 px tall). */
        val RowThumbnail = LogoSize(3_900f, 44f, 150f)

        /** Alone on a card with no art (Search, Arena Sports 1 at 72 px tall). */
        val Fallback = LogoSize(10_500f, 80f, 280f)
    }
}

/** A logo straight on imagery or video, sized by [size] (see [LogoSize]). Without a logo, the name. */
@Composable
fun LogoImage(
    logo: String?,
    name: String,
    size: LogoSize,
    modifier: Modifier = Modifier,
    fallbackStyle: TextStyle = plasmaStyle(22f, 700),
) {
    SizedLogo(logo?.let { logoPainter(it, size) }, name, size, modifier, fallbackStyle)
}

/** [logo]'s painter for a logo drawn at [size]: never wider or taller than its largest. */
@Composable
private fun logoPainter(logo: String, size: LogoSize): Painter? = sizedPainter(logo, size.maxWidthPx.px, size.maxHeightPx.px, ContentScale.Fit)

/** [LogoImage] with its painter: sized by [size] once its picture is known, the name until then. */
@Composable
private fun SizedLogo(
    painter: Painter?,
    name: String,
    size: LogoSize,
    modifier: Modifier = Modifier,
    fallbackStyle: TextStyle = plasmaStyle(22f, 700),
) {
    val intrinsic = painter?.intrinsicSize
    if (painter == null || intrinsic == null || !intrinsic.isSpecified || intrinsic.width <= 0f || intrinsic.height <= 0f) {
        PlasmaText(name, fallbackStyle, modifier)
        return
    }
    val aspect = intrinsic.width / intrinsic.height
    var heightPx = minOf(sqrt(size.areaPx / aspect), size.maxHeightPx)
    var widthPx = heightPx * aspect
    if (widthPx > size.maxWidthPx) {
        widthPx = size.maxWidthPx
        heightPx = widthPx / aspect
    }
    Image(painter, contentDescription = name, modifier = modifier.size(widthPx.px, heightPx.px).forTalkBack(LocalSaidAbove.current), contentScale = ContentScale.Fit)
}

// ---- Badges and status ---------------------------------------------------------------------------

/** "● LIVE" (or REC): a red dot and the word, inline. */
@Composable
fun LiveMark(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = plasmaStyle(20f, 600, trackingPx = 1.6f),
    dot: Dp = 10.px,
    gap: Dp = 10.px,
    dotColor: Color = PlasmaColors.Live,
    color: Color = PlasmaColors.Text,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
        Box(Modifier.size(dot).background(dotColor, CircleShape))
        PlasmaText(text, style, color = color)
    }
}

/** LIVE, REC or CATCH-UP on top of an image: in a dark pill (brief 2.9). */
@Composable
fun ImageBadge(
    text: String,
    modifier: Modifier = Modifier,
    background: Color = PlasmaColors.black(0.6f),
    trackingPx: Float = 1.2f,
    weight: Int = 600,
    leading: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier.height(30.px).background(background, PlasmaShapes.Pill).padding(horizontal = 10.px),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.px),
    ) {
        leading?.invoke()
        PlasmaText(text, plasmaStyle(15f, weight, trackingPx = trackingPx, tabular = true), color = Color.White)
    }
}

/** "Watched": a check in a 30 px dark circle, on an image (brief 2.9). */
@Composable
fun WatchedBadge(modifier: Modifier = Modifier, background: Color = PlasmaColors.black(0.62f)) {
    Box(modifier.size(30.px).background(background, CircleShape), contentAlignment = Alignment.Center) {
        PlasmaIcon(PlasmaIcons.Check, 16.px, tint = Color.White, stroke = 3f)
    }
}

/** A red dot for [ImageBadge]. */
@Composable
fun RedDot(size: Dp = 8.px, color: Color = PlasmaColors.Live) {
    Box(Modifier.size(size).background(color, CircleShape))
}

/**
 * Technical badges: 4K, HDR, HD, 5.1, CC, 50 FPS, 13+ (outlined, brief 2.9). As on the boards, the
 * 26 px height and the padding are inside the border, so the badge is 28 px tall.
 */
@Composable
fun TechBadge(
    text: String,
    modifier: Modifier = Modifier,
    borderColor: Color = Color(0x73FFFFFF),
    color: Color = PlasmaColors.TextSoft3,
) {
    Box(
        modifier.outline(Hairline, borderColor, PlasmaShapes.Badge).height(26.px).padding(horizontal = 7.px),
        contentAlignment = Alignment.Center,
    ) {
        PlasmaText(text, plasmaStyle(15f, 700, trackingPx = 0.4f), color = color)
    }
}

/** "NEW EPISODE", "3 EPISODES": filled poster badges. */
@Composable
fun PosterBadge(text: String, modifier: Modifier = Modifier, background: Color = PlasmaColors.bg(0.82f)) {
    Box(modifier.height(28.px).background(background, RoundedCornerShape(6.px)).padding(horizontal = 9.px), contentAlignment = Alignment.Center) {
        PlasmaText(text, plasmaStyle(14f, 700, trackingPx = 1f), color = PlasmaColors.Text)
    }
}

/** A 10 px status dot (green connected, amber stale, grey standby, red error). */
@Composable
fun StatusDot(color: Color, modifier: Modifier = Modifier, size: Dp = 10.px) {
    Box(modifier.size(size).background(color, CircleShape))
}

/**
 * A progress bar: a track and a fill in the accent (or red while recording). A new value eases in
 * over 200 ms rather than jumping (brief 2.6); with Reduce Motion it jumps. A new [key] (another
 * program in the same place) shows its value at once.
 */
@Composable
fun ProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    height: Dp = 5.px,
    color: Color = ca.gureet.plasma.core.design.LocalAccent.current,
    track: Color = Color(0x38FFFFFF),
    rounded: Boolean = true,
    key: Any? = null,
) {
    val shape = if (rounded) RoundedCornerShape(height / 2) else RoundedCornerShape(0.px)
    val target = fraction.coerceIn(0f, 1f)
    val reduceMotion = LocalReduceMotion.current
    val shown = remember(key) { Animatable(target) }
    LaunchedEffect(shown, target, reduceMotion) {
        when {
            shown.targetValue == target -> Unit
            reduceMotion -> shown.snapTo(target)
            else -> shown.animateTo(target, PlasmaMotion.progress())
        }
    }
    Box(modifier.height(height).clip(shape).background(track)) {
        // The fill's width follows the value as it lays out, so easing it doesn't compose again.
        Box(Modifier.fillMaxHeight().fillWidth { shown.value }.clip(shape).background(color))
    }
}

/**
 * `fillMaxWidth(fraction)`, to the pixel, with the [fraction] read as it measures: an animated
 * value then lays out again each frame without composing.
 */
private fun Modifier.fillWidth(fraction: () -> Float): Modifier = layout { measurable, constraints ->
    val fixed = if (constraints.hasBoundedWidth) {
        val width = (constraints.maxWidth * fraction()).roundToInt().coerceIn(constraints.minWidth, constraints.maxWidth)
        constraints.copy(minWidth = width, maxWidth = width)
    } else {
        constraints
    }
    val placeable = measurable.measure(fixed)
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

// ---- Footer key hints ----------------------------------------------------------------------------

/**
 * How key hints are drawn: on Plasma's dark screens (board 07), or brighter over video (boards 10
 * and 11), where the caps and labels need more contrast.
 */
enum class HintTone(internal val cap: Color, internal val capText: Color, internal val label: Color) {
    Screen(PlasmaColors.white(0.1f), PlasmaColors.TextSoft2, PlasmaColors.Text3),
    Video(PlasmaColors.white(0.12f), PlasmaColors.TextSoft3, PlasmaColors.Text2),
}

/** A remote key drawn as a small cap: "OK", "0–9", "CH ±" (board 07 footer). */
@Composable
fun KeyCap(label: String, modifier: Modifier = Modifier, tone: HintTone = HintTone.Screen) {
    Box(
        modifier.height(30.px).widthIn(min = 30.px).background(tone.cap, PlasmaShapes.Pill).padding(horizontal = 8.px),
        contentAlignment = Alignment.Center,
    ) {
        PlasmaText(label, plasmaStyle(15f, 600, tabular = true), color = tone.capText)
    }
}

/** A key cap holding an icon instead of a label (◀, ≡, ↺). */
@Composable
fun KeyCapIcon(modifier: Modifier = Modifier, tone: HintTone = HintTone.Screen, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier.height(30.px).widthIn(min = 30.px).background(tone.cap, PlasmaShapes.Pill).padding(horizontal = 8.px),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

enum class ColorKey(val color: Color) {
    Red(PlasmaColors.KeyRed), Green(PlasmaColors.KeyGreen), Yellow(PlasmaColors.KeyYellow), Blue(PlasmaColors.KeyBlue)
}

/** A color key's 14 px square. */
@Composable
fun ColorKeySquare(key: ColorKey, modifier: Modifier = Modifier) {
    Box(modifier.size(14.px).background(key.color, RoundedCornerShape(3.px)))
}

/** A color-key hint: the key's square and its label, which the phone remote's key shows too (brief 5.21). */
@Composable
fun ColorKeyHint(key: ColorKey, label: String, modifier: Modifier = Modifier, tone: HintTone = HintTone.Screen) {
    val mirror = LocalRemoteMirror.current
    if (mirror != null) {
        DisposableEffect(mirror, key, label) {
            val hint = ColorKeyLabel(key.name.lowercase(), label)
            mirror.show(hint)
            onDispose { mirror.hide(hint) }
        }
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.px)) {
        ColorKeySquare(key)
        PlasmaText(label, FooterLabel, color = tone.label)
    }
}

/** A remote-key hint: a key cap and what it does. */
@Composable
fun KeyHint(label: String, action: String, modifier: Modifier = Modifier, tone: HintTone = HintTone.Screen) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.px)) {
        KeyCap(label, tone = tone)
        PlasmaText(action, FooterLabel, color = tone.label)
    }
}

/** A remote-key hint with an icon on the cap. */
@Composable
fun KeyHint(
    icon: PlasmaIcons,
    action: String,
    modifier: Modifier = Modifier,
    iconSize: Dp = 15.px,
    tone: HintTone = HintTone.Screen,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.px)) {
        KeyCapIcon(tone = tone) { PlasmaIcon(icon, iconSize, tint = tone.capText) }
        PlasmaText(action, FooterLabel, color = tone.label)
    }
}

private val FooterLabel = plasmaStyle(21f, 500)

/** One entry in a [KeyFooter]'s right-hand group. */
@Immutable
class FooterKey private constructor(val label: String?, val icon: PlasmaIcons?, val iconSize: Dp, val action: String) {
    constructor(label: String, action: String) : this(label, null, 0.px, action)
    constructor(icon: PlasmaIcons, action: String, iconSize: Dp = 15.px) : this(null, icon, iconSize, action)
}

@Composable
private fun FooterKeys(keys: List<FooterKey>, tone: HintTone) {
    Row(horizontalArrangement = Arrangement.spacedBy(28.px), verticalAlignment = Alignment.CenterVertically) {
        for (key in keys) {
            if (key.icon != null) {
                KeyHint(key.icon, key.action, iconSize = key.iconSize, tone = tone)
            } else {
                KeyHint(key.label.orEmpty(), key.action, tone = tone)
            }
        }
    }
}

/**
 * The footer on list screens (board 07): colour keys on the left, remote keys on the right,
 * at y 992 between the side margins. Hints are shortcuts; everything also works with OK and Menu.
 * [leading] replaces the colour keys (the player's clock on board 11).
 */
@Composable
fun KeyFooter(
    colorKeys: List<Pair<ColorKey, String>>,
    keys: List<FooterKey>,
    modifier: Modifier = Modifier,
    tone: HintTone = HintTone.Screen,
    leading: (@Composable () -> Unit)? = null,
) {
    Row(
        // Kept as a layer, from the hints' own top: they're still while the screen above moves (#127).
        modifier.padding(start = 96.px, top = 992.px).keptWhileStill().width(1728.px).height(36.px),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(30.px), verticalAlignment = Alignment.CenterVertically) {
                for ((key, label) in colorKeys) ColorKeyHint(key, label, tone = tone)
            }
        }
        Box(Modifier.weight(1f))
        FooterKeys(keys, tone)
    }
}

/** Key hints centred at the bottom, under a sheet (board 10). */
@Composable
fun CenteredKeyFooter(keys: List<FooterKey>, modifier: Modifier = Modifier, tone: HintTone = HintTone.Video) {
    Box(modifier.padding(start = 96.px, top = 992.px).keptWhileStill().width(1728.px).height(36.px), contentAlignment = Alignment.Center) {
        FooterKeys(keys, tone)
    }
}

// ---- Scrims ---------------------------------------------------------------------------------------

/** A vertical gradient from [stops] (fraction to colour), like the boards' scrims. */
fun verticalScrim(vararg stops: Pair<Float, Color>): Brush = Brush.verticalGradient(*stops)

/** A horizontal gradient from [stops]. */
fun horizontalScrim(vararg stops: Pair<Float, Color>): Brush = Brush.horizontalGradient(*stops)

/** Fills the parent with [brush]. */
@Composable
fun Scrim(brush: Brush, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(brush))
}

/** A thin divider. */
@Composable
fun Divider(modifier: Modifier = Modifier, color: Color = PlasmaColors.Divider, vertical: Boolean = false) {
    if (vertical) Box(modifier.width(1.px).background(color)) else Box(modifier.height(1.px).background(color))
}
