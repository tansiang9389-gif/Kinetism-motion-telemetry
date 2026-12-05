package com.kinetism.data.backend

import com.kinetism.data.model.ProfileRow
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

/** Who is using the app. Routing depends only on this. */
sealed interface AuthState {
    data object Loading : AuthState

    data object SignedOut : AuthState

    /** Signed in; [profile] is null until it has been read (or while offline on first launch). */
    data class SignedIn(
        val userId: String,
        val email: String?,
        val profile: ProfileRow?,
        val demo: Boolean = false,
    ) : AuthState {
        val isPhysio: Boolean get() = profile?.isPhysio == true
    }
}

sealed interface SignUpResult {
    data object SignedIn : SignUpResult

    /** Email confirmation is on: the account exists but must be confirmed first. */
    data object ConfirmEmail : SignUpResult
}

/**
 * Backend failures, classified by what the app should do next.
 * [Offline] and [Server] are retried; the others need a person to act.
 */
sealed class BackendException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    class Offline(
        cause: Throwable? = null,
    ) : BackendException("No connection to the Kinetism server. Your work is saved on this phone.", cause)

    class Unauthorized(
        message: String = "Your session has ended. Please sign in again.",
    ) : BackendException(message)

    class Forbidden(
        message: String,
    ) : BackendException(message)

    /** The server refused the data itself (constraint, validation); retrying will not help. */
    class Rejected(
        message: String,
    ) : BackendException(message)

    class Server(
        message: String,
        cause: Throwable? = null,
    ) : BackendException(message, cause)

    class NotConfigured : BackendException("This build has no Kinetism server configured. Use the demo instead.")

    val retryable: Boolean get() = this is Offline || this is Server
}

/** The result of entering an invitation code (desktop `supabase/invites.rs`). */
sealed interface ClaimStatus {
    data class Linked(
        val patientId: String,
    ) : ClaimStatus

    /** Wrong, used, revoked or expired: the server never says which. */
    data object Invalid : ClaimStatus

    /** Too many wrong codes recently. */
    data object Locked : ClaimStatus

    data object AlreadyLinked : ClaimStatus

    /** A physiotherapist account cannot claim an invitation. */
    data object NotAllowed : ClaimStatus

    /** What to tell the person when the code did not link their account. */
    val message: String?
        get() =
            when (this) {
                is Linked -> null
                Invalid -> "That code did not work. Check it, or ask your physiotherapist for a new one."
                Locked -> "Too many wrong codes. Try again later (this can take up to a day), or ask your physiotherapist for a new code."
                AlreadyLinked -> "Your account is already linked to a patient record."
                NotAllowed -> "A physiotherapist account cannot use an invitation code."
            }

    companion object {
        fun parse(
            status: String?,
            patientId: String?,
        ): ClaimStatus = when (status) {
            "ok" -> patientId?.let(::Linked) ?: throw BackendException.Server("The reply had no patient")
            "invalid" -> Invalid
            "locked" -> Locked
            "already_linked" -> AlreadyLinked
            "not_allowed" -> NotAllowed
            else -> throw BackendException.Server("Unexpected reply to the invitation code")
        }
    }
}

object InviteCodes {
    /**
     * The code as the database expects it: 24 hex characters, dashes and spaces ignored,
     * any case. `null` when it cannot be a code, so a typing slip never counts as a
     * failed attempt against the rate limit.
     */
    fun normalize(input: String): String? {
        val code = input.filter { it.isLetterOrDigit() && it.code < 128 }.uppercase()
        return code.takeIf { c -> c.length == 24 && c.all { it in '0'..'9' || it in 'A'..'F' } }
    }

    /** Groups of four for reading aloud: `ABCD-1234-...`. */
    fun format(code: String): String = code.chunked(4).joinToString("-")
}

/** A freshly made invitation. The code exists only here, once: never log it. */
class NewInvite(
    val patientId: String,
    val code: String,
    val expiresAt: Instant,
) {
    override fun toString(): String = "NewInvite(patientId=$patientId, code=<hidden>, expiresAt=$expiresAt)"
}

enum class InviteStatus(
    val label: String,
) {
    ACTIVE("Invitation active"),
    EXPIRED("Invitation expired"),
    CLAIMED("Invitation used"),
    REVOKED("Invitation revoked"),
    ;

    companion object {
        /** An active invitation past its end is expired, even before the database says so. */
        fun of(
            storedStatus: String,
            expiresAt: Instant?,
            now: Instant,
        ): InviteStatus = when (storedStatus) {
            "claimed" -> CLAIMED
            "revoked" -> REVOKED
            else -> if (expiresAt == null || !expiresAt.isAfter(now)) EXPIRED else ACTIVE
        }
    }
}

object Timestamps {
    /** Parses a PostgREST `timestamptz` (`2026-12-04T15:24:23.123456+00:00`) or an ISO instant. */
    fun parse(text: String?): Instant? {
        if (text.isNullOrBlank()) return null
        return try {
            OffsetDateTime.parse(text).toInstant()
        } catch (_: DateTimeParseException) {
            try {
                Instant.parse(text)
            } catch (_: DateTimeParseException) {
                null
            }
        }
    }

    fun format(instant: Instant): String = instant.toString()
}

/** Supabase connection settings compiled into the build (publishable key only). */
data class BackendConfig(
    val url: String,
    val publishableKey: String,
) {
    val isConfigured: Boolean
        get() = url.startsWith("http") && publishableKey.isNotBlank() && !isSecretKey(publishableKey)

    companion object {
        /** A secret or service-role key must never be used by the app (desktop `config.rs` rule). */
        fun isSecretKey(key: String): Boolean {
            if (key.startsWith("sb_secret_")) return true
            val parts = key.split('.')
            if (parts.size != 3) return false
            val payload =
                runCatching {
                    String(java.util.Base64.getUrlDecoder().decode(parts[1].padEnd((parts[1].length + 3) / 4 * 4, '=')))
                }.getOrDefault("")
            return payload.contains("\"service_role\"")
        }
    }
}
