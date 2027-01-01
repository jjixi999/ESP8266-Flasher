package io.github.jjixi999.esp8266flasher.data

import android.content.Context
import org.json.JSONObject

data class Settings(
    val animation: Float = 1f,
    val reducedMotion: Boolean = false,
    val haptics: Boolean = true,
    val sound: Boolean = false,
    val accent: Int = 0,
    val timestamps: Boolean = true,
    val maxLogLines: Int = 500,
    val folder: String = "",
    val flashBaud: Int = 115200,
    val monitorBaud: Int = 115200,
    val autoReset: Boolean = true,
    val fallbackFlashSize: Int = 4 * 1024 * 1024,
    val autoDetect: Boolean = true,
    val intro: Boolean = true,
)

class SettingsStore(context: Context) {
    private val p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun load(): Settings {
        val d = Settings()
        return Settings(
            p.getFloat("animation", d.animation), p.getBoolean("reducedMotion", d.reducedMotion),
            p.getBoolean("haptics", d.haptics), p.getBoolean("sound", d.sound), p.getInt("accent", d.accent),
            p.getBoolean("timestamps", d.timestamps), p.getInt("maxLogLines", d.maxLogLines),
            p.getString("folder", "") ?: "", p.getInt("flashBaud", d.flashBaud), p.getInt("monitorBaud", d.monitorBaud),
            p.getBoolean("autoReset", d.autoReset), p.getInt("flashSize", d.fallbackFlashSize),
            p.getBoolean("autoDetect", d.autoDetect), p.getBoolean("intro", d.intro),
        )
    }

    fun save(s: Settings) = p.edit()
        .putFloat("animation", s.animation).putBoolean("reducedMotion", s.reducedMotion)
        .putBoolean("haptics", s.haptics).putBoolean("sound", s.sound).putInt("accent", s.accent)
        .putBoolean("timestamps", s.timestamps).putInt("maxLogLines", s.maxLogLines)
        .putString("folder", s.folder).putInt("flashBaud", s.flashBaud).putInt("monitorBaud", s.monitorBaud)
        .putBoolean("autoDetect", s.autoDetect).putBoolean("intro", s.intro)
        .putBoolean("autoReset", s.autoReset).putInt("flashSize", s.fallbackFlashSize)
        .apply()

    fun loadProfiles(): Map<String, Map<String, String>> = runCatching {
        val root = JSONObject(p.getString("profiles", "{}")!!)
        root.keys().asSequence().associateWith { n ->
            val o = root.getJSONObject(n)
            o.keys().asSequence().associateWith { o.getString(it) }
        }
    }.getOrDefault(emptyMap())

    fun saveProfiles(m: Map<String, Map<String, String>>) =
        p.edit().putString("profiles", JSONObject(m.mapValues { JSONObject(it.value) }).toString()).apply()
}
