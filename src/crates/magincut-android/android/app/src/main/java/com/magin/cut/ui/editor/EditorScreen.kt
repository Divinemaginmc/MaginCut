package com.magin.cut.ui.editor

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.text.drawText
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.magin.cut.core.Motion
import com.magin.cut.engine.Media
import com.magin.cut.engine.Threads
import com.magin.cut.engine.clock
import com.magin.cut.engine.intoBitmap
import com.magin.cut.ui.Glyph
import com.magin.cut.ui.LucideIcons
import com.magin.cut.ui.Palette
import com.magin.cut.ui.StudioButton
import com.magin.cut.ui.StudioControl
import com.magin.cut.ui.StudioIconButton
import com.magin.cut.ui.StudioKicker
import com.magin.cut.ui.Type
import com.magin.cut.ui.common.MediaKinds
import com.magin.cut.ui.common.MediaPick
import com.magin.cut.ui.common.Toast
import com.magin.cut.ui.editor.panels.PanelHost
import com.magin.cut.ui.export.ExportScreen
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun EditorScreen(path: String, incoming: List<Uri>, then: String? = null, close: () -> Unit) {
    val app = LocalContext.current.applicationContext as Application
    // An editor route owns exactly one engine session. Returning to the same draft later opens it
    // again, instead of reusing a stopped player or keeping every draft's native buffers alive.
    val owner = remember(path) {
        object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
    }
    val vm: EditorViewModel = viewModel(viewModelStoreOwner = owner, factory = EditorViewModel.Factory(app, path))
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    val scope = rememberCoroutineScope()
    var exporting by remember(path) { mutableStateOf(false) }
    var leaving by remember(path) { mutableStateOf(false) }
    var tracksFocused by rememberSaveable(path) { mutableStateOf(false) }
    LaunchedEffect(vm) { vm.open(incoming, then) }
    // the picker marks what this project holds already
    androidx.compose.runtime.DisposableEffect(path) {
        com.magin.cut.ui.common.MediaPick.project = path
        onDispose { com.magin.cut.ui.common.MediaPick.project = null }
    }
    // a project gets its cover as soon as it has a picture, in case the app is not left cleanly
    val hasMedia = (vm.timeline?.durationUs ?: 0L) > 0L
    LaunchedEffect(hasMedia) {
        if (hasMedia && !java.io.File(vm.path, "cover.jpg").exists()) saveCover(vm)
    }

    // Saved, cover and all, whenever the app goes to the background: it may not come back.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                vm.stop()
                scope.launch {
                    saveCover(vm)
                    vm.saveNow()
                }
            }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }

    fun leave() {
        if (leaving || vm.busy != null) return
        leaving = true
        scope.launch {
            vm.stop()
            if (vm.close()) {
                saveCover(vm)
                close()
            } else {
                leaving = false
            }
        }
    }

    fun export() {
        vm.stop()
        if ((vm.timeline?.durationUs ?: 0L) <= 0L) vm.message = "Add media first" else exporting = true
    }

    fun importMedia() {
        MediaPick.open(MediaKinds.BOTH, multiple = true, onCancel = {}) { vm.addToMain(it) }
    }

    BackHandler {
        when {
            exporting -> Unit // ExportScreen owns cancel and gallery-save behavior.
            vm.busy != null -> Unit
            vm.editingCover -> vm.editingCover = false
            vm.fullscreen -> vm.fullscreen = false
            vm.panel != null -> vm.panel = null
            vm.selected != null -> vm.select(null)
            vm.dock.size > 1 -> vm.dock = vm.dock.dropLast(1)
            else -> leave()
        }
    }

    // The player's clock, once a frame, while playing.
    LaunchedEffect(vm.playing) {
        if (!vm.playing) return@LaunchedEffect
        withContext(AndroidUiDispatcher.Main) {
            while (isActive && vm.playing) {
                androidx.compose.runtime.withFrameNanos { }
                vm.tick()
            }
        }
    }

    // how far above the screen's foot the preview ends: a notice shows just above it, as the reference's do
    var belowPreview by remember { mutableStateOf(0f) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    Box(Modifier.fillMaxSize().background(Palette.EditorTop)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            TopBar(vm = vm, onClose = ::leave, onExport = {
                vm.stop()
                if (hasMedia) { vm.panel = null; vm.exportSheet = true } else vm.message = "Add media first"
            })
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val free = (maxHeight - EditorMetrics.PlayBarHeight).coerceAtLeast(0.dp)
                val timelineHeight = timelinePaneHeight(free.value, tracksFocused).dp
                vm.timelineHeight = timelineHeight
                vm.areaHeight = maxHeight
                Column(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { at ->
                            val root = at.findRootCoordinates().size.height
                            belowPreview = root - at.boundsInRoot().bottom
                        },
                    ) {
                        MonitorBar(vm)
                        Box(Modifier.fillMaxWidth().weight(1f)) {
                            // Do not render the same frame twice under the full-screen player.
                            if (!vm.fullscreen) Preview(vm, Modifier.fillMaxSize(), onImport = ::importMedia, onRetry = { vm.open(incoming, then) })
                        }
                    }
                    PlayBar(vm)
                    Column(Modifier.fillMaxWidth().height(timelineHeight).background(Palette.Timeline)) {
                        TimelineHeader(vm, tracksFocused, onFocus = { tracksFocused = !tracksFocused }, onImport = ::importMedia)
                        Timeline(vm, Modifier.fillMaxWidth().weight(1f))
                    }
                }
            }
            Box(Modifier.fillMaxWidth().background(Palette.Chrome).navigationBarsPadding()) { Dock(vm) }
        }
        PanelHost(vm)
        if (vm.recording && vm.prompter.isNotBlank()) Teleprompter(vm.prompter)
        if (vm.toolSearch) ToolSearch(vm) { vm.toolSearch = false }
        if (vm.fullscreen) FullscreenPreview(vm)
        if (vm.exportSheet) ExportSheet(vm, onExport = ::export)
        if (vm.editingCover) CoverEditor(vm, onClose = { vm.editingCover = false })
        (if (leaving) "Saving project" else vm.busy)?.let { Busy(it) }
        if (exporting) {
            ExportScreen(vm, onClose = { exporting = false }, onHome = { exporting = false; leave() })
        }
        Toast(vm.message, bottom = with(density) { belowPreview.toDp() } + 28.dp) { vm.message = null }
    }
}

/** Sizes shared by the editor's parts. */
object EditorMetrics {
    val TopBarHeight = 59.dp
    val PlayBarHeight = 52.dp
    val TimelineHeight = 216.dp
    @Composable
    internal fun dockHeight() = maxOf(70.dp, 48.dp + with(LocalDensity.current) { 22.sp.toDp() })
}

@Composable
private fun TopBar(vm: EditorViewModel, onClose: () -> Unit, onExport: () -> Unit) {
    val view = vm.timeline
    Row(
        Modifier.fillMaxWidth().heightIn(min = EditorMetrics.TopBarHeight).background(Palette.Chrome).padding(start = 4.dp, end = 10.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        StudioIconButton(LucideIcons.ChevronLeft, "Close project", size = 48.dp, onClick = onClose)
        Column(Modifier.weight(1f)) {
            StudioKicker("PROJECT", color = Palette.Accent)
            Text(view?.name?.ifBlank { "Untitled project" } ?: "Opening…", style = Type.Display.copy(fontSize = 17.sp, lineHeight = 21.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        StudioIconButton(LucideIcons.Search, "Find a tool", size = 48.dp, enabled = view != null) { vm.stop(); vm.toolSearch = true }
        StudioButton("Export", icon = LucideIcons.Upload, enabled = (view?.durationUs ?: 0L) > 0L, height = 48.dp, onClick = onExport)
    }
}

/** Framing and time readouts live with the picture, so the timeline ruler can show edits. */
@Composable
private fun MonitorBar(vm: EditorViewModel) {
    val view = vm.timeline
    val received = (view?.durationUs ?: 0L) > 0L
    Row(
        Modifier.fillMaxWidth().height(40.dp).padding(start = 12.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (view != null) {
            Row(
                Modifier.height(33.dp).clip(StudioControl).background(Palette.Card)
                    .border(1.dp, Palette.Divider, StudioControl).clickable(role = Role.Button) { vm.stop(); vm.panel = Panel.Ratio }
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Glyph(LucideIcons.Ratio, Palette.TextSecondary, size = 15.dp, description = "Canvas aspect ratio")
                val ratio = remember(view.width, view.height) { canvasAspect(view.width.toInt(), view.height.toInt()) }
                Text(ratio, style = Type.Small.copy(color = Palette.Text), maxLines = 1)
                Glyph(LucideIcons.ChevronDown, Palette.TextTertiary, size = 12.dp)
            }
        } else {
            StudioKicker("PREVIEW")
        }
        Spacer(Modifier.weight(1f))
        if (received) {
            Box(Modifier.size(5.dp).background(if (vm.playing) Palette.Accent else Palette.TextTertiary, CircleShape))
            Text(vm.frameGrid.display(vm.playhead), style = Type.Timecode.copy(color = Palette.Accent), maxLines = 1)
            Text("/ " + clock(view?.durationUs ?: 0L), style = Type.Timecode.copy(color = Palette.TextTertiary, fontSize = 11.sp), maxLines = 1)
        }
    }
}

private fun canvasAspect(width: Int, height: Int): String {
    if (width <= 0 || height <= 0) return "Canvas"
    val common = listOf(9 to 16, 16 to 9, 1 to 1, 4 to 5, 5 to 4, 4 to 3, 3 to 4, 21 to 9, 2 to 1, 1 to 2)
    val ratio = width.toDouble() / height
    return common.firstOrNull { kotlin.math.abs(ratio - it.first.toDouble() / it.second) < .003 }
        ?.let { "${it.first}:${it.second}" } ?: "Canvas"
}

@Composable
private fun TimelineHeader(vm: EditorViewModel, tracksFocused: Boolean, onFocus: () -> Unit, onImport: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Divider))
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 12.dp, end = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph(LucideIcons.Layers, Palette.TextTertiary, size = 15.dp)
            Spacer(Modifier.width(7.dp))
            Column(Modifier.weight(1f)) {
                Text("Timeline", style = Type.BodyStrong, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val clip = vm.selectedClip
                if (clip != null) Text(clip.name.ifBlank { "Selected clip" }, style = Type.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val duration = vm.timeline?.durationUs ?: 0L
            val at = vm.frameGrid.nearest(vm.playhead, duration)
            val markers = vm.studioMarkers
            StudioIconButton(LucideIcons.Plus, "Add media to timeline", size = 46.dp, enabled = vm.timeline != null, onClick = onImport)
            StudioIconButton(LucideIcons.Flag, "Add marker at playhead", size = 46.dp, enabled = duration > 0L && markers.size < MAX_STUDIO_MARKERS && markers.none { it.atUs == at }) {
                vm.stop()
                vm.addStudioMarker()
            }
            StudioIconButton(LucideIcons.Crosshair, "Precision tools: trim, guides and markers", size = 46.dp, enabled = vm.timeline != null, accent = vm.guides != GuideMode.Off) {
                vm.stop()
                vm.panel = Panel.Precision
            }
            StudioIconButton(
                LucideIcons.PanelBottom, if (tracksFocused) "Restore preview space" else "Expand timeline tracks",
                size = 46.dp, accent = tracksFocused, enabled = duration > 0L, onClick = onFocus,
            )
        }
    }
}

/**
 * The composited frame at the playhead. While paused, every playhead or edit change asks for a new
 * frame (the newest wins); while playing, each frame of the timeline is drawn once, when the display reaches it.
 */
@Composable
fun Preview(vm: EditorViewModel, modifier: Modifier, onImport: (() -> Unit)? = null, onRetry: (() -> Unit)? = null) {
    val matte = remember { Brush.radialGradient(listOf(Palette.Card, Palette.EditorTop)) }
    BoxWithConstraints(modifier.background(matte), contentAlignment = Alignment.Center) {
        val t = vm.timeline
        if (t == null) {
            val error = vm.openError
            if (error != null) {
                EditorPlaceholder("Could not open this project", error, if (onRetry != null) "Try again" else null, onRetry)
            } else {
                CircularProgressIndicator(color = Palette.Accent, modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
            }
            return@BoxWithConstraints
        }
        val density = LocalDensity.current
        val gutter = if (vm.fullscreen) 0.dp else 9.dp
        val boxW = with(density) { (maxWidth - gutter * 2).toPx() }.coerceAtLeast(1f)
        val boxH = with(density) { (maxHeight - gutter * 2).toPx() }.coerceAtLeast(1f)
        val empty = t.rows.all { it.clips.isEmpty() }
        if (empty) {
            EditorPlaceholder("Ready for footage", "Bring in a video or photo to start your cut.", if (onImport != null) "Import media" else null, onImport)
            return@BoxWithConstraints
        }
        val aspect = t.width.toFloat() / t.height.toFloat().coerceAtLeast(1f)
        val (shownW, shownH) = if (boxW / boxH > aspect) (boxH * aspect) to boxH else boxW to (boxW / aspect)
        // the frame the engine draws: the shown size, at most 1080 on its short side
        val cap = min(1f, 1080f / min(shownW, shownH).coerceAtLeast(1f))
        val frameW = ((shownW * cap).roundToInt() / 2 * 2).coerceAtLeast(2)
        val frameH = ((shownH * cap).roundToInt() / 2 * 2).coerceAtLeast(2)
        val image = rememberFrames(vm, frameW, frameH)
        Box(
            Modifier
                .size(with(density) { shownW.toDp() }, with(density) { shownH.toDp() })
                .clip(RoundedCornerShape(if (vm.fullscreen) 0.dp else 8.dp))
                .background(Color.Black)
                .then(if (vm.fullscreen) Modifier else Modifier.border(1.dp, Color.White.copy(alpha = .15f), RoundedCornerShape(8.dp))),
        ) {
            image?.let { Image(it, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize()) }
            CompositionGuides(vm.guides, Modifier.fillMaxSize())
            // while drawing, the finger draws on the frame instead of moving what is on it
            // the eyedropper's tap goes to the picture, not into a stroke
            if (vm.panel == Panel.Draw && vm.pickColor == null) {
                com.magin.cut.ui.editor.panels.DrawSurface(Modifier.fillMaxSize())
            } else if (vm.panel == Panel.Tracking || vm.panel == Panel.CameraTracking) {
                com.magin.cut.ui.editor.panels.TrackSurface(Modifier.fillMaxSize())
            } else if (vm.panel == Panel.Chroma && com.magin.cut.ui.editor.panels.ChromaPick.at != null) {
                com.magin.cut.ui.editor.panels.ChromaSurface(vm, Modifier.fillMaxSize())
            } else if (vm.panel == Panel.Mask) {
                com.magin.cut.ui.editor.panels.MaskSurface(vm, Modifier.fillMaxSize())
            } else if (vm.panel == Panel.CustomCutout) {
                com.magin.cut.ui.editor.panels.CutoutSurface(vm, Modifier.fillMaxSize())
            } else if (!vm.fullscreen) {
                PreviewOverlay(vm, Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun EditorPlaceholder(title: String, message: String, action: String?, onAction: (() -> Unit)?) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
        val roomy = maxHeight >= 164.dp
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (roomy) Box(Modifier.size(40.dp).clip(StudioControl).background(Palette.AccentSoft), contentAlignment = Alignment.Center) {
                Glyph(LucideIcons.Clapperboard, Palette.Accent, size = 22.dp)
            }
            Text(title, style = Type.Display.copy(fontSize = 22.sp, lineHeight = 24.sp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            if (roomy) Text(message, style = Type.Small, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (onAction != null && action != null) StudioButton(action, icon = LucideIcons.Plus, height = 45.dp, onClick = onAction)
        }
    }
}

/** How long the playhead rests after a scrub before the monitor shows the exact frame, milliseconds. */
private const val SCRUB_REST_MS = 150L

/** Counts the frames a drag of the playhead gets and how long each took, logged when it rests, as playback logs its rate. */
private class ScrubMeter {
    private var frames = 0
    private var busy = 0L
    private var first = 0L
    private var last = 0L
    fun add(started: Long) {
        val now = System.nanoTime()
        if (frames == 0) first = started
        frames++
        busy += now - started
        last = now
    }
    fun rest(width: Int, height: Int) {
        if (frames == 0) return
        val span = (last - first).coerceAtLeast(1L)
        android.util.Log.d("MaginCut", "scrub %d frames, %.1f fps, %.1f ms a frame at %dx%d".format(frames, frames * 1e9 / span, busy / 1e6 / frames, width, height))
        frames = 0
        busy = 0L
    }
}

/**
 * Three bitmaps the engine draws into in turn: the one on screen, the one made ahead of it while playing, and one
 * more, so the one on screen is never written mid-frame.
 */
private class FrameBuffers {
    private val bitmaps = arrayOfNulls<Bitmap>(3)
    private var next = 0
    fun take(): Bitmap? = bitmaps[next]
    fun put(b: Bitmap) {
        bitmaps[next] = b
        next = (next + 1) % bitmaps.size
    }
}

@Composable
private fun rememberFrames(vm: EditorViewModel, width: Int, height: Int): ImageBitmap? {
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    val buffers = remember { FrameBuffers() }
    val meter = remember { ScrubMeter() }
    val session = vm.session
    val revision = vm.timeline?.revision
    LaunchedEffect(session, revision, width, height, vm.playing) {
        val s = session ?: return@LaunchedEffect
        if (vm.playing) {
            // which frame of the timeline an instant falls in, and the instant a frame is made for: a quarter of the way
            // in, as the engine takes the frame nearest the time it is asked for, and the middle was a tie that
            // rounding settled both ways, so one frame in three came back as the one before it
            val grid = vm.frameGrid
            val lastUs = ((vm.timeline?.durationUs ?: 0L) - 1L).coerceAtLeast(0L)
            val lastFrame = grid.indexAt(lastUs)
            fun sampleTime(frame: Long): Long {
                val start = grid.timeOf(frame)
                return (start + (grid.timeOf(frame + 1L) - start) / 4L).coerceAtMost(lastUs)
            }
            suspend fun make(frame: Long): Bitmap? {
                val pic = withContext(Threads.preview) {
                    runCatching { s.frame(sampleTime(frame), width.toUInt(), height.toUInt(), Motion.PLAYING) }.getOrNull()
                } ?: return null
                val b = pic.intoBitmap(buffers.take()) ?: return null
                buffers.put(b)
                return b
            }
            var shown = -1L
            var ready: Bitmap? = null
            var readyFrame = -1L
            var frames = 0
            var skipped = 0L
            var since = System.nanoTime()
            withContext(AndroidUiDispatcher.Main) {
                while (isActive && vm.playing) {
                    // each frame of the timeline is made once, while the one before it is on screen, and shown on the
                    // display frame the playhead reaches it; one the engine was too slow for is skipped, not caught up
                    // on, so the picture keeps time with the sound
                    androidx.compose.runtime.withFrameNanos { }
                    val frame = grid.indexAt(vm.playhead).coerceAtMost(lastFrame)
                    if (frame == shown) continue
                    if (shown >= 0 && frame > shown + 1) skipped += frame - shown - 1
                    val b = (if (frame == readyFrame) ready else null) ?: make(frame) ?: break
                    image = b.asImageBitmap()
                    shown = frame
                    frames++
                    val now = System.nanoTime()
                    if (now - since >= 2_000_000_000L) {
                        android.util.Log.d("MaginCut", "preview %.1f fps at %dx%d, %d frames skipped".format(frames * 1e9 / (now - since), width, height, skipped))
                        frames = 0
                        skipped = 0
                        since = now
                    }
                    readyFrame = frame + 1
                    ready = if (readyFrame <= lastFrame) make(readyFrame) else null
                }
            }
        } else {
            suspend fun show(at: Long, motion: Motion) {
                val started = System.nanoTime()
                val pic = withContext(Threads.preview) {
                    runCatching { s.frame(at, width.toUInt(), height.toUInt(), motion) }.getOrNull()
                } ?: return
                if (motion == Motion.SCRUBBING) meter.add(started)
                val b = pic.intoBitmap(buffers.take()) ?: return
                buffers.put(b)
                vm.lastFrame = b
                image = b.asImageBitmap()
            }
            var rest: Job? = null
            // every frame made is shown, and the next is made for wherever the playhead is by then:
            // a drag moves it faster than frames are made, and waiting for it to hold still showed few
            snapshotFlow { vm.playhead }.conflate().collect { playhead ->
                rest?.cancel()
                // the last frame, not the black just past it, at the very end
                val end = vm.timeline?.durationUs ?: 0L
                val at = if (end > 0 && playhead >= end) vm.frameGrid.lastFrame(end) else playhead
                if (SystemClock.uptimeMillis() - vm.scrubbedAt < SCRUB_REST_MS) {
                    // under a finger, the light scrub copy; once the playhead rests, the exact frame
                    show(at, Motion.SCRUBBING)
                    rest = launch {
                        delay(SCRUB_REST_MS)
                        meter.rest(width, height)
                        show(at, Motion.STILL)
                    }
                } else {
                    show(at, Motion.STILL)
                }
            }
        }
    }
    return image
}

@Composable
private fun PlayBar(vm: EditorViewModel) {
    val view = vm.timeline
    val duration = view?.durationUs ?: 0L
    val hasFrames = duration > 0L
    BoxWithConstraints(Modifier.fillMaxWidth().height(EditorMetrics.PlayBarHeight).background(Palette.Chrome).padding(horizontal = 4.dp)) {
        val keySize = ((maxWidth - 6.dp) / 7).coerceIn(28.dp, 48.dp)
        Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StudioIconButton(LucideIcons.Undo2, "Undo", enabled = view?.canUndo == true, size = keySize) { vm.stop(); vm.step(back = true) }
                StudioIconButton(LucideIcons.Redo2, "Redo", enabled = view?.canRedo == true, size = keySize) { vm.stop(); vm.step(back = false) }
            }
            Row(
                Modifier.clip(StudioControl).background(Palette.Card).border(1.dp, Palette.Divider, StudioControl),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StudioIconButton(LucideIcons.ArrowLeftToLine, "Previous frame", enabled = hasFrames && vm.playhead > 0L, size = keySize) { vm.stepFrame(false) }
                Box(
                    Modifier.size(keySize + 6.dp, keySize).clip(StudioControl).background(if (hasFrames) Palette.Accent else Palette.Card)
                        .clickable(enabled = hasFrames, role = Role.Button) { vm.togglePlay() },
                    contentAlignment = Alignment.Center,
                ) {
                    Glyph(if (vm.playing) LucideIcons.Pause else LucideIcons.Play, if (hasFrames) Palette.OnAccent else Palette.Disabled, size = 22.dp, description = if (vm.playing) "Pause" else "Play")
                }
                StudioIconButton(LucideIcons.ArrowRightToLine, "Next frame", enabled = hasFrames && vm.playhead < vm.frameGrid.lastFrame(duration), size = keySize) { vm.stepFrame(true) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val clip = vm.selectedClip
                if (clip == null) {
                    Box(
                        Modifier.size(keySize).clip(StudioControl)
                            .semantics { contentDescription = if (vm.linkageOn) "Clip linkage on" else "Clip linkage off" }
                            .clickable(enabled = view != null, role = Role.Button) { vm.toggleLinkage() },
                        contentAlignment = Alignment.Center,
                    ) { LinkageGlyph(vm.linkageOn) }
                } else if (clip.kind != "layer") {
                    val at = vm.playhead
                    val inside = at in clip.startUs..(clip.startUs + clip.durationUs)
                    val onKey = clip.keysUs.any { kotlin.math.abs(clip.startUs + it - at) <= 34_000 }
                    StudioIconButton(
                        if (onKey) LucideIcons.DiamondMinus else LucideIcons.DiamondPlus,
                        if (onKey) "Remove keyframe" else "Add keyframe", enabled = inside, accent = onKey, size = keySize,
                    ) { vm.stop(); vm.edit { toggleKeyframe(clip.id, at) } }
                } else {
                    Spacer(Modifier.width(keySize))
                }
                StudioIconButton(LucideIcons.Expand, "Full-screen preview", enabled = hasFrames, size = keySize) { vm.fullscreen = true }
            }
        }
    }
}

/**
 * The linkage switch's mark: a frame with a second, open one over its corner - what sits over a
 * clip, held to it - and ON or OFF in that corner.
 */
@Composable
private fun LinkageGlyph(on: Boolean) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val label = if (on) "ON" else "OFF"
    androidx.compose.foundation.Canvas(Modifier.size(26.dp)) {
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx())
        val tint = Palette.DockText
        val r = androidx.compose.ui.geometry.CornerRadius(2.5.dp.toPx())
        drawRoundRect(tint, Offset(1.dp.toPx(), 1.dp.toPx()), androidx.compose.ui.geometry.Size(12.dp.toPx(), 13.dp.toPx()), r, style = stroke)
        // the second frame: its left edge a bracket, open where the first one shows through
        val x0 = 9.dp.toPx()
        val y0 = 7.dp.toPx()
        val x1 = 23.dp.toPx()
        val y1 = 22.dp.toPx()
        val w = 1.6.dp.toPx()
        // the front frame hides the back one where they overlap
        drawRect(Palette.Chrome, Offset(x0 - w / 2, y0 - w / 2), androidx.compose.ui.geometry.Size(x1 - x0 + w, y1 - y0 + w))
        drawLine(tint, Offset(x0 + 3.dp.toPx(), y0), Offset(x1, y0), w)
        drawLine(tint, Offset(x1, y0), Offset(x1, y1 - 7.dp.toPx()), w)
        drawLine(tint, Offset(x0, y0 + 3.dp.toPx()), Offset(x0, y1), w)
        drawLine(tint, Offset(x0, y1), Offset(x0 + 3.dp.toPx(), y1), w)
        val text = measurer.measure(
            label,
            androidx.compose.ui.text.TextStyle(color = tint, fontSize = 7.5.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
        )
        drawText(text, topLeft = Offset(x1 - text.size.width + 1.dp.toPx(), y1 - text.size.height + 2.dp.toPx()))
    }
}

@Composable
private fun FullscreenPreview(vm: EditorViewModel) {
    Column(Modifier.fillMaxSize().background(Palette.Black).statusBarsPadding().navigationBarsPadding()) {
        Box(Modifier.weight(1f).fillMaxWidth()) { Preview(vm, Modifier.fillMaxSize()) }
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clickable { vm.togglePlay() }, contentAlignment = Alignment.Center) {
                Glyph(if (vm.playing) LucideIcons.Pause else LucideIcons.Play, Palette.Text, size = 26.dp)
            }
            Text(clock(vm.playhead), style = Type.Small.copy(color = Palette.Text))
            Box(Modifier.weight(1f).padding(horizontal = 12.dp)) { Scrubber(vm) }
            Text(clock(vm.timeline?.durationUs ?: 0), style = Type.Small)
            Box(Modifier.size(40.dp).clickable { vm.fullscreen = false }, contentAlignment = Alignment.Center) {
                Glyph(LucideIcons.Minimize, Palette.Text, size = 20.dp, description = "Exit full screen")
            }
        }
    }
}

/** The full-screen player's scrubber: a thin line, white as far as the playhead, and a ring there. */
@Composable
private fun Scrubber(vm: EditorViewModel) {
    val end = (vm.timeline?.durationUs ?: 0L).coerceAtLeast(1L)
    val fraction = (vm.playhead.toFloat() / end).coerceIn(0f, 1f)
    androidx.compose.foundation.Canvas(
        Modifier.fillMaxWidth().height(32.dp).pointerInput(end) {
            val r = 8.dp.toPx()
            fun at(x: Float) = ((x - r) / (size.width - 2 * r)).coerceIn(0f, 1f)
            awaitEachGesture {
                val down = awaitFirstDown()
                vm.scrub((at(down.position.x) * end).toLong())
                while (true) {
                    val e = awaitPointerEvent()
                    val c = e.changes.firstOrNull { it.id == down.id } ?: break
                    if (!c.pressed) break
                    vm.scrub((at(c.position.x) * end).toLong())
                    c.consume()
                }
            }
        },
    ) {
        val r = 8.dp.toPx()
        val cy = size.height / 2
        val x = r + (size.width - 2 * r) * fraction
        drawLine(Color(0xFF5A5A5A), Offset(r, cy), Offset(size.width - r, cy), 1.5.dp.toPx())
        drawLine(Color.White, Offset(r, cy), Offset(x, cy), 1.5.dp.toPx())
        drawCircle(Palette.Black, r - 1.dp.toPx(), Offset(x, cy))
        drawCircle(Color.White, r - 1.dp.toPx(), Offset(x, cy), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
    }
}

@Composable
private fun Busy(label: String) {
    Box(
        Modifier.fillMaxSize().background(Color(0x88000000)).clickable(enabled = true, onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.clip(RoundedCornerShape(12.dp)).background(Palette.Panel).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(color = Palette.Accent, modifier = Modifier.size(32.dp), strokeWidth = 2.5.dp)
            Spacer(Modifier.height(12.dp))
            Text(label, style = Type.Body)
        }
    }
}

/** The project's cover: its first frame, small, saved beside the document for the home screen. */
private suspend fun saveCover(vm: EditorViewModel) {
    // a picture from the album, chosen in the cover editor, is kept as it is
    if (vm.coverAt < 0) return
    val s = vm.session ?: return
    val t = vm.timeline ?: return
    if (t.durationUs <= 0) return
    withContext(Threads.preview) {
        runCatching {
            val w = 240
            val h = (w * t.height.toFloat() / t.width.toFloat()).roundToInt() / 2 * 2
            val at = vm.coverAt.coerceIn(0, (t.durationUs - 1).coerceAtLeast(0))
            val pic = s.frame(at, w.toUInt(), h.coerceAtLeast(2).toUInt(), Motion.STILL)
            pic.intoBitmap(null)?.let { Media.saveCover(vm.path, it) }
        }
    }
}

@Suppress("unused")
private fun Modifier.fullHeight() = this.fillMaxHeight()

/** The teleprompter: the script in a dark band over the top of the picture, rolling up slowly. */
@Composable
private fun Teleprompter(script: String) {
    val scroll = androidx.compose.foundation.rememberScrollState()
    LaunchedEffect(script) {
        // about four words a second, as people read aloud
        val words = script.split(Regex("\\s+")).size
        kotlinx.coroutines.delay(800)
        scroll.animateScrollTo(scroll.maxValue, androidx.compose.animation.core.tween(durationMillis = words * 250, easing = androidx.compose.animation.core.LinearEasing))
    }
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(top = EditorMetrics.TopBarHeight + 8.dp, start = 16.dp, end = 16.dp)) {
        Box(
            Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xCC000000))
                .verticalScroll(scroll, enabled = false).padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(script, style = Type.Title.copy(fontSize = 22.sp, lineHeight = 30.sp, color = Color.White))
        }
    }
}
