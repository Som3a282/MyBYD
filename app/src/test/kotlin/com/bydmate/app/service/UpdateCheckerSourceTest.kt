package com.bydmate.app.service

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.bydmate.app.data.backup.TelegramBackupSink
import com.bydmate.app.util.AppStrings
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Updates come from this build's own repository, and nothing goes to Telegram. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class UpdateCheckerSourceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val asked = mutableListOf<String>()

    private fun client(code: Int, body: String) = OkHttpClient.Builder().addInterceptor { chain ->
        asked += chain.request().url.toString()
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
            .code(code).message("x").body(body.toResponseBody()).build()
    }.build()

    private fun check(code: Int, body: String) = runBlocking {
        UpdateChecker(client(code, body), AppStrings(context)).checkForUpdate(context, forceCheck = true)
    }

    @Test
    fun `a newer release of this repository is offered`() {
        val url = "${UpdateChecker.REPO_URL}/releases/download/v99.0.0/MyBYD-v99.0.0.apk"
        val info = check(200, """{"tag_name":"v99.0.0","body":"n","assets":[{"name":"MyBYD-v99.0.0.apk","browser_download_url":"$url"}]}""")
        assertEquals("99.0.0", info?.version)
        assertEquals(url, info?.downloadUrl)
        assertEquals(listOf("https://api.github.com/repos/Som3a282/MyBYD/releases/latest"), asked)
    }

    @Test
    fun `no release yet and an old release offer nothing`() {
        assertNull(check(404, "{}"))
        assertNull(check(200, """{"tag_name":"v0.0.0","assets":[]}"""))
    }

    @Test
    fun `the Telegram sender the app gets never reaches the network`() {
        val result = runBlocking { TelegramBackupSink(client(200, """{"ok":true,"result":{"username":"b"}}""")).getMe("123456:abcdefghijklmnop") }
        assertTrue(result.isFailure)
        assertTrue(asked.isEmpty())
    }
}
