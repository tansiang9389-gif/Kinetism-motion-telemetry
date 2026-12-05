package com.kinetism.app.reports

import com.kinetism.app.ui.auth.DISCLAIMER
import com.kinetism.data.demo.DemoIds
import com.kinetism.data.demo.DemoSeed
import com.kinetism.data.model.GameSessionRow
import com.kinetism.data.model.MeasurementRow
import com.kinetism.data.model.MmtAssessmentRow
import com.kinetism.data.model.PatientRow
import com.kinetism.data.model.PlanItemRow
import com.kinetism.data.model.PlanRow
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.Muscle
import com.kinetism.domain.clinical.Side
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val UTC: ZoneId = ZoneOffset.UTC
private val TODAY: LocalDate = LocalDate.of(2026, 12, 5)
private val NOW: Instant = TODAY.atTime(20, 0).atZone(UTC).toInstant()
private const val SECRET = "SECRET-NOTE"
private val PATIENT =
    PatientRow(
        id = "p1",
        patientCode = "PT-7",
        fullName = "Pat Report",
        affectedSide = "left",
        clinicalNotes = "$SECRET patient history",
    )

private var counter = 0

private fun at(
    daysAgo: Long,
    hour: Int = 12,
): String = TODAY
    .minusDays(daysAgo)
    .atTime(hour, 0)
    .atZone(UTC)
    .toInstant()
    .toString()

private fun assessment(
    movement: Movement,
    daysAgo: Long,
    estimate: Int?,
    confirmed: Int? = null,
    modifier: String? = null,
    side: String = "left",
    hour: Int = 12,
): MmtAssessmentRow = MmtAssessmentRow(
    clientId = "a${counter++}",
    patientId = "p1",
    side = side,
    movement = movement.key,
    assessedAt = at(daysAgo, hour),
    provisionalGrade = estimate,
    status = if (confirmed != null) MmtAssessmentRow.STATUS_CONFIRMED else MmtAssessmentRow.STATUS_PROVISIONAL,
    clinicalGrade = confirmed,
    clinicalModifier = modifier,
    confirmedAt = confirmed?.let { at(daysAgo, hour) },
    clinicianNotes = if (confirmed != null) "$SECRET clinician" else null,
)

private fun measurement(
    movement: Movement,
    daysAgo: Long,
    peak: Double?,
    side: String = "left",
    torque: Double? = null,
    simulator: Boolean = false,
): MeasurementRow = MeasurementRow(
    clientId = "m${counter++}",
    patientId = "p1",
    movement = movement.key,
    side = side,
    peakAngleDeg = peak,
    torqueEstimateNm = torque,
    torqueMethod = torque?.let { MeasurementRow.TORQUE_METHOD },
    dataSource = if (simulator) MeasurementRow.DATA_SOURCE_SIMULATOR else MeasurementRow.DATA_SOURCE_LIVE,
    recordedAt = at(daysAgo),
)

private fun game(
    daysAgo: Long,
    score: Double?,
    key: String = "pnf_d1",
    name: String = "PNF D1 slice",
    hour: Int = 12,
    patientId: String = "p1",
): GameSessionRow = GameSessionRow(
    clientId = "g${counter++}",
    patientId = patientId,
    planItemId = "item",
    gameName = name,
    exerciseKey = key,
    assistanceMode = "active",
    gameScore = score,
    recordedAt = at(daysAgo, hour),
)

private fun plan(
    version: Int,
    status: String,
    validUntil: String?,
    items: List<PlanItemRow> = emptyList(),
): PlanRow = PlanRow(
    id = "plan-$version",
    patientId = "p1",
    version = version,
    status = status,
    rationale = "$SECRET rationale",
    decidedAt = if (status == "pending") null else at(20),
    decisionNotes = "$SECRET decision",
    validUntil = validUntil,
    items = items,
)

private fun report(
    range: ReportRange = ReportRange.LAST_30_DAYS,
    assessments: List<MmtAssessmentRow> = emptyList(),
    measurements: List<MeasurementRow> = emptyList(),
    games: List<GameSessionRow> = emptyList(),
    plans: List<PlanRow> = emptyList(),
    demo: Boolean = false,
): ProgressReport = assembleReport(PATIENT, assessments, measurements, games, plans, range, NOW, UTC, demo)

/** Every string a report prints: its blocks and its laid-out pages. */
private fun printed(report: ProgressReport): String {
    val blocks =
        reportBlocks(report).joinToString("\n") { b ->
            when (b) {
                is DocBlock.Title -> "${b.text} ${b.subtitle.orEmpty()}"
                is DocBlock.Heading -> b.text
                is DocBlock.Paragraph -> b.text
                is DocBlock.Notice -> b.text
                is DocBlock.Facts -> b.rows.joinToString("\n") { "${it.first}: ${it.second}" }
                is DocBlock.Table -> (listOf(b.columns.map { it.title }) + b.rows.map { r -> r.map { it.text } }).joinToString("\n") { it.joinToString(" | ") }
                is DocBlock.LineChart -> b.series.joinToString { it.label }
                is DocBlock.BarChart -> b.bars.joinToString { "${it.label}=${it.value}" }
            }
        }
    val pages = layoutReport(report, FixedWidth).flatMap { it.ops }.filterIsInstance<DrawOp.Text>().joinToString("\n") { it.text }
    return blocks + "\n" + pages
}

/** Half an em per character: enough to exercise wrapping and pagination. */
internal object FixedWidth : TextMeasurer {
    override fun width(
        text: String,
        size: Float,
        bold: Boolean,
    ): Float = text.length * size * 0.5f
}

class ProgressReportTest {
    @Test
    fun `the last 30 days include day 29 and leave out day 30`() {
        val r =
            report(
                assessments = listOf(assessment(Movement.SHOULDER_ABDUCTION, 30, 2), assessment(Movement.SHOULDER_ABDUCTION, 29, 3)),
                measurements = listOf(measurement(Movement.SHOULDER_ABDUCTION, 30, 40.0), measurement(Movement.SHOULDER_ABDUCTION, 29, 50.0)),
                games = listOf(game(30, 60.0), game(29, 70.0)),
            )
        assertEquals(TODAY.minusDays(29), r.period.from)
        assertEquals(TODAY, r.period.to)
        assertEquals(30, r.period.days)
        assertEquals(listOf(50.0), r.measurements.map { it.degrees })
        assertEquals(listOf(50.0), r.romTrend.getValue(Movement.SHOULDER_ABDUCTION).map { it.degrees })
        assertEquals(1, r.adherence.sessions)
        assertEquals(1, r.pendingEstimates.single().attempts, "only the estimate inside the period")
        assertEquals("Last 30 days · 6 Nov 2026 – 5 Dec 2026", r.period.label)
    }

    @Test
    fun `local dates decide the period, in the report's zone`() {
        val lateGame = game(0, 80.0).copy(recordedAt = "2026-11-05T20:00:00Z")
        assertEquals(0, report(games = listOf(lateGame)).adherence.sessions, "5 Nov in UTC is before the period")
        val kl = assembleReport(PATIENT, emptyList(), emptyList(), listOf(lateGame), emptyList(), ReportRange.LAST_30_DAYS, NOW, ZoneId.of("Asia/Kuala_Lumpur"))
        assertEquals(LocalDate.of(2026, 11, 7), kl.period.from, "it is already 6 Dec in UTC+8")
        assertEquals(0, kl.adherence.sessions, "04:00 on 6 Nov in UTC+8 is still before 7 Nov")
    }

    @Test
    fun `90 days and all records reach further back`() {
        val rows = listOf(measurement(Movement.ELBOW_FLEXION, 120, 80.0), measurement(Movement.ELBOW_FLEXION, 60, 100.0), measurement(Movement.ELBOW_FLEXION, 2, 120.0))
        assertEquals(2, report(ReportRange.LAST_90_DAYS, measurements = rows).measurements.size)
        val all = report(ReportRange.ALL, measurements = rows, games = listOf(game(150, 50.0)))
        assertEquals(TODAY.minusDays(150), all.period.from, "from the first record of any kind")
        assertEquals(151, all.period.days)
        assertEquals(3, all.measurements.size)
        assertEquals(1, all.adherence.sessions)
        assertTrue(all.adherence.weekly)
        assertEquals(22, all.adherence.bars.size, "151 days in 7-day blocks")
    }

    @Test
    fun `records after today and of other patients are left out`() {
        val r =
            report(
                ReportRange.ALL,
                measurements = listOf(measurement(Movement.ELBOW_FLEXION, -2, 99.0), measurement(Movement.ELBOW_FLEXION, 1, 90.0).copy(patientId = "p2")),
                games = listOf(game(-1, 90.0), game(3, 70.0, patientId = "p2")),
            )
        assertTrue(r.measurements.isEmpty())
        assertEquals(0, r.adherence.sessions)
        assertNull(r.period.from)
    }

    @Test
    fun `confirmed grades and provisional estimates are reported apart`() {
        val r =
            report(
                assessments =
                listOf(
                    assessment(Movement.SHOULDER_ABDUCTION, 45, 2, confirmed = 2),
                    assessment(Movement.SHOULDER_ABDUCTION, 20, 3, confirmed = 2, modifier = "plus"),
                    assessment(Movement.SHOULDER_ABDUCTION, 12, 3),
                    assessment(Movement.SHOULDER_ABDUCTION, 6, 3, confirmed = 3, modifier = "minus"),
                    assessment(Movement.SHOULDER_ABDUCTION, 3, 3, hour = 9),
                    assessment(Movement.SHOULDER_ABDUCTION, 3, 4, hour = 10),
                    assessment(Movement.ELBOW_FLEXION, 40, 3, confirmed = 4),
                    assessment(Movement.ELBOW_FLEXION, 2, 5),
                    assessment(Movement.SHOULDER_ABDUCTION, 8, 1, confirmed = 1, side = "right"),
                ),
            )
        val shoulder = r.confirmedGrades.first { it.movement == Movement.SHOULDER_ABDUCTION && it.side == Side.LEFT }
        assertEquals("3-", shoulder.latest.value.label)
        assertEquals("2+", shoulder.firstInPeriod?.value?.label)
        assertEquals(2, shoulder.confirmedInPeriod)
        assertEquals("2+ → 3- (2 confirmed)", shoulder.changeText)
        assertEquals(listOf(Muscle.MIDDLE_DELTOID, Muscle.SUPRASPINATUS), shoulder.muscles)

        val elbow = r.confirmedGrades.first { it.movement == Movement.ELBOW_FLEXION }
        assertEquals(4, elbow.latest.value.grade, "the latest confirmed grade is reported even when given before the period")
        assertNull(elbow.firstInPeriod)
        assertEquals("Not reassessed in this period", elbow.changeText)

        assertEquals(
            listOf(Side.LEFT to Movement.SHOULDER_ABDUCTION, Side.LEFT to Movement.ELBOW_FLEXION, Side.RIGHT to Movement.SHOULDER_ABDUCTION),
            r.confirmedGrades.map { it.side to it.movement },
            "affected side first",
        )
        assertTrue(r.confirmedGrades.none { it.latest.value.grade == 5 }, "an estimate is never listed as a confirmed grade")

        val pendingShoulder = r.pendingEstimates.first { it.movement == Movement.SHOULDER_ABDUCTION }
        assertEquals(4, pendingShoulder.latest.value.grade)
        assertEquals(2, pendingShoulder.attempts, "the two attempts after the 3- confirmation; the reviewed-over one 12 days ago is not pending")
        assertEquals(5, r.pendingEstimates.first { it.movement == Movement.ELBOW_FLEXION }.latest.value.grade)
        assertEquals(2, r.pendingEstimates.size, "nothing pending on the right side")
    }

    @Test
    fun `adherence counts sessions, active days, scores and the streak`() {
        val games =
            listOf(
                game(0, 80.0, hour = 9),
                game(0, 90.0, hour = 18),
                game(1, 70.0),
                game(3, null),
                game(40, 100.0),
            )
        val a = report(games = games).adherence
        assertEquals(4, a.sessions)
        assertEquals(3, a.activeDays)
        assertEquals(30, a.periodDays)
        assertEquals(4 * 7.0 / 30, a.sessionsPerWeek, 1e-9)
        assertEquals(80.0, a.averageScore)
        assertEquals(90.0, a.bestScore, "the 100% outside the period does not count")
        assertEquals(2, a.currentStreak)
        assertFalse(a.weekly)
        assertEquals(30, a.bars.size)
        assertEquals(4, a.bars.sumOf { it.sessions })
        assertEquals(AdherenceBar("5", TODAY, TODAY, 2), a.bars.last())
        assertEquals(TODAY.minusDays(29), a.bars.first().from)
        assertEquals(listOf(GameSummary("PNF D1 slice", 4, 80.0, 90.0)), a.games)

        val quarter = report(ReportRange.LAST_90_DAYS, games = games).adherence
        assertTrue(quarter.weekly)
        assertEquals(13, quarter.bars.size)
        assertEquals(5, quarter.bars.sumOf { it.sessions })
        assertEquals(TODAY.minusDays(89), quarter.bars.first().from, "the oldest block is cut at the period start")
        assertEquals(TODAY.minusDays(84), quarter.bars.first().to)
        assertEquals(AdherenceBar("29 Nov", TODAY.minusDays(6), TODAY, 4), quarter.bars.last())
        assertEquals(5 * 7.0 / 90, quarter.sessionsPerWeek, 1e-9)
    }

    @Test
    fun `an empty record gives an empty report that still prints`() {
        val all = report(ReportRange.ALL)
        assertTrue(all.isEmpty)
        assertNull(all.period.from)
        assertEquals(0, all.period.days)
        assertEquals("All records · no records yet", all.period.label)
        assertEquals(0.0, all.adherence.sessionsPerWeek)
        assertNull(all.adherence.averageScore)
        assertNull(all.adherence.bestScore)
        assertTrue(all.adherence.bars.isEmpty())
        assertTrue(all.confirmedGrades.isEmpty() && all.pendingEstimates.isEmpty() && all.romTrend.isEmpty())
        assertNull(all.plan)

        val month = report()
        assertEquals(30, month.adherence.bars.size)
        assertTrue(month.adherence.bars.all { it.sessions == 0 })
        val text = printed(month)
        assertTrue(text.contains(DISCLAIMER))
        assertTrue(text.contains("No measurements in this period."))
        assertTrue(layoutReport(month, FixedWidth).isNotEmpty())
    }

    @Test
    fun `only the approved plan in force is reported`() {
        val items =
            listOf(
                PlanItemRow(exerciseKey = "pnf_d1", exerciseLevel = 2, assistanceMode = "active_assisted", prescribedSets = 2, prescribedReps = 8, caregiverRequired = true, caregiverInstructions = "$SECRET care"),
                PlanItemRow(exerciseKey = "isometric_hold", exerciseLevel = 3, assistanceMode = "active", prescribedDurationS = 30, resistanceNote = "$SECRET resistance"),
                PlanItemRow(exerciseKey = "new_game", exerciseLevel = 1, assistanceMode = "passive", prescribedReps = 5),
            )
        val plans =
            listOf(
                plan(1, "expired", at(30)),
                plan(2, "approved", at(-10), items),
                plan(3, "pending", null),
                plan(4, "approved", at(1)),
            )
        val p = assertNotNull(report(plans = plans).plan)
        assertEquals(2, p.version, "version 4 ran out yesterday; 3 is only proposed")
        assertEquals(Instant.parse(at(-10)), p.validUntil)
        assertEquals(
            listOf(
                ReportPlanItem("Level 1 - PNF D1 Slice", "2 × 8 reps", "Active-assisted", true),
                ReportPlanItem("Level 3 - Isometric Hold", "30 s", "Active", false),
                ReportPlanItem("new_game", "5 reps", "Passive (caregiver moves the arm)", false),
            ),
            p.items,
        )
        assertNull(report(plans = listOf(plan(1, "approved", at(1)), plan(2, "rejected", null))).plan)
        assertNotNull(report(plans = listOf(plan(5, "approved", null))).plan, "no end date")
    }

    @Test
    fun `clinical notes and invitation codes never reach the report`() {
        val r =
            report(
                assessments = listOf(assessment(Movement.ELBOW_FLEXION, 3, 3, confirmed = 3)),
                measurements = listOf(measurement(Movement.ELBOW_FLEXION, 3, 110.0, torque = 4.2)),
                games = listOf(game(1, 75.0)),
                plans =
                listOf(
                    plan(
                        1,
                        "approved",
                        null,
                        listOf(PlanItemRow(exerciseKey = "pnf_d1", exerciseLevel = 2, assistanceMode = "passive", caregiverInstructions = "$SECRET care", resistanceNote = "$SECRET load")),
                    ),
                ),
            )
        val text = printed(r)
        assertFalse(text.contains(SECRET), "no patient, clinician, plan or caregiver notes")
        assertFalse(text.contains("invit", ignoreCase = true))
        assertTrue(text.contains(DISCLAIMER))
        assertTrue(text.contains("4.2 N·m est."), "torque is labelled as an estimate")
        assertTrue(text.contains("Provisional estimates (not confirmed)"))
    }

    @Test
    fun `simulator recordings are labelled`() {
        val r = report(measurements = listOf(measurement(Movement.SHOULDER_ABDUCTION, 2, 70.0, simulator = true)))
        assertTrue(r.measurements.single().simulator)
        assertTrue(printed(r).contains("Simulator"))
    }

    @Test
    fun `file names are safe and dated`() {
        assertEquals("kinetism-report-SYN-001-20261205.pdf", reportFileName("SYN-001", TODAY))
        assertEquals("kinetism-report-a_b_c-20260101.pdf", reportFileName(" a b/c ", LocalDate.of(2026, 1, 1)))
        assertEquals("kinetism-report-patient-20261205.pdf", reportFileName("   ", TODAY))
        assertEquals("kinetism-report-PT-7-20261205.pdf", report().fileName)
    }

    @Test
    fun `the demo report of SYN-001 is complete and marked as demo`() {
        val world = DemoSeed.build(NOW)
        val patient = world.patients.first { it.id == DemoIds.PATIENT_A }
        val r = assembleReport(patient, world.assessments, world.measurements, world.games, world.plans, ReportRange.LAST_30_DAYS, NOW, UTC, demo = true)
        assertEquals(Side.RIGHT, r.affectedSide)
        assertEquals("3-", r.confirmedGrades.first { it.movement == Movement.SHOULDER_ABDUCTION }.latest.value.label)
        assertEquals("2 → 3- (3 confirmed)", r.confirmedGrades.first { it.movement == Movement.SHOULDER_ABDUCTION }.changeText)
        assertEquals(3, r.pendingEstimates.single().latest.value.grade)
        assertEquals(6, r.measurements.size)
        assertEquals(23, r.adherence.sessions)
        assertEquals(18, r.adherence.activeDays)
        assertEquals(3, r.adherence.currentStreak)
        assertEquals(4, r.plan?.items?.size)
        assertEquals(listOf(Muscle.ANTERIOR_DELTOID, Muscle.PECTORALIS_MAJOR, Muscle.INFRASPINATUS), r.gameTrainedMuscles.map { it.first })
        assertTrue(r.gameTrainedMuscles.all { it.second > 0 })
        assertEquals("DEMO · synthetic data", pageFrame(r).flag)
        assertTrue(printed(r).contains("DEMO · synthetic patient and data"))
    }
}
