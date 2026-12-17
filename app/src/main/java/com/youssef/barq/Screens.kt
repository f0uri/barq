package com.youssef.barq

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicTextField

/** What the field is doing, in one value. */
enum class Phase { IDLE, RESOLVING, READY, FAILED }

data class HomeState(
    val link: String = "",
    val phase: Phase = Phase.IDLE,
    val quality: String = "",
    val reason: String = "",
    val recent: List<RecentItem> = emptyList()
)

/**
 * The placeholder screen.
 *
 * Deliberately plain: this is the engine's control panel, not a design. It exists so the
 * resolution, the prefetch, the cache and the player can be exercised on a phone today, and it
 * is thrown away the moment his reference arrives.
 */
@Composable
fun HomeScreen(
    state: HomeState,
    onLink: (String) -> Unit,
    onPlay: () -> Unit,
    onRecent: (RecentItem) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Tokens.Ground)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(24.dp))
        Text("برق", fontSize = 24.sp, fontFamily = PlexArabic, color = Tokens.Ink)
        Spacer(Modifier.height(6.dp))
        Text(
            "الصق رابط ريل من فيسبوك أو إنستغرام.",
            fontSize = 13.sp,
            fontFamily = PlexArabic,
            color = Tokens.Muted
        )
        Spacer(Modifier.height(20.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Tokens.Panel)
                .border(1.dp, Tokens.Line, RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 14.dp)
        ) {
            if (state.link.isEmpty()) {
                Text("الصق الرابط هنا", fontSize = 14.sp, fontFamily = PlexArabic, color = Tokens.Muted)
            }
            BasicTextField(
                value = state.link,
                onValueChange = onLink,
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(
                    color = Tokens.Ink,
                    fontSize = 14.sp,
                    fontFamily = PlexArabic,
                    // A URL is left-to-right even inside an Arabic layout: without this the
                    // trailing slash is drawn on the wrong end and the link looks corrupted.
                    textDirection = androidx.compose.ui.text.style.TextDirection.Ltr
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = when (state.phase) {
                Phase.IDLE -> "جاهز عندما تلصق رابطًا"
                Phase.RESOLVING -> "جارٍ التحضير…"
                Phase.READY -> "جاهز للتشغيل · " + state.quality
                Phase.FAILED -> state.reason.ifBlank { "تعذّر تشغيل هذا الرابط" }
            },
            fontSize = 12.sp,
            fontFamily = PlexArabic,
            color = if (state.phase == Phase.FAILED) Tokens.Accent else Tokens.Muted
        )

        Spacer(Modifier.height(14.dp))
        Button(
            onClick = onPlay,
            // The button never waits for the network: the player opens and resolves inside it.
            enabled = state.link.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(25.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Tokens.Accent, contentColor = Color.White)
        ) {
            Text("شغّل", fontSize = 15.sp, fontFamily = PlexArabic)
        }

        if (state.recent.isNotEmpty()) {
            Spacer(Modifier.height(28.dp))
            Text("آخر ما شغّلت", fontSize = 12.sp, fontFamily = PlexArabic, color = Tokens.Muted)
            Spacer(Modifier.height(8.dp))
            state.recent.forEach { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = androidx.compose.runtime.remember {
                                MutableInteractionSource()
                            },
                            indication = null
                        ) { onRecent(item) }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(item.title, fontSize = 14.sp, fontFamily = PlexArabic, color = Tokens.Ink)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            item.link,
                            style = androidx.compose.ui.text.TextStyle(
                                fontSize = 11.sp,
                                fontFamily = PlexArabic,
                                textDirection = androidx.compose.ui.text.style.TextDirection.Ltr
                            ),
                            color = Tokens.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("تشغيل", fontSize = 12.sp, fontFamily = PlexArabic, color = Tokens.Accent)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Tokens.Line))
            }
        }
        Spacer(Modifier.height(40.dp))
    }
}

/** What the player is showing, for the overlay and for a render. */
data class PlayerState(
    val title: String = "ريل",
    val quality: String = "",
    val zeroRated: Boolean = false,
    val failure: String = "",
    val loading: Boolean = false
)

/** The player: the reel full screen, the system's own controls over it. */
@Composable
fun PlayerScreen(state: PlayerState, onBack: () -> Unit, video: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        video()
        Row(
            modifier = Modifier
                .statusBarsPadding()
                .padding(14.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0x66000000))
                .clickable(
                    interactionSource = androidx.compose.runtime.remember { MutableInteractionSource() },
                    indication = null
                ) { onBack() }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text("رجوع", color = Color.White, fontSize = 13.sp, fontFamily = PlexArabic)
        }
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(14.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0x66000000))
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (state.zeroRated) state.quality + " · بلا بيانات" else state.quality,
                color = Color.White,
                fontSize = 11.sp,
                fontFamily = PlexArabic
            )
        }
        if (state.loading) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x99000000))
                    .padding(horizontal = 18.dp, vertical = 14.dp)
            ) {
                Text("جارٍ التحضير…", color = Color.White, fontSize = 13.sp, fontFamily = PlexArabic)
            }
        }
        if (state.failure.isNotBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x99000000))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(state.failure, color = Color.White, fontSize = 13.sp, fontFamily = PlexArabic)
            }
        }
    }
}
