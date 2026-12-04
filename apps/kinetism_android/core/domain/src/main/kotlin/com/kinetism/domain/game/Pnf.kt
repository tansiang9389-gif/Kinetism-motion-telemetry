package com.kinetism.domain.game

import com.kinetism.domain.clinical.Side
import com.kinetism.domain.math.FastRand
import com.kinetism.domain.math.Pt
import com.kinetism.domain.math.add
import com.kinetism.domain.math.dist
import com.kinetism.domain.math.fmax
import com.kinetism.domain.math.fmin
import com.kinetism.domain.math.lerp
import com.kinetism.domain.math.rustSum
import com.kinetism.domain.math.scale
import com.kinetism.domain.math.segPointDistance
import com.kinetism.domain.math.sub
import com.kinetism.domain.model.GameLevel
import kotlin.math.PI
import kotlin.math.sqrt

/*
 * Levels 1-2 in 2D: slice fruit along a PNF diagonal (D1 or D2), then return to the basket
 * (desktop `game/pnf.rs`). Bombs sit off the diagonal to discourage compensation.
 */

data class Fruit(
    val kind: FruitKind,
    val pos: Pt,
    val radius: Double,
    val sliced: Boolean,
    val spin: Double,
)

data class Bomb(
    val pos: Pt,
    val radius: Double,
    val hit: Boolean,
)

enum class Phase {
    GO_TO_START,
    SWIPE,
    RETURN,
    DONE,
}

sealed class PnfEvent {
    data class RepStarted(
        val rep: Int,
    ) : PnfEvent()

    data class Sliced(
        val pos: Pt,
        val kind: FruitKind,
        val clean: Boolean,
    ) : PnfEvent()

    data class Bomb(
        val pos: Pt,
    ) : PnfEvent()

    data object ReachedTop : PnfEvent()

    data class RepDone(
        val clean: Boolean,
        val combo: Int,
    ) : PnfEvent()

    data object Finished : PnfEvent()
}

/** Quadratic Bezier from the start (hip) zone to the end target. */
data class Diagonal(
    val start: Pt,
    val control: Pt,
    val end: Pt,
) {
    fun point(t: Double): Pt {
        val a = lerp(start, control, t)
        val b = lerp(control, end, t)
        return lerp(a, b, t)
    }

    fun tangent(t: Double): Pt {
        val d = add(scale(sub(control, start), 2.0 * (1.0 - t)), scale(sub(end, control), 2.0 * t))
        val len = fmax(sqrt(d.x * d.x + d.y * d.y), 1e-9)
        return scale(d, 1.0 / len)
    }

    fun distance(p: Pt): Double = (0 until DISTANCE_SEGMENTS).fold(Double.POSITIVE_INFINITY) { m, i ->
        fmin(
            m,
            segPointDistance(
                point(i.toDouble() / DISTANCE_SEGMENTS.toDouble()),
                point((i + 1).toDouble() / DISTANCE_SEGMENTS.toDouble()),
                p,
            ),
        )
    }

    private companion object {
        const val DISTANCE_SEGMENTS = 32
    }
}

/**
 * D1/D2 flexion paths for the given arm, in arm lengths with the shoulder at the origin.
 * [reach] (0.5-1.0) shortens the path for limited range.
 */
fun diagonal(
    level: GameLevel,
    side: Side,
    reach: Double,
): Diagonal {
    // D1: same-side hip -> opposite ear. Otherwise D2: opposite hip -> up and out above the same shoulder.
    val d1 = level == GameLevel.PNF_D1
    val start = if (d1) Pt(0.30, -0.88) else Pt(-0.48, -0.80)
    val fullEnd = if (d1) Pt(-0.50, 0.24) else Pt(0.55, 0.72)
    val bulge = if (d1) 0.10 else -0.10
    val r = reach.coerceIn(0.5, 1.0)
    val end = lerp(start, fullEnd, r)
    val mid = lerp(start, end, 0.5)
    val dir = sub(end, start)
    val len = fmax(sqrt(dir.x * dir.x + dir.y * dir.y), 1e-9)
    val normal = Pt(-dir.y / len, dir.x / len)
    val control = add(mid, scale(normal, bulge * len))
    val s = side.sign

    fun m(p: Pt): Pt = Pt(p.x * s, p.y)
    return Diagonal(m(start), m(control), m(end))
}

const val ZONE_RADIUS: Double = 0.13
private val FRUIT_T = doubleArrayOf(0.38, 0.64, 0.9)
private const val SWIPE_TIMEOUT = 30.0
private const val TAU = 2.0 * PI

class PnfRound private constructor(
    val path: Diagonal,
    val withBombs: Boolean,
    val repsTotal: Int,
    private val rng: FastRand,
) {
    constructor(
        level: GameLevel,
        side: Side,
        reach: Double,
        reps: Int,
        withBombs: Boolean,
        seed: Long,
    ) : this(diagonal(level, side, reach), withBombs, maxOf(reps, 1), FastRand(seed))

    var phase: Phase = Phase.GO_TO_START
        private set
    private val fruitList = mutableListOf<Fruit>()
    private val bombList = mutableListOf<Bomb>()
    val fruits: List<Fruit> get() = fruitList
    val bombs: List<Bomb> get() = bombList
    var rep: Int = 0
        private set
    var combo: Int = 0
        private set
    var maxCombo: Int = 0
        private set
    var cleanReps: Int = 0
        private set
    var bombsHit: Int = 0
        private set
    var points: Long = 0
        private set
    private val repScoreList = mutableListOf<Double>()
    private val repAccuracyList = mutableListOf<Double>()
    val repScores: List<Double> get() = repScoreList
    val repAccuracy: List<Double> get() = repAccuracyList
    var phaseTime: Double = 0.0
        private set
    private var prev: Pt? = null
    private var devSum = 0.0
    private var devN = 0
    private var repBombs = 0
    private var repCleanSlices = 0

    private fun spawnWave() {
        fruitList.clear()
        for (t in FRUIT_T) {
            val kind = FruitKind.ALL[rng.usize(0 until FruitKind.ALL.size)]
            val pos = path.point(t + (rng.f64() - 0.5) * 0.06)
            val spin = rng.f64() * TAU
            fruitList.add(Fruit(kind, pos, 0.075, false, spin))
        }
        bombList.clear()
        if (withBombs) {
            val t = 0.4 + rng.f64() * 0.3
            val p = path.point(t)
            val tan = path.tangent(t)
            val normal = Pt(-tan.y, tan.x)
            val side = if (rng.bool()) 1.0 else -1.0
            bombList.add(Bomb(add(p, scale(normal, side * 0.27)), 0.07, false))
        }
    }

    fun scoreFraction(): Double = if (repScoreList.isEmpty()) 0.0 else repScoreList.rustSum() / repsTotal.toDouble()

    fun accuracy(): Double = if (devN == 0) {
        1.0
    } else {
        (1.0 - (devSum / devN.toDouble()) / 0.25).coerceIn(0.0, 1.0)
    }

    /** Mean path accuracy over completed reps. */
    fun sessionAccuracy(): Double = if (repAccuracyList.isEmpty()) {
        0.0
    } else {
        repAccuracyList.rustSum() / repAccuracyList.size.toDouble()
    }

    private fun finishRep(events: MutableList<PnfEvent>) {
        val total = maxOf(fruitList.size, 1).toDouble()
        val sliced = fruitList.count { it.sliced }.toDouble()
        val accuracy = accuracy()
        repAccuracyList.add(accuracy)
        val repScore = (0.6 * sliced / total + 0.4 * accuracy - 0.15 * repBombs.toDouble()).coerceIn(0.0, 1.0)
        repScoreList.add(repScore)
        val clean = sliced == total && repBombs == 0 && repCleanSlices.toDouble() == total
        if (clean) {
            combo += 1
            cleanReps += 1
            maxCombo = maxOf(maxCombo, combo)
            points += 20L * combo.toLong()
        } else {
            combo = 0
        }
        events.add(PnfEvent.RepDone(clean, combo))
    }

    /**
     * Forget the last hand position: the hand moved unseen, so the next update only re-anchors
     * the blade where the hand is then, without cutting there.
     */
    fun interrupt() {
        prev = null
    }

    fun update(
        hand: Pt,
        dt: Double,
    ): List<PnfEvent> {
        val events = mutableListOf<PnfEvent>()
        phaseTime += dt
        when (phase) {
            Phase.GO_TO_START -> {
                if (dist(hand, path.start) <= ZONE_RADIUS) {
                    rep += 1
                    spawnWave()
                    devSum = 0.0
                    devN = 0
                    repBombs = 0
                    repCleanSlices = 0
                    phase = Phase.SWIPE
                    phaseTime = 0.0
                    events.add(PnfEvent.RepStarted(rep))
                }
            }

            Phase.SWIPE -> {
                // `prev` is only empty right after an interrupt: landing on a fruit or bomb
                // after an unseen move is not a cut.
                val from = prev
                if (from != null) {
                    val motion = sub(hand, from)
                    val moved = sqrt(motion.x * motion.x + motion.y * motion.y)
                    for (i in fruitList.indices) {
                        val fruit = fruitList[i]
                        if (fruit.sliced || !(segPointDistance(from, hand, fruit.pos) <= fruit.radius + 0.02)) continue
                        fruitList[i] = fruit.copy(sliced = true)
                        val along =
                            if (moved > 1e-6) {
                                val t = path.tangent(0.6)
                                (motion.x * t.x + motion.y * t.y) / moved
                            } else {
                                1.0
                            }
                        val clean = along > 0.3
                        if (clean) repCleanSlices += 1
                        points += if (clean) 15L else 8L
                        events.add(PnfEvent.Sliced(fruit.pos, fruit.kind, clean))
                    }
                    for (i in bombList.indices) {
                        val bomb = bombList[i]
                        if (bomb.hit || !(segPointDistance(from, hand, bomb.pos) <= bomb.radius)) continue
                        bombList[i] = bomb.copy(hit = true)
                        repBombs += 1
                        bombsHit += 1
                        points -= 20L
                        events.add(PnfEvent.Bomb(bomb.pos))
                    }
                }
                devSum += path.distance(hand)
                devN += 1
                if (dist(hand, path.end) <= ZONE_RADIUS || phaseTime > SWIPE_TIMEOUT) {
                    events.add(PnfEvent.ReachedTop)
                    phase = Phase.RETURN
                    phaseTime = 0.0
                }
            }

            Phase.RETURN -> {
                if (dist(hand, path.start) <= ZONE_RADIUS || phaseTime > SWIPE_TIMEOUT) {
                    points += 5L
                    finishRep(events)
                    fruitList.clear()
                    bombList.clear()
                    phaseTime = 0.0
                    if (rep >= repsTotal) {
                        phase = Phase.DONE
                        events.add(PnfEvent.Finished)
                    } else {
                        phase = Phase.GO_TO_START
                    }
                }
            }

            Phase.DONE -> Unit
        }
        prev = hand
        return events
    }

    /** An independent copy, random generator included (Rust `Clone`). */
    fun deepCopy(): PnfRound {
        val c = PnfRound(path, withBombs, repsTotal, rng.copy())
        c.phase = phase
        c.fruitList.addAll(fruitList)
        c.bombList.addAll(bombList)
        c.rep = rep
        c.combo = combo
        c.maxCombo = maxCombo
        c.cleanReps = cleanReps
        c.bombsHit = bombsHit
        c.points = points
        c.repScoreList.addAll(repScoreList)
        c.repAccuracyList.addAll(repAccuracyList)
        c.phaseTime = phaseTime
        c.prev = prev
        c.devSum = devSum
        c.devN = devN
        c.repBombs = repBombs
        c.repCleanSlices = repCleanSlices
        return c
    }
}
