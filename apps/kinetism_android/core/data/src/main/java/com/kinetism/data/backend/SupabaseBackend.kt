package com.kinetism.data.backend

import android.content.Context
import com.kinetism.data.local.EncryptedSessionManager
import com.kinetism.data.model.GameSessionRow
import com.kinetism.data.model.InviteRow
import com.kinetism.data.model.MeasurementRow
import com.kinetism.data.model.MmtAssessmentRow
import com.kinetism.data.model.NewPatientRow
import com.kinetism.data.model.NewPlanRow
import com.kinetism.data.model.NotificationRow
import com.kinetism.data.model.PatientRow
import com.kinetism.data.model.PlanItemRow
import com.kinetism.data.model.PlanRow
import com.kinetism.data.model.ProfileRow
import com.kinetism.data.quietly
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.MemoryCodeVerifierCache
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.exception.AuthRestException
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.decodeRecord
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import io.github.jan.supabase.serializer.KotlinXSerializer
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import java.time.Instant

/** The real backend: Supabase Auth + PostgREST + Realtime, with RLS deciding visibility. */
class SupabaseBackend(
    config: BackendConfig,
    private val scope: CoroutineScope,
    private val profileCache: ProfileCache,
    sessionManager: (Json) -> SessionManager,
) : KinetismBackend {
    constructor(
        context: Context,
        config: BackendConfig,
        scope: CoroutineScope,
        profileCache: ProfileCache,
    ) : this(config, scope, profileCache, { json -> EncryptedSessionManager(context, json) })

    override val isDemo: Boolean = false

    private val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            encodeDefaults = true
        }

    val client: SupabaseClient =
        createSupabaseClient(config.url, config.publishableKey) {
            defaultSerializer = KotlinXSerializer(json)
            // Named explicitly: the default engine lookup goes through ServiceLoader, which R8 may strip.
            httpEngine = OkHttp.create()
            install(Auth) {
                this.sessionManager = sessionManager(json)
                // No OAuth/PKCE flows: keep the verifier in memory instead of shared preferences.
                codeVerifierCache = MemoryCodeVerifierCache()
                alwaysAutoRefresh = true
                autoLoadFromStorage = true
            }
            install(Postgrest)
            install(Realtime)
        }

    private val state = MutableStateFlow<AuthState>(AuthState.Loading)
    override val authState: StateFlow<AuthState> = state.asStateFlow()

    init {
        scope.launch {
            client.auth.sessionStatus.collect { status ->
                when (status) {
                    is SessionStatus.Authenticated -> onSignedIn(status.session.user?.id, status.session.user?.email)
                    is SessionStatus.NotAuthenticated -> state.value = AuthState.SignedOut
                    is SessionStatus.Initializing -> state.value = AuthState.Loading
                    // Offline with an expired token: stay signed in on the stored session; it refreshes later.
                    is SessionStatus.RefreshFailure -> {
                        val session = client.auth.currentSessionOrNull()
                        if (session != null) onSignedIn(session.user?.id, session.user?.email) else state.value = AuthState.SignedOut
                    }
                }
            }
        }
    }

    private fun onSignedIn(
        userId: String?,
        email: String?,
    ) {
        val uid = userId ?: client.auth.currentUserOrNull()?.id ?: return
        val current = state.value as? AuthState.SignedIn
        val known = current?.takeIf { it.userId == uid }?.profile ?: profileCache.load(uid)
        state.value = AuthState.SignedIn(uid, email ?: current?.email, known)
        scope.launch { quietly { fetchProfile() } }
    }

    private fun uid(): String = client.auth.currentUserOrNull()?.id ?: (state.value as? AuthState.SignedIn)?.userId ?: throw BackendException.Unauthorized()

    override suspend fun signIn(
        email: String,
        password: String,
    ) = call {
        client.auth.signInWith(Email) {
            this.email = email.trim()
            this.password = password
        }
    }

    override suspend fun signUp(
        email: String,
        password: String,
        fullName: String,
    ): SignUpResult = call {
        client.auth.signUpWith(Email) {
            this.email = email.trim()
            this.password = password
            data = buildJsonObject { put("full_name", fullName.trim()) }
        }
        if (client.auth.currentSessionOrNull() != null) SignUpResult.SignedIn else SignUpResult.ConfirmEmail
    }

    override suspend fun signOut() {
        quietly { client.auth.signOut() }
        profileCache.clear()
        state.value = AuthState.SignedOut
    }

    override suspend fun fetchProfile(): ProfileRow = call {
        val id = uid()
        val profile = client.from("profiles").select { filter { eq("id", id) } }.decodeSingle<ProfileRow>()
        profileCache.save(profile)
        val current = state.value as? AuthState.SignedIn
        if (current != null && current.userId == id) state.value = current.copy(profile = profile)
        profile
    }

    override suspend fun fetchPatients(): List<PatientRow> = call { client.from("patients").select { order("full_name", Order.ASCENDING) }.decodeList() }

    override suspend fun fetchAssessments(): List<MmtAssessmentRow> = call { client.from("mmt_assessments").select { order("assessed_at", Order.DESCENDING) }.decodeList() }

    override suspend fun fetchMeasurements(): List<MeasurementRow> = call { client.from("movement_measurements").select { order("recorded_at", Order.DESCENDING) }.decodeList() }

    override suspend fun fetchPlans(): List<PlanRow> = call {
        client
            .from("exercise_plans")
            .select(Columns.raw("*,exercise_plan_items(*)")) { order("created_at", Order.DESCENDING) }
            .decodeList<PlanRow>()
            // A plan whose items did not upload cannot be approved: not shown (desktop rule).
            .filter { it.items.isNotEmpty() }
    }

    override suspend fun fetchGameSessions(): List<GameSessionRow> = call { client.from("game_sessions").select { order("recorded_at", Order.DESCENDING) }.decodeList() }

    override suspend fun fetchNotifications(): List<NotificationRow> = call {
        val id = uid()
        client
            .from("notifications")
            .select {
                filter { eq("recipient_id", id) }
                order("created_at", Order.DESCENDING)
                limit(200)
            }.decodeList()
    }

    override suspend fun fetchInvites(): List<InviteRow> = call {
        // Optional table: before the invitation migration is applied it does not exist.
        runCatching {
            client
                .from("patient_invites")
                .select(Columns.list("id", "patient_id", "created_by", "created_at", "expires_at", "status")) {
                    order("created_at", Order.DESCENDING)
                }.decodeList<InviteRow>()
        }.getOrElse { if (it is PostgrestRestException && it.statusCode == 404) emptyList() else throw it }
    }

    override suspend fun upsertAssessment(row: MmtAssessmentRow): MmtAssessmentRow = call {
        client.from("mmt_assessments").upsert(row.copy(id = null, recordedBy = null, createdAt = null)) {
            onConflict = "client_id"
            ignoreDuplicates = true
        }
        client
            .from("mmt_assessments")
            .select { filter { eq("client_id", row.clientId) } }
            .decodeSingleOrNull<MmtAssessmentRow>()
            ?: throw BackendException.Forbidden("The assessment was not saved for this account.")
    }

    override suspend fun insertMeasurement(row: MeasurementRow) = call {
        client.from("movement_measurements").upsert(row.copy(id = null)) {
            onConflict = "client_id"
            ignoreDuplicates = true
        }
        Unit
    }

    override suspend fun insertGameSession(row: GameSessionRow) = call {
        client.from("game_sessions").upsert(row.copy(id = null)) {
            onConflict = "client_id"
            ignoreDuplicates = true
        }
        Unit
    }

    override suspend fun confirmAssessment(
        clientId: String,
        grade: Int,
        modifier: String?,
        notes: String?,
    ): MmtAssessmentRow = call {
        client
            .from("mmt_assessments")
            .update({
                set("status", MmtAssessmentRow.STATUS_CONFIRMED)
                set("clinical_grade", grade)
                set<String?>("clinical_modifier", modifier)
                set<String?>("clinician_notes", notes?.takeIf { it.isNotBlank() })
            }) {
                filter { eq("client_id", clientId) }
                select()
            }.decodeList<MmtAssessmentRow>()
            .firstOrNull()
            ?: throw BackendException.Forbidden("Only the assigned physiotherapist can confirm a grade.")
    }

    override suspend fun proposePlan(
        patientId: String,
        rationale: String?,
        items: List<PlanItemRow>,
    ): PlanRow = call {
        require(items.isNotEmpty()) { "A plan needs at least one exercise" }
        val plan =
            client
                .from("exercise_plans")
                .insert(NewPlanRow(patientId, rationale?.takeIf { it.isNotBlank() })) { select() }
                .decodeSingle<PlanRow>()
        client.from("exercise_plan_items").insert(items.map { it.copy(id = null, planId = plan.id) })
        fetchPlan(plan.id)
    }

    private suspend fun fetchPlan(id: String): PlanRow = client
        .from("exercise_plans")
        .select(Columns.raw("*,exercise_plan_items(*)")) { filter { eq("id", id) } }
        .decodeSingle()

    override suspend fun decidePlan(
        planId: String,
        status: String,
        notes: String?,
        validUntil: Instant?,
    ): PlanRow = call {
        client.from("exercise_plans").update({
            set("status", status)
            set<String?>("decision_notes", notes?.takeIf { it.isNotBlank() })
            if (validUntil != null) set("valid_until", validUntil.toString())
        }) {
            filter { eq("id", planId) }
        }
        fetchPlan(planId)
    }

    override suspend fun createPatient(row: NewPatientRow): PatientRow = call {
        // return=minimal: the creator only becomes able to SELECT the row once the
        // auto-assignment trigger has run, so read it back in a second request.
        client.from("patients").insert(row.copy(createdBy = uid()))
        client
            .from("patients")
            .select { filter { eq("patient_code", row.patientCode) } }
            .decodeSingleOrNull<PatientRow>()
            ?: throw BackendException.Forbidden("The patient was created but is not visible to this account.")
    }

    override suspend fun updatePatient(
        patientId: String,
        changes: PatientChanges,
    ): PatientRow = call {
        client
            .from("patients")
            .update({
                changes.fullName?.let { set("full_name", it.trim()) }
                changes.affectedSide?.let { set("affected_side", it) }
                changes.bicepCm?.let { set("bicep_circumference_cm", it) }
                changes.forearmCm?.let { set("forearm_circumference_cm", it) }
                changes.armLengthCm?.let { set("arm_length_cm", it) }
                changes.clinicalNotes?.let { set("clinical_notes", it) }
            }) {
                filter { eq("id", patientId) }
                select()
            }.decodeList<PatientRow>()
            .firstOrNull()
            ?: throw BackendException.Forbidden("You are not allowed to change this patient.")
    }

    override suspend fun createInvite(patientId: String): NewInvite = call {
        val reply =
            client.postgrest
                .rpc("create_patient_invite", buildJsonObject { put("p_patient", patientId) })
                .decodeAs<JsonObject>()
        val code =
            reply["token"]?.jsonPrimitive?.contentOrNull?.let(InviteCodes::normalize)
                ?: throw BackendException.Server("The invitation reply had no usable code")
        val expires =
            Timestamps.parse(reply["expires_at"]?.jsonPrimitive?.contentOrNull)
                ?: throw BackendException.Server("The invitation reply had no expiry")
        NewInvite(patientId, code, expires)
    }

    override suspend fun revokeInvite(patientId: String): Int = call {
        client.postgrest
            .rpc("revoke_patient_invite", buildJsonObject { put("p_patient", patientId) })
            .decodeAs<Int>()
    }

    override suspend fun claimInvite(code: String): ClaimStatus {
        // A typing slip is never sent: it would only use up an attempt.
        val normalized = InviteCodes.normalize(code) ?: return ClaimStatus.Invalid
        return call {
            val reply =
                client.postgrest
                    .rpc("claim_patient_invite", buildJsonObject { put("p_token", normalized) })
                    .decodeAs<JsonObject>()
            ClaimStatus.parse(
                reply["status"]?.jsonPrimitive?.contentOrNull,
                reply["patient_id"]?.jsonPrimitive?.contentOrNull,
            )
        }
    }

    override suspend fun sendReminder(
        recipientId: String,
        patientId: String,
        body: String,
    ) = call {
        client.from("notifications").insert(
            NotificationRow(
                recipientId = recipientId,
                patientId = patientId,
                type = NotificationRow.TYPE_REMINDER,
                body = body.trim().take(1000),
            ),
        )
        Unit
    }

    override suspend fun markNotificationRead(id: String) = call {
        client.from("notifications").update({ set("read_at", Instant.now().toString()) }) {
            filter { eq("id", id) }
        }
        Unit
    }

    override suspend fun registerPushToken(token: String) = call {
        client.postgrest.rpc("register_push_token", buildJsonObject { put("p_token", token) })
        Unit
    }

    override fun notificationInserts(userId: String): Flow<NotificationRow> = callbackFlow {
        val channel = client.realtime.channel("notifications-$userId")
        val changes =
            channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
                table = "notifications"
                filter("recipient_id", FilterOperator.EQ, userId)
            }
        val job = launch { changes.collect { trySend(it.decodeRecord<NotificationRow>()) } }
        quietly { channel.subscribe() }
        awaitClose {
            job.cancel()
            scope.launch { quietly { client.realtime.removeChannel(channel) } }
        }
    }

    private suspend fun <T> call(block: suspend () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: BackendException) {
        throw e
    } catch (e: Throwable) {
        throw classify(e)
    }

    companion object {
        /** Maps library errors to what the app should do next (retry, sign in, or tell the person). */
        fun classify(e: Throwable): BackendException = when (e) {
            is HttpRequestException, is IOException -> BackendException.Offline(e)
            is AuthRestException -> authError(e)
            is PostgrestRestException -> postgrestError(e)
            is RestException ->
                when (e.statusCode) {
                    401 -> BackendException.Unauthorized()
                    403 -> BackendException.Forbidden(e.description ?: e.error)
                    in 400..499 -> BackendException.Rejected(e.description ?: e.error)
                    else -> BackendException.Server(e.description ?: e.error, e)
                }
            is IllegalArgumentException -> BackendException.Rejected(e.message ?: "Invalid data")
            else -> if (e.cause is IOException) BackendException.Offline(e) else BackendException.Server(e.message ?: "Unexpected error", e)
        }

        private fun authError(e: AuthRestException): BackendException {
            val code = e.error
            return when {
                code.contains("invalid_credentials") || code.contains("invalid_grant") -> BackendException.Rejected("Email or password is wrong.")
                code.contains("email_not_confirmed") -> BackendException.Rejected("Confirm your email address first, then sign in.")
                code.contains("user_already_exists") || code.contains("email_exists") -> BackendException.Rejected("An account with this email already exists. Sign in instead.")
                code.contains("weak_password") -> BackendException.Rejected("Choose a longer password (at least 8 characters).")
                code.contains("over_") || e.statusCode == 429 -> BackendException.Rejected("Too many attempts. Wait a minute and try again.")
                e.statusCode in 500..599 -> BackendException.Server(e.description ?: code, e)
                else -> BackendException.Rejected(e.description ?: "Sign-in failed.")
            }
        }

        private fun postgrestError(e: PostgrestRestException): BackendException {
            val text = e.message ?: e.error
            return when {
                e.code == "42501" -> BackendException.Forbidden(friendly(text))
                e.code == "23505" -> BackendException.Rejected("That is already used. Choose another.")
                e.statusCode == 401 -> BackendException.Unauthorized()
                e.statusCode == 403 -> BackendException.Forbidden(friendly(text))
                e.statusCode in 400..499 -> BackendException.Rejected(friendly(text))
                else -> BackendException.Server(text, e)
            }
        }

        private fun friendly(text: String): String = when {
            text.contains("row-level security") -> "You are not allowed to do that for this patient."
            else -> text
        }
    }
}

/** Remembers the signed-in user's profile so the right screens open offline. */
interface ProfileCache {
    fun load(userId: String): ProfileRow?

    fun save(profile: ProfileRow)

    fun clear()
}
