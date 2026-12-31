package com.bydmate.app.data.car

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [32])
class CarPicturesTest {

    @get:Rule val folder = TemporaryFolder()
    private val server = MockWebServer()
    private val body = ByteArray(4096) { (it * 7).toByte() }
    private val picture = CarPicture("test_car", setOf("x"), body.size, sha256(body))
    private lateinit var downloader: CarPictureDownloader

    @Before
    fun setUp() {
        server.start()
        downloader = CarPictureDownloader(OkHttpClient(), File(folder.root, "pics"), server.url("/v1/").toString())
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun `every listed picture is the file in the repository`() {
        val dir = File("../car-pictures/v1").takeIf { it.isDirectory } ?: File("car-pictures/v1")
        val photos = CarPictures.ALL.filter { it.model == null }
        photos.forEach {
            val file = File(dir, it.fileName)
            assertTrue("missing ${it.fileName}", file.isFile)
            assertEquals(it.fileName, it.bytes, file.length().toInt())
            assertEquals(it.fileName, it.sha256, sha256(file.readBytes()))
        }
        assertEquals(photos.map { it.fileName }.sorted(), dir.list()!!.filter { it.endsWith(".webp") }.sorted())
    }

    @Test
    fun `pictures only name cars of the list`() {
        CarPictures.ALL.flatMap { it.carIds }.forEach { assertNotNull(it, EgyptCars.byId(it)) }
    }

    @Test
    fun `the Sealion 06 comes with the app in three colours`() {
        assertEquals(setOf(CarColour.SAND, CarColour.WHITE, CarColour.GREY), CarPictures.coloursFor("sealion_06_ev_78").toSet())
        CarColour.entries.forEach { assertNotNull(CarPictures.find("sealion_06_ev_78", it)?.model) }
    }

    @Test
    fun `a good file is stored once`() = runBlocking {
        server.enqueue(MockResponse().setBody(Buffer().write(body)))
        assertNull(downloader.localFile(picture))
        assertTrue(downloader.fetch(picture))
        assertArrayEquals(body, downloader.localFile(picture)!!.readBytes())
        assertTrue(downloader.fetch(picture))
        assertEquals(1, server.requestCount)
        assertEquals("/v1/test_car.webp", server.takeRequest().path)
    }

    @Test
    fun `a wrong, long, short or missing file is never kept`() = runBlocking {
        val changed = body.copyOf().also { it[10] = 99 }
        server.enqueue(MockResponse().setBody(Buffer().write(changed)))
        server.enqueue(MockResponse().setBody(Buffer().write(body + 1)))
        server.enqueue(MockResponse().setBody(Buffer().write(body.copyOf(100))))
        server.enqueue(MockResponse().setResponseCode(404))
        repeat(4) { assertFalse(downloader.fetch(picture)) }
        assertNull(downloader.localFile(picture))
        assertTrue(File(folder.root, "pics").list().isNullOrEmpty())
    }

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
