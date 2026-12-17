package com.youssef.barq

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The app's state, and the two rules that make it feel immediate.
 *
 * Resolving starts the moment a reel link is recognised in the field, not when the button is
 * tapped, and it is cancelled the moment the link changes: the work he would have waited for has
 * already started by the time he decides. A resolved address is reused for five minutes, and the
 * player asks for a fresh one when an old address is refused.
 */
@Composable
fun BarqApp(initial: String = "") {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var link by remember { mutableStateOf(initial.trim()) }
    var phase by remember { mutableStateOf(Phase.IDLE) }
    var quality by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var recent by remember { mutableStateOf(Recent.list(context)) }
    var ready by remember { mutableStateOf<Resolver.Ready?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var update by remember { mutableStateOf<Update.Info?>(null) }
    var updateProgress by remember { mutableStateOf(-1) }

    fun openPlayer(item: RecentItem) {
        val resolved = ready?.takeIf { it.id == item.id } ?: Resolver.cached(item.id)
        context.startActivity(
            Intent(context, PlayerActivity::class.java)
                .putExtra(PlayerActivity.EXTRA_LINK, item.link)
                .putExtra(PlayerActivity.EXTRA_ID, item.id)
                .putExtra(PlayerActivity.EXTRA_TITLE, item.title)
                .putExtra(PlayerActivity.EXTRA_SD, resolved?.sd.orEmpty())
                .putExtra(PlayerActivity.EXTRA_HD, resolved?.hd.orEmpty())
                .putExtra(PlayerActivity.EXTRA_HLS, resolved?.hls.orEmpty())
                .putExtra(PlayerActivity.EXTRA_ZERO, resolved?.zeroRated ?: false)
        )
    }

    fun resolveNow(text: String) {
        job?.cancel()
        ready = null
        if (text.isBlank()) {
            phase = Phase.IDLE
            quality = ""
            reason = ""
            return
        }
        val address = Links.extract(text)
        if (address == null || Links.kind(address) == LinkKind.UNKNOWN) {
            phase = Phase.FAILED
            reason = "هذا ليس رابط ريل"
            return
        }
        val id = Links.id(address) ?: address
        val hit = Resolver.cached(id)
        if (hit != null) {
            ready = hit
            quality = if (hit.zeroRated) "بلا بيانات" else "شبكة عادية"
            phase = Phase.READY
            return
        }
        phase = Phase.RESOLVING
        job = scope.launch {
            // Long enough that typing or pasting a link does not start three resolves.
            delay(320)
            when (val result = withContext(Dispatchers.IO) { Resolver.resolve(address) }) {
                is Resolver.Result.Ok -> {
                    ready = result.ready
                    quality = if (result.ready.zeroRated) "بلا بيانات" else "شبكة عادية"
                    phase = Phase.READY
                }
                is Resolver.Result.Fail -> {
                    reason = Resolver.line(result.reason)
                    phase = Phase.FAILED
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        recent = Recent.list(context)
        if (initial.isNotBlank()) resolveNow(initial)
        update = withContext(Dispatchers.IO) { Update.latest() }
            ?.takeIf { Update.isNewer(it.version, BuildConfig.VERSION_NAME) }
    }

    val state = HomeState(link = link, phase = phase, quality = quality, reason = reason, recent = recent)

    Box(modifier = Modifier.fillMaxSize()) {
        HomeScreen(
            state = state,
            onLink = { text ->
                link = text
                resolveNow(text)
            },
            onPlay = {
                val address = Links.extract(link).orEmpty()
                if (address.isBlank() || Links.kind(address) == LinkKind.UNKNOWN) {
                    phase = Phase.FAILED
                    reason = "هذا ليس رابط ريل"
                    return@HomeScreen
                }
                Feedback.tap(context)
                val item = RecentItem(
                    id = Links.id(address) ?: address,
                    link = address,
                    title = Recent.title(address),
                    at = System.currentTimeMillis()
                )
                Recent.add(context, item)
                recent = Recent.list(context)
                openPlayer(item)
            },
            onRecent = { item ->
                Feedback.soft(context)
                openPlayer(item)
            }
        )

        update?.let { info ->
            UpdateBanner(
                version = info.version,
                progress = updateProgress,
                onInstall = {
                    if (updateProgress >= 0) return@UpdateBanner
                    updateProgress = 0
                    scope.launch {
                        val file = withContext(Dispatchers.IO) {
                            Update.download(context, info.apkUrl) { percent -> updateProgress = percent }
                        }
                        if (file != null) {
                            updateProgress = 100
                            Update.install(context, file)
                        } else {
                            updateProgress = -1
                        }
                    }
                }
            )
        }
    }
}

/** The update row: green when there is a new build, with the download's own progress on it. */
@Composable
private fun UpdateBanner(version: String, progress: Int, onInstall: () -> Unit) {
    val green = Color(0xFF34C759)
    Box(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 8.dp, start = 18.dp, end = 18.dp)
                .clip(CircleShape)
                .background(green)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onInstall() }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = if (progress in 0..99) "جارٍ التنزيل " + progress + "%" else "تحديث " + version + " متاح",
                color = Color.White,
                fontSize = 12.5.sp,
                fontFamily = PlexArabic,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
