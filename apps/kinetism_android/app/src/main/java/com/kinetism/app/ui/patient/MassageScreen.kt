package com.kinetism.app.ui.patient

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kinetism.app.ui.PatientDeps
import com.kinetism.app.ui.common.KScaffold
import com.kinetism.ui.components.Banner
import com.kinetism.ui.components.KCard
import com.kinetism.ui.components.PrimaryButton
import com.kinetism.ui.components.QuietButton
import com.kinetism.ui.components.TileHeader
import com.kinetism.ui.components.Tone
import com.kinetism.ui.icons.KinIcons
import com.kinetism.ui.theme.Kin
import java.time.LocalDate
import java.time.ZoneId

/** General safety steps for the caregiver; the physiotherapist's own instructions come first. */
val MASSAGE_STEPS: List<String> =
    listOf(
        "Sit the patient comfortably, with the arm resting on a pillow or a table.",
        "Use slow, light strokes from the hand up towards the shoulder. Do not press hard.",
        "Stop at once if the patient reports pain, and tell the physiotherapist.",
        "Leave out any skin that is broken, swollen, red or hot, and ask the physiotherapist about it.",
    )

/**
 * One massage of Today's flow, done by the caregiver after an exercise: what to do, then a tick
 * kept on this phone (nothing is sent to the physiotherapist).
 */
@Composable
fun MassageScreen(
    deps: PatientDeps,
    massage: Int,
    onBack: () -> Unit,
) {
    val log = deps.session.careLog
    val patientId = deps.patient.id
    val today = remember { LocalDate.now(ZoneId.systemDefault()) }
    val doneFlow = remember(log, patientId, today) { log.massagesDone(patientId, today) }
    val done by doneFlow.collectAsStateWithLifecycle(initialValue = emptySet())
    KScaffold(title = "Massage the arm", subtitle = "After the ${ordinal(massage)} exercise", onBack = onBack) {
        KCard {
            TileHeader("For the caregiver", KinIcons.Hand, Kin.Accent)
            Spacer(Modifier.height(8.dp))
            Text(
                "Gently massage the patient's affected arm, as the physiotherapist showed you.",
                style = MaterialTheme.typography.bodyLarge,
            )
            for (step in MASSAGE_STEPS) {
                Spacer(Modifier.height(8.dp))
                Row {
                    Text("•", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.width(8.dp))
                    Text(step, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (massage in done) {
            Banner("Done today.", tone = Tone.GOOD)
            PrimaryButton("Back to Today", onBack)
            QuietButton("Not done yet", { log.setMassageDone(patientId, today, massage, done = false) })
        } else {
            PrimaryButton(
                "Massage done",
                {
                    log.setMassageDone(patientId, today, massage, done = true)
                    onBack()
                },
                icon = KinIcons.Check,
            )
            Text("The tick is kept on this phone only.", style = MaterialTheme.typography.bodySmall, color = Kin.Faint)
        }
    }
}
