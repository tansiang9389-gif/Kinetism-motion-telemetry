package com.kinetism.domain.sensor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Port of the `sensor/udp.rs` unit tests for the pure rules.
 * `the_local_address_is_looked_up_at_most_every_ten_seconds` is not ported: `LocalIpCache`
 * opens desktop sockets and belongs to the platform layer.
 */
class WifiFollowTest {
    private val start = 5_000_000_000L

    private fun at(ms: Long): Long = start + ms * 1_000_000L

    @Test
    fun forwardsAbout25FramesPerSecondFrom100Hz() {
        var last: Long? = null
        var forwarded = 0
        for (i in 0L until 100L) {
            val now = at(10 * i)
            if (Udp.due(last, now)) {
                last = now
                forwarded += 1
            }
        }
        assertEquals(25, forwarded)
    }

    @Test
    fun followsOneBoardUntilItFallsSilentEvenWhileAnotherKeepsSending() {
        val first = "192.168.1.20"
        val second = "192.168.1.21"
        val follow = Follow()
        assertFalse(follow.ignores(first), "the first board to send is followed")
        follow.heard(first, at(0))
        follow.heard(first, at(500))
        for (ms in 600L until 2500L step 10L) {
            assertFalse(follow.expire(at(ms)), "$ms ms: within 2 s of its last packet")
            assertTrue(follow.ignores(second), "$ms ms: the second board is ignored")
        }
        assertTrue(
            follow.expire(at(2500)),
            "2 s without its own packets frees it, although the second board kept sending",
        )
        assertFalse(follow.expire(at(2510)), "released once")
        assertFalse(follow.ignores(second))
        follow.heard(second, at(2510))
        assertTrue(follow.ignores(first), "the second board took over")
    }
}
