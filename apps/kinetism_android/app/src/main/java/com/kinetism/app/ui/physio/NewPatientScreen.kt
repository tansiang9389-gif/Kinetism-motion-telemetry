package com.kinetism.app.ui.physio

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.kinetism.app.ui.PhysioDeps
import com.kinetism.app.ui.common.KScaffold
import com.kinetism.data.backend.BackendException
import com.kinetism.domain.clinical.Side
import com.kinetism.ui.components.Banner
import com.kinetism.ui.components.KCard
import com.kinetism.ui.components.PrimaryButton
import com.kinetism.ui.components.QuietButton
import com.kinetism.ui.components.SectionHeader
import com.kinetism.ui.components.Tone
import com.kinetism.ui.theme.Kin

@Composable
fun NewPatientScreen(
    deps: PhysioDeps,
    onBack: () -> Unit,
    onCreated: (patientId: String) -> Unit,
) {
    var code by rememberSaveable { mutableStateOf(suggestPatientCode()) }
    var name by rememberSaveable { mutableStateOf("") }
    var side by rememberSaveable { mutableStateOf<Side?>(null) }
    var bicep by rememberSaveable { mutableStateOf("") }
    var forearm by rememberSaveable { mutableStateOf("") }
    var armLength by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    // Required-field messages appear after the first attempt; range problems at once.
    var attempted by rememberSaveable { mutableStateOf(false) }
    // The code the server refused as already used, with its message.
    var refusedCode by rememberSaveable { mutableStateOf<String?>(null) }
    var refusal by rememberSaveable { mutableStateOf<String?>(null) }
    val form = NewPatientForm(code, name, side, bicep, forearm, armLength, notes)
    val errors = form.errors()
    val codeMessage = errors.code?.takeIf { attempted } ?: refusal?.takeIf { refusedCode == code.trim() }
    val nameMessage = errors.fullName?.takeIf { attempted }
    val action = rememberActionRunner()

    KScaffold(title = "New patient", onBack = onBack) {
        KCard(Modifier.fillMaxWidth()) {
            SectionHeader("Patient")
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.take(PATIENT_CODE_MAX) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Patient code") },
                singleLine = true,
                isError = codeMessage != null,
                supportingText = { Text(codeMessage ?: "Must be unique. Do not use identity card or phone numbers.") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Next),
            )
            QuietButton("Suggest another code", { code = suggestPatientCode() })
            Spacer(Modifier.height(4.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(NAME_MAX) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Full name") },
                singleLine = true,
                isError = nameMessage != null,
                supportingText = if (nameMessage != null) ({ Text(nameMessage) }) else null,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            )
            Spacer(Modifier.height(8.dp))
            FieldLabel("Affected side")
            Spacer(Modifier.height(6.dp))
            ChoiceRow(Side.entries, side, { it.label }, { side = it }, description = { "${it.label} side affected" })
            errors.side?.takeIf { attempted }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Kin.Error) }
        }

        KCard(Modifier.fillMaxWidth()) {
            SectionHeader("Arm measurements", eyebrow = "Optional")
            Caption("Used by the arm model behind the force and torque estimates. Leave blank to use typical values.")
            Spacer(Modifier.height(8.dp))
            CmField(bicep, { bicep = it }, "Bicep circumference", isError = errors.arm != null)
            CmField(forearm, { forearm = it }, "Forearm circumference", isError = errors.arm != null)
            CmField(armLength, { armLength = it }, "Arm length", isError = errors.arm != null)
            errors.arm?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Kin.Error) }
        }

        KCard(Modifier.fillMaxWidth()) {
            LongTextField(notes, { notes = it }, "Clinical notes (optional)", NOTES_MAX, error = errors.notes)
        }

        action.error?.let { Banner(it, tone = Tone.ERROR) }
        PrimaryButton(
            "Create patient",
            onClick = {
                attempted = true
                val row = form.toRow(createdBy = deps.userId)
                if (row != null) {
                    action.run {
                        try {
                            val patient = deps.repository.createPatient(row)
                            onCreated(patient.id)
                        } catch (e: BackendException.Rejected) {
                            // Only the patient code is unique among the fields entered here.
                            refusedCode = row.patientCode
                            refusal = e.message
                            throw e
                        }
                    }
                }
            },
            loading = action.busy,
        )
        Caption("Next, on the patient's page: create an invitation code so they can link the Kinetism app to this record.")
        Spacer(Modifier.height(24.dp))
    }
}
