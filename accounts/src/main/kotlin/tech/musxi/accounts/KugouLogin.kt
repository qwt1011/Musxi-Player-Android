package tech.musxi.accounts

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import tech.musxi.loginpoc.KugouApi

enum class KugouChannel(val title: String, internal val target: String?) {
    CONCEPT("酷狗概念版", "com.kugou.android.lite"),
    STANDARD("酷狗音乐", "com.kugou.android"),
    QR("二维码", null);

    internal fun intent(key: String): Intent {
        val uri = when (this) {
            // Concept 5.3.4 can open its home screen for start.weixin without handling cmd 303.
            // Its H5 route reads the entire nested URL from one decoded query parameter.
            CONCEPT -> Uri.Builder().scheme("kugouyouth").authority("youth.kugou.com")
                .appendQueryParameter("action", "3")
                .appendQueryParameter("url", KugouApi.scannerUrl(key))
                .build()
            STANDARD -> {
                val page = JSONObject().put("url", KugouApi.authorizationUrl(key)).put("title", "扫码结果")
                val payload = JSONObject().put("cmd", "303").put("jsonStr", page).put("type", 9).put("action", 0)
                Uri.parse("kugou://start.weixin?" + Uri.encode(payload.toString()))
            }
            QR -> error("QR login does not launch a client")
        }
        return Intent(Intent.ACTION_VIEW, uri).setPackage(requireNotNull(target))
    }
}

data class KugouClients(val installed: List<KugouChannel>, val preferred: KugouChannel?) {
    val automatic: KugouChannel? get() = when {
        installed.isEmpty() -> KugouChannel.QR
        installed.size == 1 -> installed.single()
        else -> preferred?.takeIf { it in installed }
    }
}

/** Display-only state. The key and the verified candidate never leave the account worker. */
class KugouPrompt internal constructor(
    val token: Long,
    val channel: KugouChannel,
    val qr: Bitmap? = null,
    val message: String? = null,
    val switchTo: String? = null,
    val ended: Boolean = false,
)

class KugouLogin internal constructor(private val app: Context) {
    private val prefs = app.getSharedPreferences("kugou-login", Context.MODE_PRIVATE)
    private val current = MutableStateFlow<KugouPrompt?>(null)
    val prompt = current.asStateFlow()
    internal val images = TemporaryLoginImage(app, "kugou")

    fun clients(): KugouClients {
        val available = KugouChannel.entries.filter { channel ->
            val target = channel.target ?: return@filter false
            runCatching { app.packageManager.getApplicationInfo(target, 0).enabled }.getOrDefault(false)
        }
        val value = prefs.getString("preferred", null)
        val preferred = available.find { it.name == value }
        if (value != null && preferred == null) prefer(null)
        return KugouClients(available, preferred)
    }

    fun prefer(channel: KugouChannel?) {
        require(channel != KugouChannel.QR)
        prefs.edit().putString("preferred", channel?.name).apply()
    }

    val lastChannel: KugouChannel?
        get() = KugouChannel.entries.find { it.name == prefs.getString("last", null) }

    internal fun record(channel: KugouChannel?) {
        prefs.edit().putString("last", channel?.name).apply()
    }

    internal fun show(value: KugouPrompt) { current.value = value }
    internal fun clear(token: Long) { current.update { it?.takeUnless { item -> item.token == token } } }
    fun dismissError(token: Long) {
        current.update { it?.takeUnless { item -> item.token == token && item.ended } }
    }
}
