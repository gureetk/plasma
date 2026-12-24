// SPDX-License-Identifier: GPL-3.0-or-later
package ca.gureet.plasma

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import coil3.BitmapImage
import coil3.ImageLoader
import coil3.compose.asPainter
import coil3.compose.rememberAsyncImagePainter
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Scale

/*
 * The enlarged poster beside Movies' and Series' grids (docs/decisions.md, An enlarged poster
 * beside the grid). It's of a title whose small poster is in the grid, so there's nearly always a
 * copy of it in memory: small, but there.
 */

/**
 * [model]'s picture, enlarged to cover [size] (pixels).
 *
 * While focus moves ([rested] false) it's the [copyInMemory], there in the frame focus moved in,
 * and null when there's none. Nothing is asked for, so a held key starts no loads. Once focus has
 * rested on it, it's the [enlargedRequest]'s, which fades in over [fadeMs] on top of that copy.
 */
@Composable
internal fun previewPainter(loader: ImageLoader, model: String, size: IntSize, rested: Boolean, fadeMs: Int): Painter? {
    val context = LocalContext.current
    if (!rested) return remember(context, loader, model, size) { copyInMemory(context, loader, model, size) }
    val request = remember(context, loader, model, size) { enlargedRequest(context, loader, model, size, fadeMs) }
    // Cropped as it's drawn, so its fade in crops both copies alike.
    return rememberAsyncImagePainter(request, loader, contentScale = ContentScale.Crop)
}

/**
 * [model] decoded for [size], under a name of its own in memory: the grid's copy stays there for
 * the grid, and neither takes the other's place. The grid's copy shows until it's there, and
 * stays if it can't be had.
 */
internal fun enlargedRequest(context: Context, loader: ImageLoader, model: String, size: IntSize, fadeMs: Int): ImageRequest =
    ImageRequest.Builder(context)
        .data(model)
        .size(size.width.coerceAtLeast(1), size.height.coerceAtLeast(1))
        .scale(Scale.FILL)
        .memoryCacheKeyExtra(ENLARGED, size.name())
        .placeholderMemoryCacheKey(gridCopy(model))
        .error { loader.memoryCache?.get(gridCopy(model))?.image }
        .crossfade(fadeMs)
        .build()

/** [model]'s sharpest copy in memory: the enlarged one, if focus rested on it lately, else the grid's. */
internal fun copyInMemory(context: Context, loader: ImageLoader, model: String, size: IntSize): CopyInMemory? {
    val memory = loader.memoryCache ?: return null
    val image = (memory[enlargedCopy(model, size)] ?: memory[gridCopy(model)])?.image ?: return null
    return CopyInMemory(image.asPainter(context), opaque = (image as? BitmapImage)?.bitmap?.hasAlpha() == false)
}

/** What Coil calls a picture in memory that's asked for by its address alone, as the grid's posters are. */
private fun gridCopy(model: String) = MemoryCache.Key(model)

/** What it calls the enlarged one: [previewPainter]'s request says the same. */
private fun enlargedCopy(model: String, size: IntSize) = MemoryCache.Key(model, mapOf(ENLARGED to size.name()))

private fun IntSize.name() = "${width}x$height"

private const val ENLARGED = "plasma#enlarged"

/** A picture that was in memory when it was asked for. [opaque] when nothing shows through it. */
internal class CopyInMemory(private val picture: Painter, val opaque: Boolean) : Painter() {
    override val intrinsicSize: Size get() = picture.intrinsicSize

    override fun DrawScope.onDraw() = with(picture) { draw(size) }
}
