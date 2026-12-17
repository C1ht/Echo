package dev.echo.playback

import android.media.*
import android.os.Build
import androidx.datastore.preferences.core.*
import dev.echo.data.local.*
import dev.echo.data.repository.BackupFormat
import java.security.MessageDigest
import org.json.JSONArray

internal data class Route(
    val label: String = "Speaker",
    val id: String = "speaker",
    val headset: Boolean = false,
)

internal fun AudioDeviceInfo.route(): Route? {
    if (!isSink) return null
    return when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE -> Route()
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_LINE_ANALOG -> Route("Wired headphones", "wired", true)
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_ACCESSORY -> Route("USB · $productName", "usb:$productName", true)
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_HEARING_AID -> {
            val name = productName.toString()
            val device =
                if (Build.VERSION.SDK_INT >= 28)
                    runCatching { address }
                        .getOrNull()
                        ?.takeIf { it.isNotBlank() && it != "02:00:00:00:00:00" } ?: name
                else name
            val key =
                MessageDigest.getInstance("SHA-256")
                    .digest(device.toByteArray())
                    .take(10)
                    .joinToString("") { "%02x".format(it) }
            Route("Bluetooth · $name", "bt:$key", true)
        }
        else -> null
    }
}

private val scopedKeys =
    listOf(
        Keys.preset,
        Keys.bands,
        Keys.preamp,
        Keys.bassBoost,
        Keys.parametric,
        Keys.peq,
        Keys.crossfeed,
        Keys.balance,
        Keys.mono,
        Keys.limiter,
        Keys.loudness,
        Keys.virtualizer,
    )

internal fun MutablePreferences.changeOutput(id: String) {
    val old = this[Keys.outputProfile]
    if (old == id) return
    val current = mutablePreferencesOf()
    for (key in scopedKeys) {
        @Suppress("UNCHECKED_CAST") val k = key as Preferences.Key<Any>
        this[k]?.let { current[k] = it }
    }
    val encoded = BackupFormat.preferences(current).toString()
    if (old != null) this[Keys.profile(old)] = encoded else this[Keys.profile("default")] = encoded
    val next = this[Keys.profile(id)] ?: this[Keys.profile("default")] ?: encoded
    val rows = runCatching { JSONArray(next) }.getOrNull() ?: return
    scopedKeys.forEach { remove(it) }
    BackupFormat.apply(rows, this)
    this[Keys.outputProfile] = id
}
