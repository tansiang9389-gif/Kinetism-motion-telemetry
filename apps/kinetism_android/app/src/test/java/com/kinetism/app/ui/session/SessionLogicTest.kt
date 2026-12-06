package com.kinetism.app.ui.session

import com.kinetism.data.model.MeasurementRow
import com.kinetism.data.model.MmtAssessmentRow
import com.kinetism.data.model.PatientRow
import com.kinetism.domain.clinical.Anthropometrics
import com.kinetism.domain.clinical.MmtResult
import com.kinetism.domain.clinical.Movement
import com.kinetism.domain.clinical.RuleBasedGrader
import com.kinetism.domain.clinical.Side
import com.kinetism.domain.clinical.gradeElbowFlexion
import com.kinetism.domain.clinical.gradeShoulderAbduction
import com.kinetism.domain.clinical.zoneOf
import com.kinetism.domain.kinematics.ArmPose
import com.kinetism.domain.math.Pt
import com.kinetism.domain.math.Vec3
import com.kinetism.domain.sensor.LinkState
import com.kinetism.domain.sensor.LinkStats
import com.kinetism.domain.sensor.Source
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionLogicTest {
    private fun pose(
        elevation: Double = 90.0,
        plane: Double? = 0.0,
        elbow: Double? = 0.0,
    ) = ArmPose(
        upperDir = Vec3.X,
        forearmDir = Vec3.X,
        elevationDeg = elevation,
        planeDeg = plane,
        elbowFlexionDeg = elbow,
        hand = Pt(1.0, 0.0),
        elbow = Pt(0.55, 0.0),
        forearmOrientation = null,
    )

    private fun stats(
        packets: Long = 100,
        upper: Boolean = true,
        forearm: Boolean = true,
        rate: Float = 20f,
        invalid: Long = 0,
        accuracy: Int? = null,
    ) = LinkStats(packets = packets, invalidPackets = invalid, rateHz = rate, upperPresent = upper, forearmPresent = forearm, accuracy = accuracy)

    @Test
    fun sensorStatusExplainsEachProblemTheReadmeLists() {
        val idle = sensorStatus(Source.NONE, LinkState.Idle, LinkStats())
        assertEquals("Sensor not connected", idle.title)
        assertEquals(StatusLevel.IDLE, idle.level)
        assertTrue(idle.hints.isEmpty() && idle.details.isEmpty())

        val notFound = sensorStatus(Source.BLUETOOTH, LinkState.Error("Physio_A not found. Switch the sensor on."), LinkStats())
        assertEquals(StatusLevel.ERROR, notFound.level)
        assertTrue(notFound.hints.first().startsWith("Physio_A not found"), "the link's own message comes first")
        assertTrue(notFound.hints.any { "Switch the master on" in it })

        val noData = sensorStatus(Source.BLUETOOTH, LinkState.NoData("Physio_A"), stats(packets = 0))
        assertEquals("Physio_A connected · no readings", noData.title)
        assertTrue(noData.hints.any { "IMU is not reporting" in it && "bno1_ok=0" in it })

        val noForearm = sensorStatus(Source.BLUETOOTH, LinkState.Streaming("Physio_A"), stats(forearm = false))
        assertEquals(StatusLevel.LIVE, noForearm.level)
        assertTrue(noForearm.details.contains("Upper arm ✓  Forearm sensor missing (shoulder still works)"))
        assertTrue(noForearm.hints.any { it.startsWith("Forearm sensor missing") })

        val noUpper = sensorStatus(Source.BLUETOOTH, LinkState.Streaming("Physio_A"), stats(upper = false))
        assertEquals(StatusLevel.WARN, noUpper.level, "calibration cannot start without the upper-arm IMU")
        assertTrue(noUpper.hints.any { "upper-arm (master) sensor sends no orientation" in it })

        val waiting = sensorStatus(Source.WIFI, LinkState.Listening("UDP 4210"), LinkStats(), listOf("192.168.1.23"), 4210)
        assertEquals("Wi-Fi: waiting for packets (UDP 4210)", waiting.title)
        assertEquals(StatusLevel.BUSY, waiting.level)
        assertTrue(waiting.hints.any { "UDP_HOST is 192.168.1.23 (port 4210)" in it && "same Wi-Fi network" in it })

        val portInUse = sensorStatus(Source.WIFI, LinkState.Error("Cannot listen on UDP port 4210 (in use)."), LinkStats())
        assertTrue(portInUse.hints.any { "Another program uses the port" in it })

        val garbage = sensorStatus(Source.BLUETOOTH, LinkState.Streaming("Physio_A"), LinkStats(packets = 10, invalidPackets = 3, upperPresent = true, forearmPresent = true, lastInvalid = "expected 8 values, got 3"))
        assertTrue(garbage.hints.any { "Last: expected 8 values, got 3." in it })
        assertTrue(garbage.details.contains("10 packets · 3 invalid"))

        val wifi =
            sensorStatus(
                Source.WIFI,
                LinkState.Streaming("Wi-Fi sensor 192.168.1.40"),
                LinkStats(packets = 400, rateHz = 25f, upperPresent = true, batteryPercent = 80, accuracy = 3, deviceRateHz = 100f, wifiSender = "192.168.1.40"),
            )
        assertEquals("Wi-Fi sensor 192.168.1.40 · 100 Hz", wifi.title, "the board's own sample rate")
        assertTrue(wifi.details.contains("Wi-Fi IMU (upper arm) · battery 80% · accuracy 3/3"))
        assertTrue(wifi.details.contains("Board 192.168.1.40"))
        assertTrue(wifi.hints.isEmpty(), "a single IMU is not a missing forearm")

        val simulator = sensorStatus(Source.SIMULATOR, LinkState.Simulated, stats(rate = 25f))
        assertEquals(StatusLevel.SIMULATED, simulator.level)
        assertTrue(simulator.details.first().contains("not a real sensor"))
    }

    @Test
    fun sensorQualityFollowsRateInvalidPacketsAndAccuracy() {
        assertEquals(QUALITY_GOOD, sensorQuality(Source.BLUETOOTH, stats()))
        assertEquals(QUALITY_DEGRADED, sensorQuality(Source.BLUETOOTH, stats(rate = 12f)))
        assertEquals(QUALITY_POOR, sensorQuality(Source.BLUETOOTH, stats(rate = 5f)))
        assertEquals(QUALITY_DEGRADED, sensorQuality(Source.BLUETOOTH, stats(packets = 90, invalid = 10)))
        assertEquals(QUALITY_POOR, sensorQuality(Source.BLUETOOTH, stats(packets = 70, invalid = 30)))
        assertEquals(QUALITY_DEGRADED, sensorQuality(Source.WIFI, stats(rate = 25f, accuracy = 2)))
        assertEquals(QUALITY_POOR, sensorQuality(Source.WIFI, stats(rate = 25f, accuracy = 1)))
        assertEquals(QUALITY_UNKNOWN, sensorQuality(Source.SIMULATOR, stats()), "the simulator is not a sensor")
        assertEquals(QUALITY_UNKNOWN, sensorQuality(Source.BLUETOOTH, stats(packets = 0)))
    }

    @Test
    fun postureWarningsUseTheDesktopThresholds() {
        assertEquals(listOf("Straighten the elbow (31° bent)"), postureWarnings(pose(elbow = 31.0)))
        assertTrue(postureWarnings(pose(elbow = 30.0)).isEmpty())
        assertEquals(listOf("Arm drifting forward (41°): keep it out to the side"), postureWarnings(pose(plane = 41.0)))
        assertTrue(postureWarnings(pose(plane = 40.0)).isEmpty())
        assertEquals(listOf("Arm moving behind the body"), postureWarnings(pose(plane = -31.0)))
        assertTrue(postureWarnings(pose(plane = -30.0, elbow = null)).isEmpty())
        assertTrue(postureWarnings(null).isEmpty())
    }

    private fun patient(
        sizes: Anthropometrics?,
        affected: Side?,
    ) = PatientRow(
        id = "p1",
        patientCode = "PT-1",
        fullName = "Pat",
        affectedSide = affected?.key,
        bicepCm = sizes?.bicepCm,
        forearmCm = sizes?.forearmCm,
        armLengthCm = sizes?.armLengthCm,
    )

    @Test
    fun aBaselineOnTheHealthyArmKeepsTheAffectedSideAndItsSizes() {
        val affectedArm = Anthropometrics(31.0, 26.0, 57.0)
        val healthyArm = Anthropometrics()
        val stroke = patient(affectedArm, Side.LEFT)
        assertNull(patientArmChanges(stroke, Side.RIGHT, healthyArm), "measuring the healthy arm changes nothing")
        assertNull(patientArmChanges(stroke, Side.LEFT, affectedArm), "unchanged sizes are not saved again")
        val remeasured = assertNotNull(patientArmChanges(stroke, Side.LEFT, healthyArm), "new affected-arm sizes")
        assertNull(remeasured.affectedSide)
        assertEquals(listOf(29.0, 24.5, 55.0), listOf(remeasured.bicepCm, remeasured.forearmCm, remeasured.armLengthCm))

        val first = assertNotNull(patientArmChanges(patient(null, null), Side.RIGHT, healthyArm))
        assertEquals("right", first.affectedSide, "the first measured side becomes the affected side")
        assertEquals(29.0, first.bicepCm)

        val baseline = assertNotNull(patientArmChanges(patient(null, Side.LEFT), Side.RIGHT, healthyArm), "sizes are better than none")
        assertNull(baseline.affectedSide)
        assertEquals(55.0, baseline.armLengthCm)
    }

    @Test
    fun typedSizesReadCommasKeepOneDecimalAndRefuseBlanks() {
        assertEquals(28.3, parseCm(" 28,25 "))
        assertEquals("28.3", formatCm(parseCm("28.25")))
        assertTrue(parseCm("").isNaN() && parseCm("abc").isNaN())
        assertEquals("Enter a bicep circumference between 10 and 65 cm.", Anthropometrics(parseCm(""), 24.0, 55.0).validate())
        assertEquals("", formatCm(null))
        assertNull(savedArm(patient(null, Side.LEFT)))
        assertEquals(Anthropometrics(30.0, 25.0, 60.0), savedArm(patient(Anthropometrics(30.0, 25.0, 60.0), null)))
    }

    private fun measure(
        movement: Movement,
        peak: Double,
        peakPose: ArmPose?,
    ) = AttemptMeasure(movement, Side.RIGHT, peak, peakPose, romDeg = peak - 2.0, durationS = 6.123, arm = Anthropometrics())

    @Test
    fun attemptsAreGradedAtThePeakAndItsPosture() {
        val swing = measure(Movement.SHOULDER_ABDUCTION, 95.0, pose(elevation = 95.0, plane = 80.0, elbow = 5.0))
        val result = gradeAttempt(swing)
        assertEquals(3, result.grade, "graded on the peak")
        assertTrue(result.rationale.contains("Arm drifted forward into flexion (80 deg"), result.rationale)
        assertEquals(gradeShoulderAbduction(95.0, 5.0, 80.0), result)

        val curl = measure(Movement.ELBOW_FLEXION, 100.0, pose(elevation = 20.0, plane = null, elbow = 100.0))
        assertEquals(gradeElbowFlexion(100.0, curl.forceN, curl.arm), gradeAttempt(curl))
        assertNull(curl.torqueNm, "torque is a shoulder estimate")
        assertEquals(Anthropometrics().shoulderTorqueNm(95.0), swing.torqueNm)
    }

    @Test
    fun theGradeFanShowsWhatRecordWouldSave() {
        val small = Anthropometrics(22.0, 18.0, 45.0)
        for (arm in listOf(Anthropometrics(), small)) {
            for (move in Movement.entries) {
                val zones = liveGradeZones(move, arm)
                // Every hundredth of a degree, so thresholds between the zones' samples are covered too.
                for (i in 0..18_000) {
                    val peak = i / 100.0
                    val recorded = gradeAttempt(AttemptMeasure(move, Side.LEFT, peak, null, peak, 3.0, arm)).grade
                    assertEquals(recorded, zones.zoneOf(peak)?.grade, "$move at $peak° with $arm")
                }
            }
        }
        val shoulder = liveGradeZones(Movement.SHOULDER_ABDUCTION, Anthropometrics())
        assertEquals(listOf(0, 1, 2, 3), shoulder.map { it.grade })
        assertTrue(
            fanDescription(Movement.SHOULDER_ABDUCTION, shoulder, currentDeg = 40.0, peakDeg = 88.0)
                .contains("Now in the grade 2 zone. This try reached the grade 3 zone. Grades 4 and 5 are tested by your physiotherapist."),
        )
        assertTrue(fanDescription(Movement.ELBOW_FLEXION, liveGradeZones(Movement.ELBOW_FLEXION, Anthropometrics()), null, 0.0).endsWith("No live data."))
    }

    @Test
    fun attemptRowsShareOneClientIdAndLabelSimulatorData() {
        val at = Instant.parse("2026-12-05T10:15:30Z")
        val shoulder = measure(Movement.SHOULDER_ABDUCTION, 85.456, pose())
        val result = gradeAttempt(shoulder)
        val upload = attemptUpload("c-1", "p1", shoulder, result, QUALITY_GOOD, simulated = false, at = at)
        val a = upload.assessment
        val m = upload.measurement
        assertEquals("c-1", a.clientId)
        assertEquals(a.clientId, m.clientId)
        assertEquals(listOf("p1", "right", "shoulder_abduction"), listOf(a.patientId, a.side, a.movement))
        assertEquals(result.grade, a.provisionalGrade)
        assertEquals(MmtAssessmentRow.TEST_POSITION_AGAINST_GRAVITY, a.testPosition)
        assertEquals(MmtAssessmentRow.STATUS_PROVISIONAL, a.status, "an automatic grade is provisional")
        assertNull(a.clinicalGrade)
        assertEquals(RuleBasedGrader.name to RuleBasedGrader.version, a.gradingMethod to a.gradingVersion)
        assertEquals(at.toString(), a.assessedAt)
        assertEquals(at.toString(), m.recordedAt)
        assertEquals(85.46, m.peakAngleDeg)
        assertEquals(83.46, m.romDeg)
        assertEquals(6.12, m.durationS)
        assertEquals(QUALITY_GOOD, m.sensorQuality)
        assertEquals(MeasurementRow.DATA_SOURCE_LIVE, m.dataSource)
        assertEquals(MmtAssessmentRow.TEST_POSITION_AGAINST_GRAVITY, m.testPosition)
        assertEquals(shoulder.torqueNm, m.torqueEstimateNm)
        assertEquals(MeasurementRow.TORQUE_METHOD, m.torqueMethod)

        val elbow = measure(Movement.ELBOW_FLEXION, 120.0, pose(elbow = 120.0))
        val demo = attemptUpload("c-2", "p1", elbow, gradeAttempt(elbow), QUALITY_UNKNOWN, simulated = true, at = at).measurement
        assertEquals(MeasurementRow.DATA_SOURCE_SIMULATOR, demo.dataSource)
        assertNull(demo.torqueEstimateNm)
        assertNull(demo.torqueMethod, "no torque method without a torque")
    }

    @Test
    fun simulatorDataIsPracticeOnlyOutsideTheDemo() {
        assertTrue(practiceOnly(simulated = true, isDemo = false))
        assertFalse(practiceOnly(simulated = true, isDemo = true), "the demo saves to its throwaway store")
        assertFalse(practiceOnly(simulated = false, isDemo = false))
    }

    @Test
    fun gradesTheSensorsCannotTellApartNeedThePhysiotherapist() {
        fun note(
            grade: Int,
            needs: Boolean = false,
        ) = physioNote(MmtResult(grade, "", "", needs))
        assertTrue(note(0, true)?.contains("0 and 1") == true)
        assertTrue(note(1)?.contains("0 and 1") == true)
        assertTrue(note(4)?.contains("manual resistance") == true)
        assertTrue(note(5)?.contains("manual resistance") == true)
        assertTrue(note(3, true)?.contains("test range") == true)
        assertNull(note(2))
        assertNull(note(3))
    }

    @Test
    fun theSaveLineSaysPlainlyWhenAnAttemptIsNotUploaded() {
        val shoulder = measure(Movement.SHOULDER_ABDUCTION, 60.0, pose())
        val attempt = SessionAttempt(1, "c", shoulder, gradeAttempt(shoulder), practice = false)
        assertEquals("Saving…" to false, attemptSaveText(attempt, queued = false, refusedBecause = null))
        val saved = attempt.copy(saved = true)
        assertEquals("Saved on this phone, waiting to upload" to false, attemptSaveText(saved, queued = true, refusedBecause = null))
        assertFalse(attemptSaveText(saved, queued = true, refusedBecause = "constraint").second)
        assertEquals("Uploaded for your physiotherapist" to true, attemptSaveText(saved, queued = false, refusedBecause = null))
        assertEquals("Simulator: practice only, not saved" to false, attemptSaveText(attempt.copy(practice = true), queued = false, refusedBecause = null))
        assertEquals(3, bestProvisional(listOf(attempt.copy(result = MmtResult(3, "", "", false)), attempt)))
    }

    @Test
    fun theWifiHintNamesThisPhonesAddress() {
        assertEquals(
            "Set UDP_HOST in the sensor firmware to this address: 192.168.1.23 (UDP port 4210).",
            udpHostHint(listOf("192.168.1.23"), 4210),
        )
        assertTrue(udpHostHint(emptyList(), 4210).contains("same Wi-Fi network"))
    }

    @Test
    fun theMmtTestIsTheShoulderTestThenTheElbowTest() {
        assertEquals(listOf(Movement.SHOULDER_ABDUCTION, Movement.ELBOW_FLEXION), testQueue(MMT_TEST))
        assertEquals(listOf(Movement.ELBOW_FLEXION), testQueue(Movement.ELBOW_FLEXION.key), "one check measures its movement")
        assertTrue(testQueue("not_a_check").isEmpty())
    }

    @Test
    fun finishingATestOpensTheNextTestThenTheResults() {
        val session = AssessSession(Side.RIGHT, null)
        session.stage = AssessStage.LIVE
        session.showResult = true
        session.finishTest(tests = 2, calibrated = true)
        assertEquals(1, session.index)
        assertEquals(AssessStage.LIVE, session.stage, "still calibrated: straight into the elbow test, as on the desktop")
        assertFalse(session.showResult)
        session.finishTest(tests = 2, calibrated = true)
        assertEquals(AssessStage.SUMMARY, session.stage, "after the last test, the results")

        val lost = AssessSession(Side.RIGHT, null)
        lost.finishTest(tests = 2, calibrated = false)
        assertEquals(AssessStage.CALIBRATE, lost.stage, "no degrees without a calibration: it comes first again")
        val single = AssessSession(Side.RIGHT, null)
        single.finishTest(tests = 1, calibrated = true)
        assertEquals(AssessStage.SUMMARY, single.stage)
    }
}
