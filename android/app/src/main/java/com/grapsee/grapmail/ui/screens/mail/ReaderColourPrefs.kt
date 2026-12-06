package com.grapsee.grapmail.ui.screens.mail

import android.content.Context

/** Removes colour overrides saved by older versions when the account signs out. */
internal object ReaderColourPrefs {
    fun clear(context: Context) {
        context.applicationContext.getSharedPreferences("grapmail-reader-colours", Context.MODE_PRIVATE)
            .edit().clear().apply()
    }
}
