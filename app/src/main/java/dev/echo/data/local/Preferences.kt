package dev.echo.data.local

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.*
import kotlinx.coroutines.flow.*

private val Context.settings by preferencesDataStore("echo")

fun Preferences.themeName() =
    this[Keys.theme] ?: if (this[Keys.oled] == true) "AMOLED" else "Artwork"

fun Preferences.playerStyle() = this[Keys.style] ?: "Expressive"

object Keys {
    val theme = stringPreferencesKey("theme")
    val style = stringPreferencesKey("playerStyle")
    val blur = booleanPreferencesKey("blur")
    val musicSpeed = intPreferencesKey("musicSpeed")
    val pitch = intPreferencesKey("semitones")
    val curve = stringPreferencesKey("fadeCurve")
    val oled = booleanPreferencesKey("oled")
    val accent = stringPreferencesKey("accent")
    val gapless = booleanPreferencesKey("gapless")
    val silence = booleanPreferencesKey("silence")
    val fade = intPreferencesKey("crossfade")
    val back = intPreferencesKey("back")
    val forward = intPreferencesKey("forward")
    val hide = booleanPreferencesKey("hidePlayed")
    val classify = booleanPreferencesKey("classify")
    val whitelist = booleanPreferencesKey("whitelist")
    val automatic = booleanPreferencesKey("autoScan")
    val gain = stringPreferencesKey("gain")
    val preamp = floatPreferencesKey("preamp")
    val preset = stringPreferencesKey("eq")
    val bands = stringPreferencesKey("bands")
    val grid = booleanPreferencesKey("grid")
    val sort = stringPreferencesKey("sort")

    fun speed(folder: String) = intPreferencesKey("speed:$folder")
}

@Singleton
class Settings @Inject constructor(@ApplicationContext context: Context) {
    private val store = context.settings
    val flow = store.data

    suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        store.edit { it[key] = value }
    }
}
