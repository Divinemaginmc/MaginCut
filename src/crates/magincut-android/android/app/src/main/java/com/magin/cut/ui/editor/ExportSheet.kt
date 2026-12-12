package com.magin.cut.ui.editor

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.magin.cut.core.exportSize
import com.magin.cut.core.suggestedBitrateKbps
import com.magin.cut.ui.Glyph
import com.magin.cut.ui.LucideIcons
import com.magin.cut.ui.Palette
import com.magin.cut.ui.StudioButton
import com.magin.cut.ui.StudioCard
import com.magin.cut.ui.StudioChoices
import com.magin.cut.ui.StudioControl
import com.magin.cut.ui.StudioDragHandle
import com.magin.cut.ui.StudioGutter
import com.magin.cut.ui.StudioIconButton
import com.magin.cut.ui.StudioKicker
import com.magin.cut.ui.StudioSheet
import com.magin.cut.ui.Type
import java.text.NumberFormat
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val Resolutions = listOf(480, 720, 1080, 1440, 2160)
private val ResolutionLabels = listOf("480p", "720p", "1080p", "2K", "4K")
private val GifSizes = listOf(240, 320, 480)
private val GifRates = listOf(8, 10, 15)

private enum class OutputFormat(val label: String, val extension: String, val action: String) {
    Video("Video", "MP4", "Export video"), Gif("Loop", "GIF", "Export GIF"), Photo("Photo", "JPEG", "Save frame"),
}

/** The short edge an export uses, defaulting to the project's canvas up to 4K. */
internal fun exportResolutionOf(vm: EditorViewModel): Int {
    val t = vm.timeline
    val short = t?.let { min(it.width.toInt(), it.height.toInt()) } ?: 1080
    return vm.exportResolution ?: Resolutions.lastOrNull { it <= max(short, 480) } ?: 1080
}

internal fun exportKbps(vm: EditorViewModel, width: Int, height: Int): Int =
    vm.exportMbps?.let { it * 1000 } ?: suggestedBitrateKbps(width.toUInt(), height.toUInt(), supportedExportFps(vm.exportFps).toUInt()).toInt()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportSheet(vm: EditorViewModel, onExport: () -> Unit) {
    val timeline = vm.timeline ?: return
    val format = when {
        vm.exportPhoto -> OutputFormat.Photo
        vm.exportGif -> OutputFormat.Gif
        else -> OutputFormat.Video
    }
    val resolution = exportResolutionOf(vm)
    val dimensions = remember(timeline.width, timeline.height, resolution) {
        exportSize(timeline.width, timeline.height, resolution.toUInt())
    }
    val fps = supportedExportFps(vm.exportFps)
    val autoKbps = remember(dimensions, fps) { suggestedBitrateKbps(dimensions[0], dimensions[1], fps.toUInt()).toInt() }
    val autoMbps = (autoKbps / 1000.0).roundToInt().coerceAtLeast(1)
    val estimatedMb = estimatedVideoMb(vm.exportMbps?.let { it * 1000 } ?: autoKbps, timeline.durationUs)
    val mbLabel = remember(estimatedMb) {
        NumberFormat.getNumberInstance().apply { maximumFractionDigits = if (estimatedMb < 10.0) 1 else 0 }.format(estimatedMb)
    }
    var advanced by rememberSaveable { mutableStateOf(vm.exportMbps != null) }
    fun dismiss() { vm.exportSheet = false }

    ModalBottomSheet(
        onDismissRequest = ::dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = StudioSheet,
        containerColor = Palette.Panel,
        contentColor = Palette.Text,
        dragHandle = { StudioDragHandle() },
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = 625.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(start = StudioGutter, end = 10.dp, top = 4.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    StudioKicker("FINISH YOUR CUT", color = Palette.Accent)
                    Text("Export", style = Type.Display)
                }
                StudioIconButton(LucideIcons.X, "Close export settings", onClick = ::dismiss)
            }
            Column(
                Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .padding(start = StudioGutter, end = StudioGutter, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(13.dp),
            ) {
                FormatTiles(format) { choice ->
                    vm.exportPhoto = choice == OutputFormat.Photo
                    vm.exportGif = choice == OutputFormat.Gif
                }
                when (format) {
                    OutputFormat.Gif -> {
                        ExportChoices("Size", "Short edge", GifSizes.map { "${it}px" }, GifSizes.indexOf(vm.gifSize)) { vm.gifSize = GifSizes[it] }
                        ExportChoices("Frame rate", "Frames per second", GifRates.map(Int::toString), GifRates.indexOf(vm.gifFps)) { vm.gifFps = GifRates[it] }
                    }
                    OutputFormat.Video, OutputFormat.Photo -> {
                        ExportChoices("Size", "${dimensions[0]} × ${dimensions[1]}", ResolutionLabels, Resolutions.indexOf(resolution)) { vm.exportResolution = Resolutions[it] }
                    }
                }
                if (format == OutputFormat.Video) {
                    ExportChoices("Frame rate", "Frames per second", VideoExportFrameRates.map(Int::toString), VideoExportFrameRates.indexOf(fps)) {
                        vm.exportFps = VideoExportFrameRates[it]
                    }
                    Column(Modifier.fillMaxWidth().clip(StudioCard).background(Palette.Chrome).border(1.dp, Palette.Divider, StudioCard)) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 49.dp).semantics { stateDescription = if (advanced) "Expanded" else "Collapsed" }
                                .clickable(role = Role.Button) { advanced = !advanced }
                                .padding(horizontal = 11.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Glyph(LucideIcons.SlidersHorizontal, Palette.TextSecondary, size = 17.dp)
                            Text("Bitrate", style = Type.BodyStrong, modifier = Modifier.weight(1f))
                            Text(vm.exportMbps?.let { "$it Mbps" } ?: "Auto · $autoMbps Mbps", style = Type.Small.copy(color = Palette.Accent))
                            Glyph(if (advanced) LucideIcons.ChevronUp else LucideIcons.ChevronDown, Palette.TextSecondary, size = 15.dp)
                        }
                        if (advanced) {
                            Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp)) {
                                Slider(
                                    vm.exportMbps?.let(::mbpsToPosition) ?: mbpsToPosition(autoMbps),
                                    onValueChange = { vm.exportMbps = positionToMbps(it) },
                                    valueRange = 0f..BitrateStops.lastIndex.toFloat(),
                                    modifier = Modifier.semantics { stateDescription = "${vm.exportMbps ?: autoMbps} megabits per second" },
                                )
                                StudioButton(
                                    "Reset to auto", Modifier.align(Alignment.End), primary = false, height = 48.dp, enabled = vm.exportMbps != null,
                                ) { vm.exportMbps = null }
                            }
                        }
                    }
                }
            }
            Column(Modifier.fillMaxWidth().background(Palette.Chrome)) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Divider))
                Column(Modifier.fillMaxWidth().padding(start = StudioGutter, end = StudioGutter, top = 10.dp, bottom = 10.dp)) {
                    val line = when (format) {
                        OutputFormat.Video -> "Approx. $mbLabel MB · Movies/MaginCut"
                        OutputFormat.Gif -> "Silent loop · Pictures/MaginCut"
                        OutputFormat.Photo -> "Current frame · Pictures/MaginCut"
                    }
                    Text(line, style = Type.Small, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    StudioButton(format.action, Modifier.fillMaxWidth(), icon = LucideIcons.Download) {
                        dismiss()
                        onExport()
                    }
                }
            }
        }
    }
}

@Composable
private fun FormatTiles(selected: OutputFormat, onSelect: (OutputFormat) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        OutputFormat.entries.forEach { format ->
            val active = selected == format
            val tint = if (active) Palette.Accent else Palette.TextSecondary
            Column(
                Modifier.weight(1f).heightIn(min = 76.dp).clip(StudioCard).background(if (active) Palette.AccentSoft else Palette.Chrome)
                    .border(1.dp, if (active) Palette.Accent.copy(alpha = .64f) else Palette.Divider, StudioCard)
                    .selectable(selected = active, role = Role.RadioButton, onClick = { onSelect(format) })
                    .padding(horizontal = 5.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Glyph(when (format) {
                    OutputFormat.Video -> LucideIcons.Film
                    OutputFormat.Gif -> LucideIcons.Repeat
                    OutputFormat.Photo -> LucideIcons.Image
                }, tint, size = 18.dp)
                Spacer(Modifier.height(4.dp))
                Text(format.label, style = Type.BodyStrong.copy(color = if (active) Palette.Accent else Palette.Text, fontWeight = FontWeight.SemiBold), textAlign = TextAlign.Center)
                Text(format.extension, style = Type.Timecode.copy(color = tint, fontSize = 10.sp))
            }
        }
    }
}

@Composable
private fun ExportChoices(title: String, detail: String, values: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = Type.BodyStrong, modifier = Modifier.weight(1f))
            Text(detail, style = Type.Small, textAlign = TextAlign.End, modifier = Modifier.weight(1f, fill = false))
        }
        StudioChoices(values, selected, onSelect = onSelect)
    }
}
