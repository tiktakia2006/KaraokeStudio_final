package com.example.karaokestudio.text

import android.content.Context

interface TextProvider {
    fun get(id: Int, vararg args: Any): String
}

class ContextTextProvider(context: Context) : TextProvider {

    private val appContext = context.applicationContext

    override fun get(id: Int, vararg args: Any): String =
        if (args.isEmpty()) appContext.getString(id) else appContext.getString(id, *args)
}

object AppText {

    @Volatile
    private var provider: TextProvider = Placeholder

    fun install(value: TextProvider) {
        provider = value
    }

    fun get(id: Int, vararg args: Any): String = provider.get(id, *args)

    private object Placeholder : TextProvider {
        override fun get(id: Int, vararg args: Any): String =
            if (args.isEmpty()) "#$id" else "#$id:" + args.joinToString(",")
    }
}
