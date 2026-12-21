package com.youssef.barq

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The update path's two decisions that can be settled without a phone: whether the file on disk is
 * the whole one the server announced, and whether a tag is newer than the build in his hand.
 */
class UpdateTest {

    @Test
    fun aShortReadIsNotAnApk() {
        assertFalse(Update.complete(10_485_759, 10_485_760))
        assertFalse(Update.complete(0, 10_485_760))
        assertTrue(Update.complete(10_485_760, 10_485_760))
    }

    @Test
    fun aServerThatSendsNoLengthIsTakenAtItsWord() {
        assertTrue(Update.complete(1234, -1))
        assertTrue(Update.complete(0, 0))
    }

    @Test
    fun versionsCompareNumberByNumber() {
        assertTrue(Update.isNewer("1.0.10", "1.0.9"))
        assertTrue(Update.isNewer("1.2", "1.1.7"))
        assertTrue(Update.isNewer("1.1.8", "1.1.7"))
        assertFalse(Update.isNewer("1.1.7", "1.1.7"))
        assertFalse(Update.isNewer("1.0.9", "1.0.10"))
    }
}
