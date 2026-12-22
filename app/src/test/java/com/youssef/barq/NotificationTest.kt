package com.youssef.barq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * One notification, so its buttons and its tap cannot disappear.
 *
 * There were two builders for the same id 4107: one with the content intent and both actions, used
 * once from onCreate, and a second one inside notifyText without either. The first playback tick
 * rewrote the notification with the second, so the buttons went away as soon as a reel started.
 */
class NotificationTest {

    private val raw = File("src/main/java/com/youssef/barq/FloatService.kt").readText()

    private fun notifyTextBody(): String =
        raw.substringAfter("private fun notifyText(").substringBefore("// ----")

    private fun buildNotificationBody(): String =
        raw.substringAfter("private fun buildNotification(").substringBefore("private var lastNotice")

    @Test
    fun thereIsOnlyOneBuilder() {
        val count = Regex("NotificationCompat\\.Builder\\(").findAll(raw).count()
        assertEquals("one notification builder in the service", 1, count)
    }

    @Test
    fun theBuilderCarriesTheButtonsAndTheTap() {
        val body = buildNotificationBody()
        assertTrue("the tap", body.contains("setContentIntent(open)"))
        assertTrue("the play/pause button", body.contains("addAction(0, \"تشغيل/إيقاف\", toggle)"))
        assertTrue("the close button", body.contains("addAction(0, \"إغلاق\", stop)"))
    }

    @Test
    fun theTextIsAparameterNotASecondNotification() {
        assertTrue(
            "the builder takes the text",
            raw.contains("private fun buildNotification(text: String = \"الأيقونة العائمة\")")
        )
        assertTrue("and uses it", buildNotificationBody().contains(".setContentText(text)"))
    }

    @Test
    fun aTextUpdateReusesTheSameBuilder() {
        val body = notifyTextBody()
        assertTrue("the update goes through the builder", body.contains("buildNotification(text)"))
        assertTrue("and does not build its own", !body.contains("NotificationCompat.Builder"))
        assertTrue("the 500 ms rewrite is still suppressed", body.contains("if (text == lastNotice) return"))
        assertTrue("and the permission is still checked", body.contains("if (!canNotify()) return"))
    }
}
