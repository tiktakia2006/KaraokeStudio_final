package com.example.karaokestudio.data.online

import com.example.karaokestudio.R
import com.example.karaokestudio.text.AppText

object AccountValidator {

    private val USERNAME = Regex("^[a-z0-9][a-z0-9_.-]{2,23}$")

    fun username(raw: String): String? {
        val value = raw.trim().lowercase()
        return when {
            value.length < 3 -> AppText.get(R.string.val_username_short)
            value.length > 24 -> AppText.get(R.string.val_username_long)
            !USERNAME.matches(value) -> AppText.get(R.string.val_username_chars)
            else -> null
        }
    }

    fun password(raw: String): String? = when {
        raw.length < 8 -> AppText.get(R.string.val_password_short)
        raw.length > 128 -> AppText.get(R.string.val_password_long)
        else -> null
    }

    fun nickname(raw: String): String? {
        val value = raw.trim()
        return when {
            value.length < 2 -> AppText.get(R.string.val_nickname_short)
            value.length > 24 -> AppText.get(R.string.val_nickname_long)
            else -> null
        }
    }
}
