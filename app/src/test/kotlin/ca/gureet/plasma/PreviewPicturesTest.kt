// SPDX-License-Identifier: GPL-3.0-or-later
package ca.gureet.plasma

import android.Manifest
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.memory.MemoryCache
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.bitmapConfig
import coil3.size.Scale
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The poster enlarged beside Movies' and Series' grids, with Plasma's own loader and a server that
 * counts what it's asked for (docs/decisions.md, An enlarged poster beside the grid).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class PreviewPicturesTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val server = MockWebServer()
    private val http = OkHttpClient()
    private lateinit var loader: ImageLoader

    /** How long the server takes over a picture. */
    @Volatile private var answersAfterMs = 0L

    @Before fun start() {
        // Coil takes the network to be there when it isn't allowed to ask.
        shadowOf(context).denyPermissions(Manifest.permission.ACCESS_NETWORK_STATE)
        // Larger than either place for it, as posters are.
        val poster = ByteArrayOutputStream().also { out ->
            Bitmap.createBitmap(800, 1_200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }.toByteArray()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.url.encodedPath == "/gone.jpg") {
                    MockResponse(code = 404)
                } else {
                    MockResponse.Builder().body(Buffer().write(poster)).headersDelay(answersAfterMs, TimeUnit.MILLISECONDS).build()
                }
        }
        server.start()
        // Not a hardware bitmap, which needs a GPU: Coil then decodes with BitmapFactory.
        loader = pictureLoader(context, http, PictureWatch()).newBuilder().bitmapConfig(Bitmap.Config.RGB_565).build()
    }

    @After fun stop() {
        loader.shutdown()
        server.close()
        http.dispatcher.executorService.shutdown()
        http.connectionPool.evictAll()
    }

    private fun address(name: String) = server.url("/$name.jpg").toString()

    /** A poster as the grid asks for it: by its address alone, no larger than its place. */
    private suspend fun showInGrid(poster: String) = loader.execute(ImageRequest.Builder(context).data(poster).size(210, 315).scale(Scale.FILL).build())

    private suspend fun enlarge(poster: String) = loader.execute(enlargedRequest(context, loader, poster, ENLARGED_SIZE, fadeMs = 200))

    /** How wide the copy is that shows while focus moves; null without one. */
    private fun widthWhileMoving(poster: String): Int? = copyInMemory(context, loader, poster, ENLARGED_SIZE)?.intrinsicSize?.width?.toInt()

    @Test fun whileFocusMovesItsTheGridsCopyAndNothingIsAskedFor() = runBlocking {
        val neon = address("neon")
        assertNull(widthWhileMoving(neon))

        showInGrid(neon)
        assertEquals(1, server.requestCount)

        assertEquals(210, widthWhileMoving(neon))
        assertTrue(copyInMemory(context, loader, neon, ENLARGED_SIZE)!!.opaque)
        assertEquals(1, server.requestCount)
    }

    @Test fun onceFocusRestsItsDecodedLargerWithoutDownloadingItAgain() = runBlocking {
        val neon = address("neon")
        showInGrid(neon)

        val enlarged = enlarge(neon) as SuccessResult

        assertEquals(400, enlarged.image.width)
        assertEquals(DataSource.DISK, enlarged.dataSource)
        assertEquals(1, server.requestCount)
        // Focus coming back to it finds the sharp one, and the grid still has its own.
        assertEquals(400, widthWhileMoving(neon))
        assertEquals(210, loader.memoryCache!![MemoryCache.Key(neon)]!!.image.width)
        assertEquals(DataSource.MEMORY_CACHE, (showInGrid(neon) as SuccessResult).dataSource)
    }

    @Test fun aPosterStillComingForTheGridIsntDownloadedTwice() = runBlocking {
        answersAfterMs = 500
        val neon = address("neon")
        val grid = async(Dispatchers.IO) { showInGrid(neon) }
        // The grid's is on its way.
        server.takeRequest()

        assertEquals(400, (enlarge(neon) as SuccessResult).image.width)
        assertTrue(grid.await() is SuccessResult)
        assertEquals(1, server.requestCount)
    }

    @Test fun oneThatCantBeHadKeepsTheGridsCopy() = runBlocking {
        val gone = address("gone")
        // In memory still, though its server no longer has it.
        showInGrid(address("neon"))
        loader.memoryCache!![MemoryCache.Key(gone)] = loader.memoryCache!![MemoryCache.Key(address("neon"))]!!

        assertEquals(210, (enlarge(gone) as ErrorResult).image?.width)
    }

    private companion object {
        /** The preview's own size, in pixels at 1080p. */
        val ENLARGED_SIZE = IntSize(400, 600)
    }
}
