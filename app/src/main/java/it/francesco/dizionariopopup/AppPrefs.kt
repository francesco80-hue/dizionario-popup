package it.francesco.dizionariopopup

import android.content.Context
import android.content.res.Configuration

object AppPrefs {
    private const val PREFS_NAME = "dizionario_popup_prefs"
    private const val KEY_THEME = "reading_theme"
    private const val KEY_TEXT_SIZE = "popup_text_size"
    private const val KEY_CLOSE_OUTSIDE = "close_on_outside_touch"

    const val THEME_SYSTEM = "SYSTEM"
    const val THEME_LIGHT = "LIGHT"
    const val THEME_DARK = "DARK"

    const val TEXT_NORMAL = "NORMAL"
    const val TEXT_LARGE = "LARGE"

    fun getTheme(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_THEME, THEME_SYSTEM) ?: THEME_SYSTEM

    fun setTheme(context: Context, theme: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME, theme)
            .apply()
    }

    fun isDarkEffective(context: Context): Boolean = when (getTheme(context)) {
        THEME_DARK -> true
        THEME_LIGHT -> false
        else -> (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    fun getTextSize(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_TEXT_SIZE, TEXT_NORMAL) ?: TEXT_NORMAL

    fun setTextSize(context: Context, size: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TEXT_SIZE, size)
            .apply()
    }

    fun isLargeText(context: Context): Boolean = getTextSize(context) == TEXT_LARGE

    fun getCloseOnOutsideTouch(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_CLOSE_OUTSIDE, true)

    fun setCloseOnOutsideTouch(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_CLOSE_OUTSIDE, enabled)
            .apply()
    }
}
