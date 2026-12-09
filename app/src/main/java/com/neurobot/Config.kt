package com.neurobot

import android.content.Context

object Config {
    // Clash of Clans: com.supercell.clashofclans   |   MLBB: com.mobile.legends
    const val GAME_PKG = "com.supercell.clashofclans"

    // open the game right after START
    const val AUTO_LAUNCH = true

    // AI brain. The key you paste decides which one is used:
    //   key starting with "sk-ant"  -> Claude (MODEL)
    //   any other key               -> Gemini (GEMINI_MODEL)
    const val MODEL = "claude-sonnet-5-5"
    const val GEMINI_MODEL = "gemini-3.8-flash"
    const val GEMINI_THINKING = "low"  // low | medium | high (low = faster)
    const val MAX_STEPS = 200          // safety cap per AI run
    const val IMG_MAX = 1024           // longest side of the screenshot sent to the AI
    const val STEP_DELAY_MS = 1200L    // pause between steps

    const val DEFAULT_GOAL =
        "Collect resources from collectors, then train troops and attack a multiplayer base. " +
            "Dismiss pop-ups. Never spend gems or real money."
}

/** API key + goal live on the phone only (never in the repo). */
object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("nb", Context.MODE_PRIVATE)
    fun apiKey(c: Context): String = sp(c).getString("key", "") ?: ""
    fun goal(c: Context): String = sp(c).getString("goal", Config.DEFAULT_GOAL) ?: Config.DEFAULT_GOAL
    fun save(c: Context, key: String, goal: String) {
        sp(c).edit().putString("key", key.trim()).putString("goal", goal.trim()).apply()
    }
}
