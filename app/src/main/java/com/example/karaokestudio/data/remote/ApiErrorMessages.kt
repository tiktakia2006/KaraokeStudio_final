package com.example.karaokestudio.data.remote

import com.example.karaokestudio.R
import com.example.karaokestudio.text.AppText

object ApiErrorMessages {

    private const val GENERIC_PREFIX = "HTTP "

    fun describe(error: Throwable): String = when (error) {
        is ApiException.NoNetwork -> AppText.get(R.string.api_no_network)
        is ApiException.Unauthorized -> unauthorized(error)
        is ApiException.RateLimited -> AppText.get(R.string.api_rate_limited, error.retryAfterSeconds.coerceAtLeast(1))
        is ApiException.Server -> AppText.get(R.string.api_server_error, error.status)
        is ApiException.Malformed -> AppText.get(R.string.api_malformed)
        is ApiException.Client -> clientMessage(error)
        else -> error.message?.takeIf { it.isNotBlank() } ?: AppText.get(R.string.err_unknown)
    }

    private fun unauthorized(error: ApiException.Unauthorized): String = when (error.code) {
        "session_expired" -> AppText.get(R.string.api_session_expired)
        "upload_sign_in" -> AppText.get(R.string.api_upload_sign_in)
        "sign_in_required" -> AppText.get(R.string.api_sign_in_required)
        else -> error.message?.takeIf { it.isNotBlank() && !it.startsWith(GENERIC_PREFIX) } ?: AppText.get(R.string.api_sign_in_required)
    }

    private fun clientMessage(error: ApiException.Client): String = when (error.code) {
        "username_taken" -> AppText.get(R.string.api_username_taken)
        "account_locked" -> AppText.get(R.string.api_account_locked)
        "upstream_error" -> AppText.get(R.string.api_upstream_error)
        "performance_not_synced" -> AppText.get(R.string.api_performance_not_synced)
        "quota_exceeded" -> AppText.get(R.string.api_quota_exceeded)
        "payload_too_large" -> AppText.get(R.string.api_payload_too_large)
        "unsupported_media_type" -> AppText.get(R.string.api_unsupported_media)
        "no_file" -> AppText.get(R.string.api_no_file)
        "bad_url" -> AppText.get(R.string.api_bad_url)
        else -> error.message?.takeIf { it.isNotBlank() && !it.startsWith(GENERIC_PREFIX) } ?: AppText.get(R.string.api_rejected, error.status)
    }
}
