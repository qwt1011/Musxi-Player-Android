package tech.musxi.player.ui.account

import android.content.Context
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tech.musxi.accounts.AccountRepository
import tech.musxi.accounts.KugouChannel
import tech.musxi.core.account.*
import tech.musxi.player.ui.components.MusxiConfirmDialog
import tech.musxi.player.ui.components.MusxiSheet
import tech.musxi.player.ui.components.SheetDetent
import java.time.Instant
import java.time.ZoneId

internal class KugouLoginUi(
    private val accounts: AccountRepository,
    private val context: Context,
    private val notify: (String) -> Unit,
) {
    private val login = accounts.kugouLogin
    private var choosing by mutableStateOf(false)
    private var settings by mutableStateOf(false)
    private var preferred by mutableStateOf<KugouChannel?>(null)
    @Composable
    fun isShowing(): Boolean {
        val prompt by login.prompt.collectAsStateWithLifecycle()
        return choosing || settings || prompt != null
    }

    private val state get() = accounts.states.value.getValue(Platform.KUGOU)

    fun open() {
        val clients = login.clients()
        val target = clients.automatic
        if (target == null) choosing = true else start(target)
    }

    private fun start(channel: KugouChannel) {
        choosing = false
        if (!accounts.connectKugou(channel, state.profile != null) { context.startActivity(it) })
            notify("酷狗登录正在进行，请先完成或取消")
    }

    @Composable
    fun Details() {
        val states by accounts.states.collectAsStateWithLifecycle()
        val account = states.getValue(Platform.KUGOU)
        LaunchedEffect(account.generation) { preferred = login.clients().preferred }
        if (account.phase == AccountPhase.CONNECTED) {
            val membership = account.membership
            val status = when (membership.level) {
                MembershipLevel.YES -> membership.name ?: "酷狗会员"
                MembershipLevel.NO -> "非会员"
                MembershipLevel.UNKNOWN -> "会员状态暂不可用"
            }
            val expiry = membership.expiresAtEpochMs?.takeIf { membership.level == MembershipLevel.YES }
                ?.let { Instant.ofEpochMilli(it).atZone(ZoneId.of("Asia/Shanghai")).toLocalDate() }
            val source = login.lastChannel?.let { "${it.title}授权 · " }.orEmpty()
            Text(source + status + (expiry?.let { " · 有效期至 $it" } ?: ""),
                modifier = Modifier.padding(8.dp), style = MaterialTheme.typography.bodyMedium)
        }
        TextButton(onClick = { settings = true }) {
            Text("授权客户端 · " + (preferred?.title ?: "自动选择"))
        }
    }

    @Composable
    fun Host() {
        val prompt by login.prompt.collectAsStateWithLifecycle()
        val item = prompt
        if (!choosing && !settings && item == null) return
        val clients = remember(item, choosing, settings) { login.clients() }
        var keep by remember { mutableStateOf(false) }
        fun close() {
            choosing = false
            settings = false
            if (item != null) {
                if (item.ended) login.dismissError(item.token) else accounts.cancelKugou(item.token)
            }
        }
        val candidate = item?.switchTo
        if (candidate != null) {
            MusxiConfirmDialog(visible = true, title = "切换酷狗账号？",
                body = "本次授权的「$candidate」与当前账号不同。切换后将使用新账号的歌单和收藏，取消可保留原账号。",
                confirmLabel = "切换账号", onDismiss = ::close,
                onConfirm = { accounts.confirmKugouSwitch(item.token) })
            return
        }
        val qr = item?.qr
        val title = when {
            settings -> "授权客户端"
            item == null -> "选择酷狗授权方式"
            item.ended -> "酷狗授权未完成"
            item.channel == KugouChannel.QR -> "扫码登录酷狗"
            else -> "等待${item.channel.title}授权"
        }
        fun select(channel: KugouChannel) {
            when {
                settings -> {
                    preferred = channel
                    login.prefer(channel)
                    settings = false
                }
                item == null -> {
                    if (keep && channel != KugouChannel.QR) {
                        preferred = channel
                        login.prefer(channel)
                    }
                    start(channel)
                }
                item.ended -> {
                    login.dismissError(item.token)
                    start(channel)
                }
                else -> accounts.retryKugou(item.token, channel) { context.startActivity(it) }
            }
        }
        key(qr != null) {
            MusxiSheet(visible = true, onDismiss = ::close,
                initialDetent = if (qr != null) SheetDetent.FULL else SheetDetent.MEDIUM) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .navigationBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(12.dp))
                    if (qr != null) {
                        Image(qr.asImageBitmap(), "酷狗登录二维码",
                            modifier = Modifier.sizeIn(maxWidth = 240.dp, maxHeight = 240.dp).aspectRatio(1f),
                            filterQuality = FilterQuality.None)
                        Text("请使用酷狗扫一扫，确认后返回 Musxi。二维码仅供本人使用，请勿转发。",
                            style = MaterialTheme.typography.bodyMedium)
                        if (Build.VERSION.SDK_INT >= 29) {
                            FilledTonalButton(onClick = { accounts.saveKugouQr(item.token) }) {
                                Text("临时保存到相册")
                            }
                        }
                    }
                    val hint = item?.message ?: when {
                        settings && clients.installed.isEmpty() -> "未检测到可用的酷狗客户端，连接时将显示二维码。"
                        settings -> "自动选择会在两个客户端均已安装时询问你。"
                        item == null || qr != null -> null
                        item.channel == KugouChannel.QR -> "正在生成二维码…"
                        else -> "请在酷狗确认后返回 Musxi。未进入授权页时，可重试或改用扫码。"
                    }
                    if (hint != null) Text(hint, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (settings) {
                        TextButton(onClick = { login.prefer(null); preferred = null; settings = false }) {
                            Text("自动选择")
                        }
                    }
                    val ready = item == null || item.ended || item.message != null || qr != null ||
                        item.channel != KugouChannel.QR
                    if (ready) clients.installed.forEach { client ->
                        val retry = item?.channel == client
                        OutlinedButton(onClick = { select(client) }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (retry) "重新唤起${client.title}" else client.title)
                        }
                    }
                    if (!settings && qr == null && (item?.channel != KugouChannel.QR || item.ended)) {
                        TextButton(onClick = { select(KugouChannel.QR) }) {
                            Text(if (item?.ended == true) "刷新二维码" else "二维码登录")
                        }
                    }
                    if (choosing) {
                        Row(Modifier.fillMaxWidth().toggleable(keep, role = Role.Checkbox) { keep = it }
                            .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = keep, onCheckedChange = null)
                            Text("记住我的客户端选择", Modifier.padding(start = 8.dp))
                        }
                    }
                    TextButton(onClick = ::close) { Text("取消") }
                }
            }
        }
    }
}
