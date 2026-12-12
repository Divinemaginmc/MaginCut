package com.magin.cut.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** MaginCut uses ink, slate and mint; other hues identify timeline layers. */
object Palette {
    val Black = Color(0xFF0D1112)
    /** The editor's chrome: top bar, timeline and dock. */
    val Chrome = Color(0xFF121819)
    /** Panels and sheets over the editor. */
    val Panel = Color(0xFF172021)
    /** Cards and raised rows. */
    val Card = Color(0xFF1C2526)
    val CardPressed = Color(0xFF263231)
    val Divider = Color(0xFF303D3D)
    val Accent = Color(0xFF61EDBA)
    val AccentSoft = Color(0xFF1A352D)
    val Sky = Color(0xFFA0C4F6)
    /** Words on the accent: the Export button's dark ink. */
    val OnAccent = Color(0xFF112722)
    /** The editor's top part: top bar, preview surround and play bar. */
    val EditorTop = Color(0xFF0B1011)
    /** The timeline and the bottom bar under it. */
    val Timeline = Color(0xFF12191A)
    /** The bottom bar while a clip is selected, and the panels. */
    val DockSelected = Color(0xFF1A2425)
    /** A raised neutral for handles and secondary controls. */
    val DockBack = Color(0xFF2A3839)
    /** Labels and icons in the bottom bar. */
    val DockText = Color(0xFFE2ECE8)
    /** Muted backing for inline setting chips. */
    val Chip = Color(0xFF243031)
    /** The "add audio" / "add text" rows and their tiles. */
    val HintRow = Color(0xFF1A2525)
    val HintIcon = Color(0xFF91A6A1)
    val Text = Color(0xFFF3F8F6)
    val TextSecondary = Color(0xFFB5C4C0)
    val TextTertiary = Color(0xFF94ABA5)
    val Disabled = Color(0xFF607672)
    /** Timeline clip colours by row. */
    val TextClip = Color(0xFF624382)
    val Lilac = Color(0xFFC3A4F8)
    /** Captions, a lighter amber than titles. */
    val CaptionClip = Color(0xFF775020)
    val Marker = Color(0xFFF2BF70)
    val EffectClip = Color(0xFF4D59A1)
    val FilterClip = Color(0xFF81436D)
    val StickerClip = Color(0xFF715425)
    val AudioClip = Color(0xFF294E49)
    /** Beat marks on sound clips. */
    val Beat = Color(0xFFFFDC76)
    val AudioWave = Color(0xFF68D8BA)
    val OverlayClip = Color(0xFF293739)
    val Danger = Color(0xFFFF707D)
}

object Type {
    val Display = TextStyle(fontFamily = StudioDisplay, color = Palette.Text, fontSize = 30.sp, lineHeight = 33.sp, letterSpacing = (-.65).sp, fontWeight = FontWeight.Bold)
    val Kicker = TextStyle(color = Palette.TextTertiary, fontSize = 10.sp, lineHeight = 14.sp, letterSpacing = 1.45.sp, fontWeight = FontWeight.SemiBold)
    val Title = TextStyle(color = Palette.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    val Body = TextStyle(color = Palette.Text, fontSize = 14.sp)
    val BodyStrong = TextStyle(color = Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    val Small = TextStyle(color = Palette.TextSecondary, fontSize = 12.sp)
    val Tiny = TextStyle(color = Palette.TextSecondary, fontSize = 10.sp)
    val Timecode = TextStyle(color = Palette.Text, fontSize = 12.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontWeight = FontWeight.Medium)
    val DockLabel = TextStyle(color = Palette.Text, fontSize = 10.sp)
}

@Composable
fun MaginCutTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.Accent,
            onPrimary = Palette.OnAccent,
            primaryContainer = Palette.AccentSoft,
            onPrimaryContainer = Palette.Accent,
            secondary = Palette.Sky,
            background = Palette.Black,
            surface = Palette.Panel,
            surfaceVariant = Palette.Card,
            onSurface = Palette.Text,
            onSurfaceVariant = Palette.TextSecondary,
            onBackground = Palette.Text,
            outline = Palette.TextTertiary,
            outlineVariant = Palette.Divider,
            error = Palette.Danger,
        ),
        content = content,
    )
}
