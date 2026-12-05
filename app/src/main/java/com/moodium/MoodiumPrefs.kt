package com.moodium

import android.content.Context
import android.content.SharedPreferences
import com.moodium.opening.OpeningLanguage

/** Same keys and defaults as Unity's PlayerPrefs usage. */
class MoodiumPrefs(context: Context) {
    private val store: SharedPreferences =
        context.applicationContext.getSharedPreferences("moodium", Context.MODE_PRIVATE)

    var language: OpeningLanguage
        get() = if (store.getString(LANGUAGE, "Chinese").equals("English", ignoreCase = true)) {
            OpeningLanguage.English
        } else {
            OpeningLanguage.Chinese
        }
        set(value) = store.edit().putString(LANGUAGE, value.name).apply()

    var hasBag: Boolean
        get() = store.getInt(HAS_BAG, 1) == 1
        set(value) = store.edit().putInt(HAS_BAG, if (value) 1 else 0).apply()

    var askLanguage: Boolean
        get() = store.getInt(ASK_LANGUAGE, 1) == 1
        set(value) = store.edit().putInt(ASK_LANGUAGE, if (value) 1 else 0).apply()

    var askBag: Boolean
        get() = store.getInt(ASK_BAG, 1) == 1
        set(value) = store.edit().putInt(ASK_BAG, if (value) 1 else 0).apply()

    var openingCompleted: Boolean
        get() = store.getInt(COMPLETED, 0) == 1
        set(value) = store.edit().putInt(COMPLETED, if (value) 1 else 0).apply()

    /** Settings ▸ squeeze sensitivity, 1 (firm) to 5 (light). */
    var squeezeSensitivity: Int
        get() = store.getInt(SENSITIVITY, 3).coerceIn(1, 5)
        set(value) = store.edit().putInt(SENSITIVITY, value.coerceIn(1, 5)).apply()

    /** Settings ▸ progress pace: 0 standard, 1 brisk, 2 quick. */
    var progressPace: Int
        get() = store.getInt(PACE, 0).coerceIn(0, 2)
        set(value) = store.edit().putInt(PACE, value.coerceIn(0, 2)).apply()

    val paceMultiplier: Int get() = intArrayOf(1, 2, 4)[progressPace]

    fun consumeHelpFirstVisit(world: com.moodium.domain.World): Boolean {
        val key = "Moodium.WorldGuide.HelpPulse.${if (world == com.moodium.domain.World.Nature) "nature" else "candy"}"
        if (store.getBoolean(key, false)) return false
        store.edit().putBoolean(key, true).apply()
        return true
    }

    fun shouldAskLanguage(): Boolean = askLanguage || !openingCompleted || !store.contains(LANGUAGE)

    fun shouldAskBag(): Boolean = askBag || !openingCompleted || !store.contains(HAS_BAG)

    private companion object {
        const val LANGUAGE = "Moodium.Language"
        const val HAS_BAG = "Moodium.HasSensoryBag"
        const val ASK_LANGUAGE = "Moodium.Opening.AskLanguage"
        const val ASK_BAG = "Moodium.Opening.AskBag"
        const val COMPLETED = "Moodium.Opening.Completed"
        const val SENSITIVITY = "Moodium.SqueezeSensitivity"
        const val PACE = "Moodium.ProgressPace"
    }
}
