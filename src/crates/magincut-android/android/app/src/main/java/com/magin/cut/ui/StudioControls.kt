package com.magin.cut.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val StudioGutter = 18.dp
internal val StudioCard = RoundedCornerShape(16.dp)
internal val StudioControl = RoundedCornerShape(13.dp)
internal val StudioSheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

@Composable
internal fun StudioKicker(label: String, modifier: Modifier = Modifier, color: Color = Palette.TextTertiary) {
    Text(label, style = Type.Kicker.copy(color = color), modifier = modifier)
}

@Composable
internal fun StudioButton(
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = true,
    enabled: Boolean = true,
    height: Dp = 50.dp,
    onClick: () -> Unit,
) {
    val ink = if (!enabled) Palette.Disabled else if (primary) Palette.OnAccent else Palette.Text
    Row(
        modifier.heightIn(min = height).clip(StudioControl)
            .background(if (primary && enabled) Palette.Accent else Palette.Card)
            .then(if (!primary || !enabled) Modifier.border(1.dp, Palette.Divider, StudioControl) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
    ) {
        if (icon != null) Glyph(icon, ink, size = 17.dp)
        Text(label, style = Type.BodyStrong.copy(color = ink, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center), modifier = Modifier.weight(1f, fill = false))
    }
}

@Composable
internal fun StudioIconButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    accent: Boolean = false,
    outlined: Boolean = false,
    size: Dp = 48.dp,
    onClick: () -> Unit,
) {
    val tint = if (!enabled) Palette.Disabled else if (accent) Palette.Accent else Palette.DockText
    Box(
        Modifier.size(size).clip(StudioControl)
            .background(if (accent && enabled) Palette.AccentSoft else if (outlined) Palette.Chrome else Color.Transparent)
            .then(if (outlined) Modifier.border(1.dp, Palette.Divider, StudioControl) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Glyph(icon, tint, size = 19.dp, description = label) }
}

/** Fits on one line at normal size; scrolls rather than truncating options at large font scales. */
@Composable
internal fun StudioChoices(
    labels: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) {
    if (labels.isEmpty()) return
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val minCell = (labels.maxOf { (it.length * 7f + 15f).coerceAtLeast(48f) } * scale).dp
        val gap = 5.dp
        val fits = maxWidth >= minCell * labels.size + gap * (labels.size - 1)
        Row(
            Modifier.fillMaxWidth().selectableGroup().then(if (fits) Modifier else Modifier.horizontalScroll(rememberScrollState())),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            labels.forEachIndexed { index, label ->
                val active = index == selected
                val fill by animateColorAsState(if (active) Palette.AccentSoft else Palette.Card, label = "choice")
                Box(
                    (if (fits) Modifier.weight(1f) else Modifier.widthIn(min = minCell))
                        .heightIn(min = 48.dp).clip(StudioControl).background(fill)
                        .border(1.dp, if (active) Palette.Accent.copy(alpha = .55f) else Palette.Divider, StudioControl)
                        .selectable(selected = active, role = Role.RadioButton, onClick = { onSelect(index) })
                        .padding(horizontal = 7.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = Type.Small.copy(color = if (active) Palette.Accent else Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun StudioDragHandle() {
    Box(Modifier.padding(top = 10.dp, bottom = 5.dp).size(34.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(Palette.Disabled))
}
