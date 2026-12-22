package com.youssef.barq

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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

    // Keyed on the incoming link: a second share re-opens the app with a new one, and the field
    // must show that reel, not the one that was there before.
    var link by remember(initial) { mutableStateOf(initial.trim()) }
    var phase by remember { mutableStateOf(Phase.IDLE) }
    var quality by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var ready by remember { mutableStateOf<Resolver.Ready?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var bubbleOn by remember { mutableStateOf(FloatService.isRunning) }
    var overlayGranted by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var bubbleNote by remember { mutableStateOf("") }
    var a11yOn by remember { mutableStateOf(ReelA11yService.isEnabled(context)) }
    // The link that already opened itself, so a paste opens once and not again on the way back.
    var autoOpened by remember { mutableStateOf("") }
    var update by remember { mutableStateOf<Update.Info?>(null) }
    var updateProgress by remember { mutableStateOf(-1) }
    var updateHint by remember { mutableStateOf<String?>(null) }

    val notifications = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    val overlayLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        overlayGranted = Settings.canDrawOverlays(context)
        if (overlayGranted) {
            bubbleNote = ""
            FloatService.start(context)
            bubbleOn = true
        } else {
            // Refused: say so, in the app's own words, instead of doing nothing.
            bubbleNote = "لم يُمنح الإذن، والأيقونة لن تظهر. يمكنك منحه من إعدادات التطبيق."
        }
    }

    // The accessibility service lives in the system settings: the row opens them and the state
    // is read back when the app returns, so the row never claims something it did not check.
    val a11yLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        a11yOn = ReelA11yService.isEnabled(context)
    }

    fun toggleBubble() {
        if (FloatService.isRunning) {
            FloatService.stop(context)
            bubbleOn = false
            return
        }
        if (!Settings.canDrawOverlays(context)) {
            // The permission lives in the system settings, not in a dialog: the gate is the
            // intent, and the toggle is applied when it comes back granted.
            overlayGranted = false
            bubbleNote = "الأيقونة العائمة تحتاج إذن الظهور فوق التطبيقات."
            overlayLauncher.launch(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + context.packageName)
                )
            )
            return
        }
        FloatService.start(context)
        bubbleOn = true
    }

    fun openPlayer(address: String) {
        val id = Links.id(address) ?: address
        val resolved = ready?.takeIf { it.id == id } ?: Resolver.cached(id)
        // One player at a time. The overlay runs its own engine in its own window, above this
        // screen, so without this the full player started underneath it and two reels played at
        // once - two audio tracks, two decoders. ACTION_STOP closes the layer and the window,
        // releases that engine and puts the icon back, so the icon stays and only the playing
        // window goes. The guard is the point: sending it unconditionally would start the service,
        // and its onCreate shows the icon as a side effect of tapping watch.
        if (FloatService.isRunning) {
            runCatching {
                context.startService(
                    Intent(context, FloatService::class.java).setAction(FloatService.ACTION_STOP)
                )
            }
        }
        context.startActivity(
            Intent(context, PlayerActivity::class.java)
                .putExtra(PlayerActivity.EXTRA_LINK, address)
                .putExtra(PlayerActivity.EXTRA_ID, id)
                .putExtra(PlayerActivity.EXTRA_TITLE, Recent.title(address))
                .putExtra(PlayerActivity.EXTRA_SD, resolved?.sd.orEmpty())
                .putExtra(PlayerActivity.EXTRA_HD, resolved?.hd.orEmpty())
                .putExtra(PlayerActivity.EXTRA_HLS, resolved?.hls.orEmpty())
                .putExtra(PlayerActivity.EXTRA_DASH, resolved?.dash.orEmpty())
                .putExtra(PlayerActivity.EXTRA_ZERO, resolved?.zeroRated ?: false)
        )
    }

    /**
     * Paste and it plays: a valid reel link resolves on its own and the player opens the moment
     * there is an address. It fires once per link, and never again while that link is the one the
     * player was opened for; the play button stays for a replay or a retry.
     */
    fun autoPlay(address: String) {
        if (address.isBlank()) return
        if (address == autoOpened) return
        autoOpened = address
        Feedback.soft(context)
        openPlayer(address)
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
            autoPlay(address)
            return
        }
        phase = Phase.RESOLVING
        job = scope.launch {
            // Long enough that typing a link does not fire once per character, and long enough
            // that a paste is complete before anything happens.
            delay(600)
            when (val result = withContext(Dispatchers.IO) { Resolver.resolve(address) }) {
                is Resolver.Result.Ok -> {
                    ready = result.ready
                    quality = if (result.ready.zeroRated) "بلا بيانات" else "شبكة عادية"
                    phase = Phase.READY
                    autoPlay(address)
                }
                is Resolver.Result.Fail -> {
                    reason = Resolver.line(result.reason)
                    phase = Phase.FAILED
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        overlayGranted = Settings.canDrawOverlays(context)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            // Without this the floating icon's notification is invisible, which is the other
            // silent failure: the service would run and he would see nothing.
            notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
        if (initial.isNotBlank()) resolveNow(initial)
        update = withContext(Dispatchers.IO) { Update.latest() }
            ?.takeIf { Update.isNewer(it.version, BuildConfig.VERSION_NAME) }
    }

    val state = HomeState(link = link, phase = phase, quality = quality, reason = reason)

    Box(modifier = Modifier.fillMaxSize()) {
        HomeScreen(
            state = state,
            onLink = { text ->
                link = text
                if (text.isBlank()) autoOpened = ""
                resolveNow(text)
            },
            bubbleOn = bubbleOn,
            bubbleNote = if (!overlayGranted) "الأيقونة العائمة تحتاج إذن الظهور فوق التطبيقات." else bubbleNote,
            onBubble = { toggleBubble() },
            a11yOn = a11yOn,
            onA11y = { a11yLauncher.launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
            onPlay = {
                val address = Links.extract(link).orEmpty()
                if (address.isBlank() || Links.kind(address) == LinkKind.UNKNOWN) {
                    phase = Phase.FAILED
                    reason = "هذا ليس رابط ريل"
                    return@HomeScreen
                }
                Feedback.tap(context)
                openPlayer(address)
            }
        )

        update?.let { info ->
            UpdateBanner(
                version = info.version,
                progress = updateProgress,
                hint = updateHint,
                onInstall = {
                    if (updateProgress >= 0) return@UpdateBanner
                    // Nothing is downloaded before the phone says this app may install an APK:
                    // otherwise the first tap ends on the blocked screen.
                    if (!Update.canInstall(context)) {
                        updateHint = "اسمح لبرق بتثبيت التطبيقات، ثم ارجع واضغط هنا"
                        Update.openInstallPermission(context)
                        return@UpdateBanner
                    }
                    updateHint = null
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
private fun UpdateBanner(version: String, progress: Int, hint: String?, onInstall: () -> Unit) {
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
                text = when {
                    progress in 0..99 -> "جارٍ التنزيل " + progress + "%"
                    hint != null -> hint
                    else -> "تحديث " + version + " متاح"
                },
                color = Color.White,
                fontSize = 12.5.sp,
                fontFamily = PlexArabic,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
