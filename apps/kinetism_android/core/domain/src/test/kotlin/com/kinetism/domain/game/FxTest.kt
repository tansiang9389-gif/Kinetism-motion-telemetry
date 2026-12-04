package com.kinetism.domain.game

import com.kinetism.domain.math.Pt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FxTest {
    @Test
    fun effectsExpire() {
        val fx = Fx()
        fx.addTrail(Pt(0.0, 0.0))
        fx.slice(Pt(0.1, 0.2), FruitKind.WATERMELON, 0.08, 0.5)
        fx.bomb(Pt(0.0, 0.0))
        fx.popup(Pt(0.0, 0.0), "+15", Rgb(255, 255, 255), false)
        assertEquals(2, fx.halves.size)
        repeat(400) { fx.update(0.016) }
        assertTrue(fx.trail.isEmpty() && fx.particles.isEmpty() && fx.halves.isEmpty())
        assertTrue(fx.splats.isEmpty() && fx.popups.isEmpty() && fx.blasts.isEmpty())
        assertEquals(0.0, fx.shake)
    }
}
