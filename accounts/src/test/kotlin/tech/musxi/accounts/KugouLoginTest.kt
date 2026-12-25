package tech.musxi.accounts

import android.content.Intent
import android.net.Uri
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import tech.musxi.accounts.KugouChannel.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class KugouLoginTest {
    @Test fun conceptOpensH5WithOneNestedAuthorizationUrl() {
        val intent = CONCEPT.intent("sample-key_7")
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("com.kugou.android.lite", intent.`package`)
        val uri = Uri.parse(intent.dataString!!)
        assertEquals("kugouyouth", uri.scheme)
        assertEquals("youth.kugou.com", uri.host)
        assertEquals(setOf("action", "url"), uri.queryParameterNames)
        assertEquals(listOf("3"), uri.getQueryParameters("action"))
        assertEquals(listOf("https://h5.kugou.com/apps/loginQRCode/html/index.html?appid=3116&qrcode=sample-key_7"),
            uri.getQueryParameters("url"))
    }

    @Test fun standardRetainsWeixinCommandAndOriginalUrl() {
        val intent = STANDARD.intent("sample-key")
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("com.kugou.android", intent.`package`)
        assertEquals("kugou", intent.scheme)
        assertEquals("start.weixin", intent.data!!.host)
        val payload = JSONObject(Uri.decode(intent.data!!.encodedQuery))
        assertEquals("303", payload.getString("cmd"))
        assertEquals(9, payload.getInt("type"))
        assertEquals(0, payload.getInt("action"))
        assertEquals("https://h5.kugou.com/apps/loginQRCode/html/index.html?qrcode=sample-key",
            payload.getJSONObject("jsonStr").getString("url"))
    }

    @Test fun clientRoutesRejectInvalidKeysAndQrNeverLaunchesAnIntent() {
        for (channel in listOf(CONCEPT, STANDARD)) {
            assertTrue(runCatching { channel.intent("a&redirect=bad") }.isFailure)
        }
        assertTrue(runCatching { QR.intent("key") }.isFailure)
    }

    @Test fun installedClientsAndPreferenceDetermineDefault() {
        assertEquals(QR, KugouClients(emptyList(), STANDARD).automatic)
        assertEquals(CONCEPT, KugouClients(listOf(CONCEPT), STANDARD).automatic)
        assertEquals(STANDARD, KugouClients(listOf(STANDARD), null).automatic)
        val both = listOf(CONCEPT, STANDARD)
        assertNull(KugouClients(both, null).automatic)
        assertEquals(STANDARD, KugouClients(both, STANDARD).automatic)
        assertEquals(CONCEPT, KugouClients(both, CONCEPT).automatic)
    }

    @Test fun missingClientDropsStalePreference() {
        val app = RuntimeEnvironment.getApplication()
        val login = KugouLogin(app)
        login.prefer(CONCEPT)
        assertNull(login.clients().preferred)
        assertFalse(app.getSharedPreferences("kugou-login", 0).contains("preferred"))
    }
}
