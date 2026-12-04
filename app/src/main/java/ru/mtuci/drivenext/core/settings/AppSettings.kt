package ru.mtuci.drivenext.core.settings

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

object AppSettings {
    private fun prefs(context: Context) = context.getSharedPreferences("drivenext_settings", Context.MODE_PRIVATE)
    fun theme(context: Context) = prefs(context).getInt("theme", AppCompatDelegate.MODE_NIGHT_NO)
    fun setTheme(context: Context, mode: Int) { prefs(context).edit().putInt("theme", mode).apply(); AppCompatDelegate.setDefaultNightMode(mode) }
    fun notifications(context: Context) = prefs(context).getBoolean("notifications", false)
    fun setNotifications(context: Context, enabled: Boolean) { prefs(context).edit().putBoolean("notifications", enabled).apply(); if (!enabled) BookingReminders.clear(context) }
}
