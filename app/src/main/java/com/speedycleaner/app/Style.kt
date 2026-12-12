package com.speedycleaner.app

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color

import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal data class Palette(
    val bg: Color = Color(0xff0b0b0d), val surface: Color = Color(0xff17171b),
    val elevated: Color = Color(0xff222228), val text: Color = Color(0xfff5f5f7),
    val secondary: Color = Color(0xff92929d), val line: Color = Color(0xff29292f),
    val accent: Color = Color(0xff8b9dff), val light: Boolean = false
)
internal val LocalPalette = staticCompositionLocalOf { Palette() }
internal val colors @Composable get() = LocalPalette.current
internal val green = Color(0xff52d6a0)
internal val red = Color(0xffff626f)
internal val roboto = FontFamily(
    Font(R.font.roboto_400, FontWeight.Normal),
    Font(R.font.roboto_500, FontWeight.Medium),
    Font(R.font.roboto_600, FontWeight.SemiBold),
    Font(R.font.roboto_700, FontWeight.Bold),
    Font(R.font.roboto_800, FontWeight.ExtraBold)
)

@Composable
internal fun Label(
    text: String, size: Int = 12, color: Color = colors.text, weight: Int = 400,
    modifier: Modifier = Modifier, lines: Int = Int.MAX_VALUE, align: TextAlign? = null
) {
    Text(text, modifier, style = TextStyle(color = color, fontSize = size.sp, fontFamily = roboto,
        fontWeight = FontWeight(weight), lineHeight = (size * 1.24f).sp, textAlign = align ?: TextAlign.Start),
        maxLines = lines, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun Eyebrow(text: String, color: Color = colors.secondary) {
    Text(text, style = TextStyle(color = color, fontSize = 9.sp, fontFamily = roboto,
        fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp))
}

internal enum class Glyph(val path: String, val fill: Boolean = false) {
    BACK("M19 12H5M12 19L5 12L12 5"),
    NEXT("M5 12H19M12 5L19 12L12 19"),
    DOWN("M6 9L12 15L18 9"),
    CHECK("M20 6L9 17L4 12"),
    DOUBLE("M18 6L7 17L2 12M22 10L15 17L13 15"),
    CLOSE("M18 6L6 18M6 6L18 18"),
    TRASH("M3 6H21M19 6V20Q19 22 17 22H7Q5 22 5 20V6M9 6V4Q9 2 11 2H13Q15 2 15 4V6M10 11V17M14 11V17"),
    FILTER("M22 3H2L10 12.5V19L14 21V12.5Z"),
    SLIDERS("M4 21V14M4 10V3M12 21V12M12 8V3M20 21V16M20 12V3M1 14H7M9 8H15M17 16H23"),
    SEARCH("M21 21L16.6 16.6M19 11A8 8 0 1 1 3 11A8 8 0 1 1 19 11Z"),
    SETTINGS("M10 2H14L15 5L17 6L20 5L22 9L20 11V13L22 15L20 19L17 18L15 19L14 22H10L9 19L7 18L4 19L2 15L4 13V11L2 9L4 5L7 6L9 5ZM15 12A3 3 0 1 1 9 12A3 3 0 1 1 15 12"),
    LIST("M8 6H21M8 12H21M8 18H21M3 6H3.1M3 12H3.1M3 18H3.1"),
    GRID("M3 3H10V10H3ZM14 3H21V10H14ZM3 14H10V21H3ZM14 14H21V21H14Z"),
    DRIVE("M5 5H19L22 14V19H2V14ZM2 14H22M6 16.5H6.1M10 16.5H10.1"),
    IMAGE("M3 3H21V21H3ZM3 17L8 12L12 16L16 11L21 16M10 8A1.5 1.5 0 1 1 7 8A1.5 1.5 0 1 1 10 8"),
    VIDEO("M3 5H16V19H3ZM16 10L22 7V17L16 14"),
    SHIELD("M12 2C15 5 19 5 21 6V12C21 17 18 20 12 22C6 20 3 17 3 12V6C5 5 9 5 12 2ZM8 12L11 15L16 10"),
    HELP("M22 12A10 10 0 1 1 2 12A10 10 0 1 1 22 12ZM9 9C10 5 16 6 15 10C14.5 11 12 11 12 14M12 17H12.1"),
    INFO("M22 12A10 10 0 1 1 2 12A10 10 0 1 1 22 12ZM12 11V17M12 7H12.1"),
    UNDO("M3 7V13H9M3 13L7 9C14 3 22 9 20 16"),
    SKIP("M5 5L15 12L5 19ZM19 5V19"),
    MORE("M5 12H5.1M12 12H12.1M19 12H19.1"),
    BOLT("M13 2L3 14H11L10 22L21 10H13Z", true),
    PLAY("M7 4L20 12L7 20Z", true),
    PAUSE("M6 4H10V20H6ZM14 4H18V20H14Z", true),
    MUTE("M3 9H7L12 4V20L7 15H3ZM16 9L22 15M22 9L16 15"),
    VOLUME("M3 9H7L12 4V20L7 15H3ZM16 9Q19 12 16 15M19 5Q25 12 19 19"),
    LOCK("M5 10H19V21H5ZM8 10V6A4 4 0 0 1 16 6V10M12 14V17"),
    CLOCK("M22 12A10 10 0 1 1 2 12A10 10 0 1 1 22 12ZM12 6V12L16 14")
}

@Composable
internal fun Icon(glyph: Glyph, color: Color = colors.text, size: Int = 20) {
    val path = remember(glyph) { androidx.compose.ui.graphics.vector.PathParser().parsePathString(glyph.path).toPath() }
    Canvas(Modifier.size(size.dp)) {
        scale(this.size.width / 24f, this.size.height / 24f, Offset.Zero) {
            if (glyph.fill) drawPath(path, color) else drawPath(path, color,
                style = Stroke(width = 1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
internal fun IconAction(
    glyph: Glyph, name: String, modifier: Modifier = Modifier, tint: Color = colors.text,
    fill: Color = Color.Transparent, outline: Color = Color.Transparent, size: Int = 20,
    hit: Int = 44, action: () -> Unit
) {
    Box(modifier.size(hit.dp).clip(CircleShape).background(fill).border(1.dp, outline, CircleShape)
        .semantics { contentDescription = name }.clickable(role = Role.Button, onClick = action),
        contentAlignment = Alignment.Center) { Icon(glyph, tint, size) }
}

@Composable
internal fun Action(
    text: String, modifier: Modifier = Modifier.fillMaxWidth(), glyph: Glyph? = null,
    fill: Color = colors.elevated, tint: Color = colors.text, outline: Color = Color.Transparent,
    enabled: Boolean = true, height: Int = 46, radius: Int = 14, action: () -> Unit
) {
    val shape = RoundedCornerShape(radius.dp)
    Row(modifier.heightIn(min = height.dp).clip(shape).background(fill.copy(alpha = if (enabled) fill.alpha else .35f))
        .border(1.dp, outline, shape).clickable(enabled = enabled, role = Role.Button, onClick = action)
        .padding(horizontal = 10.dp, vertical = 7.dp), horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically) {
        if (glyph != null) { Icon(glyph, tint, 16); Spacer(Modifier.width(7.dp)) }
        Label(text, 12, tint, 700, align = TextAlign.Center)
    }
}

@Composable
internal fun Progress(value: Float, modifier: Modifier = Modifier, height: Int = 4) {
    Box(modifier.fillMaxWidth().height(height.dp).clip(CircleShape).background(colors.line)) {
        Box(Modifier.fillMaxWidth(value.coerceIn(0f, 1f)).fillMaxHeight().background(colors.accent))
    }
}

@Composable
internal fun SwitchRow(name: String, checked: Boolean, toggle: () -> Unit) {
    val offset by animateDpAsState(if (checked) 16.dp else 0.dp, label = "Switch")
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Switch) { toggle() }
        .padding(horizontal = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(name, 12, weight = 600, modifier = Modifier.weight(1f).padding(end = 8.dp))
        Box(Modifier.size(38.dp, 22.dp).clip(CircleShape)
            .background(if (checked) colors.accent.copy(alpha = .65f) else colors.line).padding(3.dp)) {
            Box(Modifier.offset(x = offset).size(16.dp).background(Color.White, CircleShape))
        }
    }
    Rule()
}

@Composable internal fun Rule() { Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.line)) }
