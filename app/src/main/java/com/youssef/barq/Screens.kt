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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The middle of a long link, with both ends kept.
 *
 * A URL clipped at the end hides the reel's own id, which is the part he checks. This keeps the
 * host at the start and the tail of the id at the end, with one ellipsis between them.
 */
fun middleEllipsis(text: String, head: Int, tail: Int): String {
    val bare = text.removePrefix("https://").removePrefix("http://").removePrefix("www.")
    if (bare.length <= head + tail + 1) return bare
    return bare.take(head) + "…" + bare.takeLast(tail)
}

/** What the field is doing, in one value. */
enum class Phase { IDLE, RESOLVING, READY, FAILED }

data class HomeState(
    val link: String = "",
    val phase: Phase = Phase.IDLE,
    val quality: String = "",
    val reason: String = ""
)

/**
 * The home screen, in the spec's language: a dark ground, a panel a shade above it, the field,
 * the status line, the primary action, and the floating icon's own row with its state.
 *
 * Nothing here waits on the network: a link plays on its own once it is stable, and the button is
 * for a replay or a retry.
 */
@Composable
fun HomeScreen(
    state: HomeState,
    onLink: (String) -> Unit,
    onPlay: () -> Unit,
    bubbleOn: Boolean = false,
    a11yOn: Boolean = false,
    onA11y: () -> Unit = {},
    bubbleNote: String = "",
    onBubble: () -> Unit = {}
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF101830), Tokens.Ground, Color(0xFF080C17))
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            Spacer(Modifier.height(18.dp))

            // ---- header: the mark, the name, the build
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Tokens.Accent),
                    contentAlignment = Alignment.Center
                ) {
                    Text("⚡", fontSize = 14.sp, color = Tokens.OnAccent)
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    "برق",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = PlexArabic,
                    color = Tokens.Text
                )
                Spacer(Modifier.weight(1f))
                Text(
                    BuildConfig.VERSION_NAME,
                    fontSize = 11.sp,
                    fontFamily = PlexArabic,
                    color = Tokens.Text3
                )
            }

            Spacer(Modifier.height(26.dp))

            // ---- the panel
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Tokens.Surface)
                    .border(1.dp, Tokens.Stroke, RoundedCornerShape(22.dp))
                    .padding(18.dp)
            ) {
                Text(
                    "مشاهدة فيديو",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = PlexArabic,
                    color = Tokens.Text
                )
                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Tokens.Surface2)
                        .border(1.dp, Tokens.Stroke, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.weight(1f)) {
                        var editing by remember { mutableStateOf(false) }
                        val focus = remember { FocusRequester() }
                        if (state.link.isEmpty()) {
                            Text(
                                "رابط فيديو فيسبوك",
                                fontSize = 13.sp,
                                fontFamily = PlexArabic,
                                color = Tokens.Text3
                            )
                        }
                        if (state.link.isNotEmpty() && !editing) {
                            // Both ends stay readable: the host and the tail of the id.
                            Text(
                                text = middleEllipsis(state.link, 14, 11),
                                style = androidx.compose.ui.text.TextStyle(
                                    fontSize = 13.sp,
                                    fontFamily = PlexArabic,
                                    // A link is left-to-right even in an Arabic layout: without
                                    // this the trailing slash jumps to the front of the line.
                                    textDirection = TextDirection.Ltr
                                ),
                                color = Tokens.Text,
                                maxLines = 1,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                                overflow = TextOverflow.Clip,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { editing = true }
                            )
                        } else {
                            BasicTextField(
                                value = state.link,
                                onValueChange = onLink,
                                singleLine = true,
                                textStyle = androidx.compose.ui.text.TextStyle(
                                    color = Tokens.Text,
                                    fontSize = 13.sp,
                                    fontFamily = PlexArabic,
                                    textDirection = TextDirection.Ltr
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focus)
                                    .onFocusChanged { if (!it.isFocused && state.link.isNotEmpty()) editing = false }
                            )
                            LaunchedEffect(editing) { if (editing) runCatching { focus.requestFocus() } }
                        }
                    }
                    if (state.link.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Tokens.Stroke)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { onLink("") },
                            contentAlignment = Alignment.Center
                        ) { Text("×", color = Tokens.Text2, fontSize = 13.sp) }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    text = when (state.phase) {
                        Phase.IDLE -> "الصق رابطًا وسيشتغل وحده"
                        Phase.RESOLVING -> "جاري التجهيز…"
                        Phase.READY -> "جاهز · " + state.quality
                        Phase.FAILED -> state.reason.ifBlank { "تعذّر تشغيل هذا الرابط" }
                    },
                    fontSize = 12.sp,
                    fontFamily = PlexArabic,
                    color = if (state.phase == Phase.FAILED) Tokens.Error else Tokens.Text2
                )

                Spacer(Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (state.link.isBlank()) Tokens.Surface2 else Tokens.AccentFill)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            enabled = state.link.isNotBlank()
                        ) { onPlay() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "مشاهدة",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PlexArabic,
                        color = if (state.link.isBlank()) Tokens.Text3 else Tokens.OnAccent
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // ---- the floating icon: its own row, its state, and the note when it is refused
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Tokens.Surface)
                    .border(
                        1.dp,
                        if (bubbleNote.isNotBlank()) Tokens.Accent else Tokens.Stroke,
                        RoundedCornerShape(18.dp)
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onBubble() }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (bubbleOn) Tokens.Accent else Tokens.Surface2)
                        .border(2.dp, Color(0x66FFFFFF), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text("▶", fontSize = 12.sp, color = if (bubbleOn) Tokens.OnAccent else Tokens.Text2)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (bubbleOn) "إيقاف الأيقونة العائمة" else "تفعيل الأيقونة العائمة",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PlexArabic,
                        color = Tokens.Text
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = when {
                            bubbleNote.isNotBlank() -> bubbleNote
                            bubbleOn -> "الأيقونة ظاهرة فوق التطبيقات"
                            else -> "تظهر الأيقونة فوق أي تطبيق"
                        },
                        fontSize = 11.5.sp,
                        fontFamily = PlexArabic,
                        color = if (bubbleNote.isNotBlank()) Tokens.Error else Tokens.Text2
                    )
                }
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(26.dp)
                        .clip(CircleShape)
                        .background(if (bubbleOn) Tokens.Accent else Tokens.Stroke)
                ) {
                    Box(
                        modifier = Modifier
                            .align(if (bubbleOn) Alignment.CenterEnd else Alignment.CenterStart)
                            .padding(horizontal = 3.dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFFFFFF))
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // ---- accessibility: the one permission that makes the reel's own copy item a
            // trigger, and the first scroll close the player. Its state is shown, not implied.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Tokens.Surface)
                    .border(1.dp, Tokens.Stroke, RoundedCornerShape(18.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onA11y() }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (a11yOn) Tokens.Accent else Tokens.Surface2),
                    contentAlignment = Alignment.Center
                ) {
                    Text("↕", fontSize = 15.sp, color = if (a11yOn) Tokens.OnAccent else Tokens.Text2)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "إمكانية الوصول",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PlexArabic,
                        color = Tokens.Text
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = if (a11yOn) "مفعّلة · النسخ والسكرول كيتعرفو عليهم" else "غير مفعّلة · بلاها النسخ التلقائي ما كيخدمش",
                        fontSize = 11.5.sp,
                        fontFamily = PlexArabic,
                        color = Tokens.Text2
                    )
                }
                Text(
                    text = if (a11yOn) "مفعّلة" else "فعّل",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = PlexArabic,
                    color = if (a11yOn) Tokens.AccentText else Tokens.Text,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Tokens.Surface2)
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }

            Spacer(Modifier.height(18.dp))
            Text(
                "بلا حساب · بلا متابعة · التشغيل من الشبكة الصفرية أولًا",
                fontSize = 11.sp,
                fontFamily = PlexArabic,
                color = Tokens.Text3,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.navigationBarsPadding())
            Spacer(Modifier.height(24.dp))
        }
    }
}
