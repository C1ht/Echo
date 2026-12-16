package dev.echo.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import dev.echo.R
import dev.echo.data.local.Keys

/** Launcher icons. Each one is an activity-alias in the manifest; exactly one is enabled. */
enum class AppIcon(
    val label: String,
    val alias: String,
    @DrawableRes val back: Int,
    @DrawableRes val front: Int,
) {
    Classic("Classic Emerald", "dev.echo.icon.Classic", R.drawable.icon_classic_bg, R.drawable.icon_classic_fg),
    Coral("Neon Coral", "dev.echo.icon.Coral", R.drawable.icon_coral_bg, R.drawable.icon_coral_fg),
    Amoled("AMOLED Minimal", "dev.echo.icon.Amoled", R.drawable.icon_amoled_bg, R.drawable.icon_amoled_fg),
    Vinyl("Retro Vinyl", "dev.echo.icon.Vinyl", R.drawable.icon_vinyl_bg, R.drawable.icon_vinyl_fg);

    companion object {
        fun named(name: String?) = entries.firstOrNull { it.name == name } ?: Classic
    }
}

fun applyAppIcon(context: Context, icon: AppIcon) {
    val pm = context.packageManager
    // Enable the new alias before disabling the old one so the launcher entry is never missing.
    pm.setComponentEnabledSetting(
        ComponentName(context.packageName, icon.alias),
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
        PackageManager.DONT_KILL_APP,
    )
    AppIcon.entries
        .filter { it != icon }
        .forEach {
            pm.setComponentEnabledSetting(
                ComponentName(context.packageName, it.alias),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
}

@Composable
fun AppIconPicker() {
    val vm = VM.current
    val context = LocalContext.current
    val selected = AppIcon.named(Pref.current[Keys.appIcon])
    // Disabling the alias Echo was opened from closes its window, so ask before switching.
    var confirm by remember { mutableStateOf<AppIcon?>(null) }
    confirm?.let { icon ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Use ${icon.label}?") },
            text = {
                Text(
                    "Echo closes so your launcher can show the new icon. Playback keeps going; open Echo again from the new icon."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirm = null
                        vm.set(Keys.appIcon, icon.name)
                        applyAppIcon(context, icon)
                    }
                ) {
                    Text("Change icon")
                }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AppIcon.entries.forEach { icon ->
            val active = icon == selected
            val source = remember { MutableInteractionSource() }
            Column(
                Modifier.weight(1f)
                    .pressMotion(source, .94f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (active) Accent.copy(.18f) else Color.Transparent)
                    .border(
                        2.dp,
                        if (active) Accent else Color.Transparent,
                        RoundedCornerShape(18.dp),
                    )
                    .clickable(
                        interactionSource = source,
                        indication = LocalIndication.current,
                        role = Role.RadioButton,
                    ) {
                        if (!active) confirm = icon
                    }
                    .padding(vertical = 10.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Adaptive icons show the middle 72 of 108 units, so scale the layers up to match.
                Box(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp))) {
                    Image(painterResource(icon.back), null, Modifier.matchParentSize().scale(1.5f))
                    Image(painterResource(icon.front), null, Modifier.matchParentSize().scale(1.5f))
                }
                Text(
                    icon.label,
                    Modifier.padding(top = 6.dp),
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    textAlign = TextAlign.Center,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    color = if (active) Accent else Ink,
                )
            }
        }
    }
}
