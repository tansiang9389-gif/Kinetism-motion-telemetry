package com.kinetism.app.ui.auth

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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kinetism.app.ui.common.KScaffold
import com.kinetism.data.backend.BackendException
import com.kinetism.data.backend.ClaimStatus
import com.kinetism.data.backend.InviteCodes
import com.kinetism.data.repo.KinetismRepository
import com.kinetism.ui.components.Banner
import com.kinetism.ui.components.KCard
import com.kinetism.ui.components.PrimaryButton
import com.kinetism.ui.components.QuietButton
import com.kinetism.ui.components.Tone
import com.kinetism.ui.theme.Kin
import kotlinx.coroutines.launch

/**
 * A new patient login is not linked to any record until it claims the single-use code
 * a physiotherapist created (the database never lets a login link itself otherwise).
 */
@Composable
fun ClaimInviteScreen(
    repository: KinetismRepository,
    name: String?,
    onSignOut: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var code by rememberSaveable { mutableStateOf("") }
    var busy by rememberSaveable { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var refreshing by rememberSaveable { mutableStateOf(false) }
    KScaffold(title = "Link your account", subtitle = name?.takeIf { it.isNotBlank() }) {
        KCard {
            Text("Enter your invitation code", style = MaterialTheme.typography.titleMedium)
            Text(
                "Your physiotherapist gives you a 24-character code (in person or by phone). It links this account to your patient record. Codes work once and expire after 7 days.",
                style = MaterialTheme.typography.bodyMedium,
                color = Kin.Muted,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                code,
                { code = it.take(40) },
                label = { Text("Invitation code") },
                placeholder = { Text("XXXX-XXXX-XXXX-XXXX-XXXX-XXXX") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii),
            )
            val normalized = InviteCodes.normalize(code)
            if (code.isNotBlank() && normalized == null) {
                Text("A code has 24 letters (A–F) and digits.", style = MaterialTheme.typography.bodySmall, color = Kin.Warn)
            }
        }
        message?.let { Banner(it, tone = Tone.ERROR) }
        PrimaryButton(
            "Link my account",
            enabled = InviteCodes.normalize(code) != null,
            loading = busy,
            onClick = {
                busy = true
                message = null
                scope.launch {
                    message =
                        try {
                            repository.claimInvite(code).let { if (it is ClaimStatus.Linked) null else it.message }
                        } catch (e: BackendException) {
                            e.message
                        }
                    busy = false
                }
            },
        )
        QuietButton(
            if (refreshing) "Checking…" else "I was already linked — check again",
            {
                refreshing = true
                scope.launch {
                    repository.refresh()
                    refreshing = false
                }
            },
            Modifier.fillMaxWidth(),
        )
        QuietButton("Sign out", onSignOut, Modifier.fillMaxWidth(), color = Kin.Muted)
    }
}
