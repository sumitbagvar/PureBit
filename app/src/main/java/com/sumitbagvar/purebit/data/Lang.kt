package com.sumitbagvar.purebit.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** On-screen language. Reading it inside a screen redraws that screen when it changes. */
object Lang {
    var english by mutableStateOf(false)
        private set
    private var app: Context? = null

    fun init(context: Context) {
        app = context.applicationContext
        english = prefs()?.getBoolean("english", false) ?: false
    }

    fun use(en: Boolean) {
        english = en
        prefs()?.edit()?.putBoolean("english", en)?.apply()
    }

    private fun prefs() = app?.getSharedPreferences("app", Context.MODE_PRIVATE)
}

fun tr(hi: String, en: String): String = if (Lang.english) en else hi
