package com.magin.cut.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.magin.cut.ui.Glyph
import com.magin.cut.ui.LucideIcons
import com.magin.cut.ui.Palette
import com.magin.cut.ui.StudioDisplay
import com.magin.cut.ui.StudioMark
import com.magin.cut.ui.StudioIconButton
import com.magin.cut.ui.Type
import com.magin.cut.ui.editor.panels.PanelFrame

internal enum class GuideMode(val label: String) { Off("Off"), Thirds("Thirds"), Social("Safe zones") }

@Composable
internal fun CompositionGuides(mode: GuideMode, modifier: Modifier) {
    if (mode == GuideMode.Off) return
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val line = 1.dp.toPx()
        if (mode == GuideMode.Thirds) {
            for (fraction in listOf(1f / 3f, 2f / 3f)) {
                fun guide(from: Offset, to: Offset) {
                    drawLine(Color.Black.copy(alpha = .54f), from, to, strokeWidth = line * 2.8f)
                    drawLine(Color.White.copy(alpha = .7f), from, to, strokeWidth = line)
                }
                guide(Offset(w * fraction, 0f), Offset(w * fraction, h))
                guide(Offset(0f, h * fraction), Offset(w, h * fraction))
            }
        } else {
            val portrait = w < h * .9f
            val left = w * .09f
            val right = w * if (portrait) .19f else .09f
            val top = h * .12f
            val bottom = h * if (portrait) .22f else .12f
            val inside = Size(w - left - right, h - top - bottom)
            val origin = Offset(left, top)
            drawRect(Color.Black.copy(alpha = .65f), origin, inside, style = Stroke(line * 3f))
            drawRect(Palette.Accent, origin, inside, style = Stroke(line, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))))
            drawRect(Color.Black.copy(alpha = .17f), size = Size(w, top))
            drawRect(Color.Black.copy(alpha = .17f), topLeft = Offset(0f, h - bottom), size = Size(w, bottom))
        }
    }
}

@Composable
private fun ToolAction(icon: ImageVector, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, primary: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    val tint = if (!enabled) Palette.Disabled else if (primary) Palette.OnAccent else Palette.Text
    Row(
        modifier.heightIn(min = 44.dp).clip(shape).background(if (primary && enabled) Palette.Accent else Palette.Card)
            .then(if (primary && enabled) Modifier else Modifier.border(1.dp, Palette.Divider, shape))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(icon, tint, size = 16.dp)
        Text(label, style = Type.BodyStrong.copy(fontSize = 12.sp, color = tint))
    }
}

@Composable
internal fun PrecisionPanel(vm: EditorViewModel) {
    val length = vm.timeline?.durationUs ?: 0L
    val markerAt = vm.frameGrid.nearest(vm.playhead, length)
    val cutAt = vm.precisionCutTime(length)
    val target = vm.selectedClip ?: vm.mainClipAtPlayhead()
    val markers = vm.studioMarkers
    var renaming by remember { mutableStateOf<StudioMarker?>(null) }
    PanelFrame("Precision tools", vm, tall = true, titleOnTop = true) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text("FRAME CONTROL", style = Type.Tiny.copy(color = Palette.Accent, letterSpacing = 1.35.sp, fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(7.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ToolAction(LucideIcons.ArrowLeftToLine, "Previous cut", Modifier.weight(1f), enabled = length > 0) { vm.jumpCut(false) }
                ToolAction(LucideIcons.ArrowRightToLine, "Next cut", Modifier.weight(1f), enabled = length > 0) { vm.jumpCut(true) }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ToolAction(LucideIcons.ArrowLeftRight, "Trim start", Modifier.weight(1f), enabled = target?.let { trimToFrame(it.startUs, it.durationUs, cutAt, true) } != null) {
                    target?.let { vm.editAtPlayhead(it, head = true) }
                }
                ToolAction(LucideIcons.ArrowLeftRight, "Trim end", Modifier.weight(1f), enabled = target?.let { trimToFrame(it.startUs, it.durationUs, cutAt, false) } != null) {
                    target?.let { vm.editAtPlayhead(it, head = false) }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("Trim the selected clip to the playhead. Main-track trims close the gap.", style = Type.Small)

            Spacer(Modifier.height(17.dp))
            Text("FRAMING GUIDES", style = Type.Tiny.copy(color = Palette.Accent, letterSpacing = 1.35.sp, fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(7.dp))
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                GuideMode.entries.forEach { mode ->
                    val on = mode == vm.guides
                    val shape = RoundedCornerShape(9.dp)
                    Box(
                        Modifier.weight(1f).heightIn(min = 44.dp).clip(shape).background(if (on) Palette.Accent.copy(alpha = .13f) else Palette.Card)
                            .border(1.dp, if (on) Palette.Accent.copy(alpha = .55f) else Palette.Divider, shape)
                            .selectable(selected = on, role = Role.RadioButton, onClick = { vm.guides = mode }).padding(5.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(mode.label, style = Type.Small.copy(color = if (on) Palette.Accent else Palette.Text)) }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("Preview only. Safe zones are a general guide, not a platform template.", style = Type.Small)

            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("TIMELINE MARKERS", style = Type.Tiny.copy(color = Palette.Accent, letterSpacing = 1.35.sp, fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
                ToolAction(LucideIcons.Plus, "Add marker", enabled = length > 0 && markers.size < MAX_STUDIO_MARKERS && markers.none { it.atUs == markerAt }) { vm.addStudioMarker() }
            }
            Spacer(Modifier.height(5.dp))
            if (markers.isEmpty()) Text("Mark a beat, cut, or chapter. Clip edges snap to your markers.", style = Type.Small)
            markers.forEach { marker ->
                val inRange = length > 0L && marker.atUs < length
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable(enabled = inRange, role = Role.Button) { vm.jumpTo(marker.atUs) }
                            .padding(start = 4.dp, end = 3.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Glyph(LucideIcons.Flag, if (inRange) Palette.Marker else Palette.Disabled, size = 15.dp)
                        Column(Modifier.weight(1f)) {
                            Text(marker.name, style = Type.BodyStrong, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(vm.frameGrid.display(marker.atUs) + if (inRange) "" else " · Outside cut", style = Type.Timecode.copy(fontSize = 10.sp, color = Palette.TextSecondary))
                        }
                    }
                    StudioIconButton(LucideIcons.Pencil, "Rename ${marker.name}") { renaming = marker }
                    StudioIconButton(LucideIcons.Trash2, "Remove ${marker.name}") { vm.removeStudioMarker(marker.atUs) }
                }
            }
        }
    }
    renaming?.let { marker ->
        var value by remember(marker) { mutableStateOf(marker.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename marker") },
            text = { OutlinedTextField(value, { value = it.take(MAX_MARKER_NAME) }, singleLine = true, label = { Text("Marker name") }) },
            confirmButton = { TextButton(enabled = value.isNotBlank(), onClick = { vm.renameStudioMarker(marker.atUs, value); renaming = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }
}

@Composable
internal fun BrandBumperPanel(vm: EditorViewModel) {
    PanelFrame("MaginCut logo reveal", vm, tall = true, titleOnTop = true) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(Color(0xFF152823)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StudioMark(Modifier.size(52.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Studio reveal", style = Type.Title.copy(fontFamily = StudioDisplay, fontWeight = FontWeight.Bold))
                    Text("2.6 seconds · Silent · No download", style = Type.Small)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("An optional animated clip, not a watermark. Trim, move, or remove it like any other video.", style = Type.Small)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ToolAction(LucideIcons.ArrowLeftToLine, "Add as intro", Modifier.weight(1f), enabled = vm.busy == null && vm.session != null) { vm.insertBrandBumper(intro = true) }
                ToolAction(LucideIcons.ArrowRightToLine, "Add as outro", Modifier.weight(1f), enabled = vm.busy == null && vm.session != null, primary = true) { vm.insertBrandBumper(intro = false) }
            }
        }
    }
}
