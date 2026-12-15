package com.techhelperz.thplayer

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

object AppSettings {
    const val THEME_DAY = 0
    const val THEME_NIGHT = 1
    const val THEME_SYSTEM = 2

    const val VIEW_LIST = 0
    const val VIEW_GRID = 1
    const val VIEW_SMALL_CARDS = 2

    private fun prefs(context: Context) =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun themeMode(context: Context): Int =
        prefs(context).getInt("theme_mode", THEME_NIGHT)

    fun setThemeMode(context: Context, mode: Int) {
        prefs(context).edit().putInt("theme_mode", mode).apply()
        applyTheme(context)
    }

    fun applyTheme(context: Context) {
        AppCompatDelegate.setDefaultNightMode(
            when (themeMode(context)) {
                THEME_DAY -> AppCompatDelegate.MODE_NIGHT_NO
                THEME_SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                else -> AppCompatDelegate.MODE_NIGHT_YES
            }
        )
    }

    fun viewType(context: Context): Int =
        prefs(context).getInt("view_type", VIEW_LIST)

    fun setViewType(context: Context, type: Int) {
        prefs(context).edit().putInt("view_type", type).apply()
    }
}
