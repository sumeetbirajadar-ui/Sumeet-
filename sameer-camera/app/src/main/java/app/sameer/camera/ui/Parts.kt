package app.sameer.camera.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sameer.camera.auto.Rgb

val Ink = Color(0xFF0B0B0D)
val Panel = Color(0xFF1B1B1F)
val Turmeric = Color(0xFFF2B705)
val Kumkum = Color(0xFFC8102E)
val Soft = Color(0xFFB9B7B0)
val Leaf = Color(0xFF6BCB77)

val Small = TextStyle(fontSize = 13.sp, lineHeight = 17.sp)
val Numbers = TextStyle(fontSize = 13.sp, fontFeatureSettings = "tnum", fontWeight = FontWeight.Medium)

fun Rgb.color() = toArray().let { Color(it[0].coerceIn(0f, 1f), it[1].coerceIn(0f, 1f), it[2].coerceIn(0f, 1f)) }

@Composable
fun AppTheme(content: @Composable () -> Unit) = MaterialTheme(
    darkColorScheme(primary = Turmeric, onPrimary = Ink, background = Ink, surface = Panel, onSurface = Color.White),
) { CompositionLocalProvider(LocalContentColor provides Color.White, LocalTextStyle provides TextStyle(fontSize = 15.sp), content = content) }

@Composable
private fun CompositionLocalProvider(vararg v: androidx.compose.runtime.ProvidedValue<*>, content: @Composable () -> Unit) =
    androidx.compose.runtime.CompositionLocalProvider(*v, content = content)

@Composable
fun Chip(label: String, on: Boolean, swatch: Color? = null, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp))
            .background(if (on) Turmeric else Color(0xCC2A2A30))
            .selectable(on, enabled, role = Role.RadioButton, onClick = onClick).padding(horizontal = 13.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        if (swatch != null) Box(Modifier.size(14.dp).clip(CircleShape).background(swatch))
        Text(label, color = if (on) Ink else if (enabled) Color.White else Soft.copy(alpha = .5f), style = Small, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
fun ChipRow(content: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
    Arrangement.spacedBy(8.dp), content = content,
)

@Composable
fun RoundButton(@DrawableRes icon: Int, label: String, quarter: Int = 0, on: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) = Box(
    Modifier.size(48.dp).clip(CircleShape).background(if (on) Turmeric else Color(0x992A2A30)).clickable(enabled, role = Role.Button, onClick = onClick),
    Alignment.Center,
) {
    // Icons turn with the phone, so they read correctly when filming sideways.
    val angle = when (quarter) { 1 -> 90f; 2 -> 180f; 3 -> -90f; else -> 0f }
    Icon(painterResource(icon), label, Modifier.size(24.dp).rotate(angle), if (on) Ink else if (enabled) Color.White else Soft.copy(alpha = .4f))
}

@Composable
fun Switch(label: String, hint: String?, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, enabled, role = Role.Switch, onValueChange = onChange).padding(vertical = 9.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(label, color = if (enabled) Color.White else Soft)
        if (hint != null) Text(hint, color = Soft, style = Small)
    }
    androidx.compose.material3.Switch(on, null, enabled = enabled)
}
