package com.magin.cut.ui.editor

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.magin.cut.core.ClipView
import com.magin.cut.core.MobileSession
import com.magin.cut.core.RowKind
import com.magin.cut.core.RowView
import com.magin.cut.core.TimelineView
import com.magin.cut.core.clearPlayback
import com.magin.cut.core.isPlaying
import com.magin.cut.core.pause
import com.magin.cut.core.play
import com.magin.cut.core.positionUs
import com.magin.cut.core.seek
import com.magin.cut.core.still
import com.magin.cut.engine.Media
import com.magin.cut.engine.Threads
import com.magin.cut.engine.toBitmap
import com.magin.cut.engine.userMessage
import com.magin.cut.ui.editor.panels.autoAdjustments
import com.magin.cut.ui.editor.panels.layCollage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Which tools the bottom bar shows. */
sealed interface DockLevel {
    /** Nothing selected: the top level. */
    data object Root : DockLevel
    /** A group of the top level opened (Audio, Text, Effects...). */
    data class Group(val id: String) : DockLevel
}

/** A tool panel over the timeline. */
sealed interface Panel {
    /** Normal speed, or the speed curves. */
    data class Speed(val curve: Boolean = false) : Panel
    data object Volume : Panel
    data object Opacity : Panel
    data object Ratio : Panel
    /** The canvas background: 0 colour, 1 picture, 2 blur. */
    data class Background(val tab: Int = 0) : Panel
    data class Packages(val kind: String, val target: Target) : Panel
    data object Adjust : Panel
    /** The text panel on [clipId] (a new title when null), opening on tab [tab] (3, Styles, by default). */
    data class Text(val clipId: String?, val tab: Int = 3) : Panel
    data class Transition(val clipId: String) : Panel
    data object Fade : Panel
    data object Animation : Panel
    data object Crop : Panel
    data object Stickers : Panel
    data object Voiceover : Panel
    data object SoundFx : Panel
    data object Transcript : Panel
    data object Draw : Panel
    data object Tracking : Panel
    data object Enhance : Panel
    data object Quality : Panel
    data object Captions : Panel
    data class Speech(val clipId: String?) : Panel
    data object RemoveBg : Panel
    data object Chroma : Panel
    data object Blend : Panel
    data object Mask : Panel
    data object Basic : Panel
    data object Sounds : Panel
    data object CameraTracking : Panel
    data object MotionBlur : Panel
    data object BodyEffects : Panel
    data object IsolateVoice : Panel
    data object AutoReframe : Panel
    data object Retouch : Panel
    data object CustomCutout : Panel
    data object ShapeStyle : Panel
    data object CaptionTemplates : Panel
    data object Collage : Panel
    data object Relight : Panel
    data object Lyrics : Panel
    data object Graphs : Panel
    data object Layer : Panel
    /** What an effect on the timeline treats: the main track alone, or every picture. */
    data object EffectObject : Panel
    /** An effect's own settings on the timeline. */
    data object LayerAdjust : Panel
    /** A script typed in, a caption a line, read aloud or not. */
    data object EnterCaptions : Panel
    data object BatchEdit : Panel
    data object Beats : Panel
    data object Stabilize : Panel
    data object Precision : Panel
    data object BrandBumper : Panel

    /** What a package picker applies to. */
    enum class Target { Clip, Layer }
}

/** Where the timeline keeps beat marks, by media id. */
private const val BEATS = "maginCutBeats"

/** The app's settings file, and the linkage switch in it. */
private const val SETTINGS = "magincut-settings"
private const val LINKAGE_KEY = "linkage"

/** Where the timeline keeps its linkage note (the bridge's `LINKAGE`). */
private const val LINKAGE_EXTRA = "maginCutLinkage"

/** The file in a project's folder that marks it a photo project. */
const val PHOTO_MARK = "photo.txt"

class EditorViewModel(app: Application, val path: String) : AndroidViewModel(app) {
    var session: MobileSession? by mutableStateOf(null)
        private set
    var timeline: TimelineView? by mutableStateOf(null)
        private set
    /** The time under the playhead, in microseconds. */
    var playhead by mutableLongStateOf(0L)
    var playing by mutableStateOf(false)
        private set
    var selected: String? by mutableStateOf(null)
    var dock: List<DockLevel> by mutableStateOf(listOf(DockLevel.Root))
    /** The second level a selected clip's tool opened in the bottom bar ("speed", "transform"), or none. */
    var clipLevel: String? by mutableStateOf(null)

    /**
     * Linkage: what sits over a main clip follows it along the main track. The switch is the same for
     * every project and kept on the phone; the engine is told at once.
     */
    var linkageOn by mutableStateOf(
        app.getSharedPreferences(SETTINGS, android.content.Context.MODE_PRIVATE).getBoolean(LINKAGE_KEY, true)
            .also { runCatching { com.magin.cut.core.setLinkage(it) } },
    )
        private set

    fun toggleLinkage() {
        val on = !linkageOn
        linkageOn = on
        getApplication<Application>().getSharedPreferences(SETTINGS, android.content.Context.MODE_PRIVATE).edit().putBoolean(LINKAGE_KEY, on).apply()
        runCatching { com.magin.cut.core.setLinkage(on) }
        message = if (on) "Elements follow the main track" else "Elements stay where they are"
    }
    var panel: Panel? by mutableStateOf(null)
    var message: String? by mutableStateOf(null)
    /** A long operation in progress, shown over the editor ("Importing"). */
    var busy: String? by mutableStateOf(null)
    var fullscreen by mutableStateOf(false)
    /** The cover editor is open. */
    var editingCover by mutableStateOf(false)
    /** The time the cover was chosen at (the first frame until one is), kept beside the project. */
    var coverAt by mutableLongStateOf(
        runCatching { java.io.File(path, "cover-time.txt").readText().trim().toLong() }.getOrDefault(0L),
    )
    /** How tall the timeline is drawn: panels cover it and the bottom bar. */
    var timelineHeight by mutableStateOf(EditorMetrics.TimelineHeight)
    /** The height the preview, the play bar and the timeline share, under the top bar. */
    var areaHeight by mutableStateOf(androidx.compose.ui.unit.Dp(0f))
    /** While set, a tap on the preview picks a colour (RGB) for it instead of selecting. */
    var pickColor: ((Int) -> Unit)? by mutableStateOf(null)
    /** The last frame the preview showed, for picking colours from. */
    @Volatile var lastFrame: android.graphics.Bitmap? = null

    private var saveJob: Job? = null
    @Volatile private var savedOnClose = false
    private var opening = false
    var openError: String? by mutableStateOf(null)
        private set
    private var playbackRequest = 0L
    private var playbackReady = false

    /** Overlay aids are preview-only, per editing session. */
    internal var guides by mutableStateOf(GuideMode.Off)

    internal val frameGrid: FrameGrid
        get() = FrameGrid(timeline?.fpsNum ?: 30L, timeline?.fpsDen ?: 1L)

    fun open(incoming: List<Uri>, then: String? = null) {
        if (session != null || opening) return
        opening = true
        openError = null
        viewModelScope.launch {
            val opened = withContext(Threads.commands) {
                runCatching { MobileSession.open(path).let { it to it.view() } }
            }
            opening = false
            opened.onFailure { openError = it.userMessage; return@launch }
            val (s, view) = opened.getOrThrow()
            session = s
            timeline = view
            exportFps = projectExportFps(view.fpsNum, view.fpsDen)
            // a photo project opened again exports a picture, as it did when it was made
            if (java.io.File(path, PHOTO_MARK).exists()) {
                exportPhoto = true
                exportGif = false
            }
            when {
                incoming.isEmpty() -> {}
                then == "collage" -> startCollage(incoming)
                then == "autocut" -> startAutoCut(incoming)
                else -> addToMain(incoming, atEnd = true) { openTool(then) }
            }
        }
    }

    /**
     * A collage of [uris] (the first nine): the frame square, the first on the main track and the rest
     * over it from the start, each cropped into a cell of the first layout, with Layout open. All
     * photos, it exports a photo.
     */
    private fun startCollage(uris: List<Uri>) {
        val s = session ?: return
        viewModelScope.launch {
            busy = "Importing"
            val result = withContext(Threads.commands) {
                runCatching {
                    val media = uris.take(9).map { uri -> s.import(Media.importUri(getApplication(), path, uri).absolutePath) }
                    var view = s.addToMain(listOf(media.first().id), 0L)
                    val ids = mutableListOf(view.rows.first { it.kind == RowKind.MAIN }.clips.first().id)
                    // square once the first is in: an empty project takes its first clip's shape
                    view = s.setCanvas(1080u, 1080u)
                    media.drop(1).forEach { m ->
                        view = s.addOverlay(m.id, 0L)
                        ids += view.createdId
                    }
                    s.layCollage(view, ids, 0)
                }
            }
            busy = null
            result.onSuccess { v ->
                timeline = v
                scheduleSave()
                if (v.rows.flatMap { it.clips }.all { it.kind == "image" }) {
                    markPhoto()
                    exportPhoto = true
                    exportGif = false
                }
                panel = Panel.Collage
            }.onFailure { fail(it) }
        }
    }

    /** Marks this project a photo project, for the Projects list's Photo shelf and its icon. */
    private fun markPhoto() {
        runCatching { java.io.File(path, PHOTO_MARK).writeText("photo") }
    }

    /**
     * AutoCut: [uris] (the first twenty) cut into a short video - each video's middle two seconds,
     * or a second and a half of a photo, one after another on the main track, a short transition
     * of a different kind into each.
     */
    private fun startAutoCut(uris: List<Uri>) {
        val s = session ?: return
        viewModelScope.launch {
            busy = "Making your video"
            val result = withContext(Threads.commands) {
                runCatching {
                    val ids = uris.take(20).map { uri -> s.import(Media.importUri(getApplication(), path, uri).absolutePath).id }
                    var view = s.addToMain(ids, 0L)
                    val order = view.rows.first { it.kind == RowKind.MAIN }.clips.map { it.id }
                    order.forEachIndexed { i, id ->
                        val clip = view.rows.flatMap { it.clips }.firstOrNull { it.id == id } ?: return@forEachIndexed
                        // a photo's moment, or a video's middle, the lengths alternating so the cuts do not tick
                        val wanted = if (clip.kind == "image") 1_500_000L else if (i % 2 == 0) 2_000_000L else 1_600_000L
                        val spare = clip.durationUs - wanted
                        if (spare > 100_000L) {
                            if (clip.kind != "image") view = s.trim(id, true, spare / 2)
                            val now = view.rows.flatMap { it.clips }.firstOrNull { it.id == id } ?: return@forEachIndexed
                            view = s.trim(id, false, -(now.durationUs - wanted))
                        }
                    }
                    val looks = listOf("concat.dissolve", "concat.zoom-transition", "magincut.fade-white", "concat.slide", "concat.blur-dissolve", "concat.push")
                    val batch = org.json.JSONArray()
                    view.rows.first { it.kind == RowKind.MAIN }.clips.drop(1).forEachIndexed { i, c ->
                        batch.put(
                            JSONObject().put("op", "updateClip").put("clipId", c.id)
                                .put("patch", JSONObject().put("transitionIn", JSONObject().put("id", looks[i % looks.size]).put("duration", 0.4))),
                        )
                    }
                    if (batch.length() > 0) view = s.applyBatch(batch.toString())
                    view
                }
            }
            busy = null
            result.onSuccess { v ->
                timeline = v
                scheduleSave()
                message = "Your video is ready - change anything you like"
            }.onFailure { fail(it) }
        }
    }

    /** The frame shaped to the photo at the playhead, the longer side at 1920, and the export a picture. */
    private fun photoFrame() {
        markPhoto()
        exportPhoto = true
        exportGif = false
        mainClipAtPlayhead()?.let { c ->
            val w = c.mediaWidth.toInt()
            val h = c.mediaHeight.toInt()
            if (w > 0 && h > 0) {
                // the longer side at 1920, both even, as the engine's frames are
                val k = 1920.0 / maxOf(w, h)
                val fw = ((w * k).toInt() / 2 * 2).coerceAtLeast(2)
                val fh = ((h * k).toInt() / 2 * 2).coerceAtLeast(2)
                edit { setCanvas(fw.toUInt(), fh.toUInt()) }
            }
        }
    }

    /**
     * Smart lighting: the photo's light worked out from it as Auto adjust works it out - its
     * exposure, contrast and ends - and set on its Adjust, its colour left as it is.
     */
    private fun lightUp() {
        val c = mainClipAtPlayhead() ?: return
        selected = c.id
        viewModelScope.launch {
            val found = withContext(Threads.thumbnails) {
                runCatching { still(c.path, c.sourceStartUs, 160u).toBitmap()?.let(::autoAdjustments) }.getOrNull()
            }
            if (found == null) {
                message = "Could not read the photo"
                return@launch
            }
            val light = JSONObject()
            listOf("brightness", "contrast", "highlights", "shadows").forEach { k -> if (found.has(k)) light.put(k, found.get(k)) }
            if (light.length() == 0) {
                message = "The photo is already well lit"
                return@launch
            }
            val chain = clipJson(c.id)?.optJSONArray("videoEffects") ?: org.json.JSONArray()
            val next = org.json.JSONArray()
            var merged = false
            for (i in 0 until chain.length()) {
                val link = JSONObject(chain.getJSONObject(i).toString())
                if (!merged && link.optString("id") == "concat.adjust") {
                    val p = link.optJSONObject("params") ?: JSONObject()
                    light.keys().forEach { p.put(it, light.get(it)) }
                    link.put("params", p)
                    merged = true
                }
                next.put(link)
            }
            if (!merged) next.put(JSONObject().put("id", "concat.adjust").put("params", light))
            patch(c.id, JSONObject().put("videoEffects", next))
            message = "Lighting fixed"
        }
    }

    /** Runs an edit on the engine's thread and shows the result. */
    fun edit(select: ((TimelineView) -> String?)? = null, block: MobileSession.() -> TimelineView) {
        val s = session ?: return
        viewModelScope.launch {
            val result = withContext(Threads.commands) { runCatching { s.block() } }
            result.onSuccess { v ->
                timeline = v
                if (playhead > v.durationUs) jumpTo(v.durationUs)
                if (select != null) selected = select(v)
                if (selected != null && clip(selected!!) == null) selected = null
                scheduleSave()
            }.onFailure { fail(it) }
        }
    }

    /** Undoes one step, or redoes one ([back] false), and says which, as the reference does ("Undo: Split"). */
    fun step(back: Boolean) {
        val s = session ?: return
        viewModelScope.launch {
            val result = withContext(Threads.commands) {
                runCatching {
                    val name = if (back) s.undoName() else s.redoName()
                    name to if (back) s.undo() else s.redo()
                }
            }
            result.onSuccess { (name, v) ->
                timeline = v
                if (playhead > v.durationUs) jumpTo(v.durationUs)
                if (selected != null && clip(selected!!) == null) selected = null
                scheduleSave()
                if (name.isNotEmpty()) message = (if (back) "Undo: " else "Redo: ") + name
            }.onFailure { fail(it) }
        }
    }

    /** A `.cube` table picked on the phone made a filter of the user's own, named after the file; [then] gets its id. */
    fun importLook(uri: Uri, then: (String) -> Unit) {
        viewModelScope.launch {
            busy = "Importing"
            val result = withContext(Threads.commands) {
                runCatching {
                    val app = getApplication<Application>()
                    val name = Media.displayName(app.contentResolver, uri)
                    if (!name.endsWith(".cube", ignoreCase = true)) throw IllegalArgumentException("Choose a .cube file")
                    // copied under its own name, which the look takes; the engine keeps its own copy
                    val file = java.io.File(java.io.File(app.cacheDir, "looks").apply { mkdirs() }, Media.safeName(name))
                    app.contentResolver.openInputStream(uri)?.use { input -> file.outputStream().use { input.copyTo(it) } }
                        ?: throw IllegalStateException("Could not read the file.")
                    try {
                        com.magin.cut.core.importLook(file.absolutePath)
                    } finally {
                        file.delete()
                    }
                }
            }
            busy = null
            result.onSuccess(then).onFailure { fail(it) }
        }
    }

    /** Removes the imported look [id]; clips that use it draw without it. */
    fun removeLook(id: String, then: () -> Unit) {
        viewModelScope.launch {
            val result = withContext(Threads.commands) { runCatching { com.magin.cut.core.removeLook(id) } }
            result.onSuccess { then() }.onFailure { fail(it) }
        }
    }

    /** Copies a font file into the project and adds the families it carries; [then] gets the first. */
    fun importFont(uri: Uri, then: (String) -> Unit) {
        val s = session ?: return
        viewModelScope.launch {
            val result = withContext(Threads.commands) {
                runCatching {
                    val file = Media.importUri(getApplication(), path, uri)
                    s.addFont(file.absolutePath).first().family to s.view()
                }
            }
            result.onSuccess { (family, v) ->
                timeline = v
                scheduleSave()
                then(family)
            }.onFailure { fail(it) }
        }
    }

    /** A shape of the engine's own ([kind] as it names them) at the playhead for three seconds, selected. */
    fun addShape(kind: String, name: String) {
        val s = session ?: return
        val style = org.json.JSONObject().put("kind", kind).put("size", 0.25).put("fill", "#ffffff")
        if (kind == "line" || kind == "arrow") style.put("fill", "").put("stroke", "#ffffff").put("strokeWidth", 0.01)
        edit(select = { it.createdId.ifEmpty { null } }) { addShape(playhead, 3_000_000, style.toString(), name) }
    }

    /** Copies picked files into the project and puts them on the main track. */
    fun addToMain(uris: List<Uri>, atEnd: Boolean = false, after: () -> Unit = {}) {
        val s = session ?: return
        if (uris.isEmpty()) return
        val at = if (atEnd) (timeline?.durationUs ?: 0L) else playhead
        viewModelScope.launch {
            busy = "Importing"
            val result = withContext(Threads.commands) {
                runCatching {
                    val ids = uris.map { uri ->
                        val file = Media.importUri(getApplication(), path, uri)
                        s.import(file.absolutePath).id
                    }
                    s.addToMainKeepCanvas(ids, at)
                }
            }
            busy = null
            result.onSuccess { timeline = it; scheduleSave(); after() }.onFailure { fail(it) }
        }
    }

    /** Opens a tool the home screen's shortcut asked for. */
    private fun openTool(then: String?) {
        when (then) {
            "captions" -> panel = Panel.Captions
            "removebg" -> mainClipAtPlayhead()?.let { selected = it.id; panel = Panel.RemoveBg }
            "speed" -> mainClipAtPlayhead()?.let { selected = it.id; panel = Panel.Speed(curve = false) }
            "stabilize" -> mainClipAtPlayhead()?.let { selected = it.id; panel = Panel.Stabilize }
            "cover" -> editingCover = true
            "ratio" -> panel = Panel.Ratio
            "reverse" -> mainClipAtPlayhead()?.let { selected = it.id; reverse(it) }
            "noise" -> mainClipAtPlayhead()?.let { selected = it.id; toggleCleaner(it, "concat.denoise", "Noise reduction") }
            "enhancevoice" -> mainClipAtPlayhead()?.let { selected = it.id; toggleCleaner(it, "concat.enhance-voice", "Voice enhancement") }
            "extract" -> mainClipAtPlayhead()?.let { extractAudio(it) }
            "enhance" -> mainClipAtPlayhead()?.let { selected = it.id; panel = Panel.Quality }
            "transcript" -> panel = Panel.Transcript
            "soundfx" -> panel = Panel.SoundFx
            "retouch" -> mainClipAtPlayhead()?.let { selected = it.id; panel = Panel.Retouch }
            // a photo to edit: the frame its own shape, and the export a picture
            "photo" -> photoFrame()
            "lighting" -> {
                photoFrame()
                lightUp()
            }
            // a still from a video: the export a picture of the frame under the playhead
            "framecapture" -> {
                exportPhoto = true
                exportGif = false
                message = "Stop on the frame you want, then Export"
            }
            "record" -> panel = Panel.Voiceover
        }
    }

    /** Copies a picked file into the project and adds it as an overlay or as sound (a video's sound alone). */
    fun addFile(uri: Uri, asAudio: Boolean) {
        val s = session ?: return
        viewModelScope.launch {
            busy = "Importing"
            val result = withContext(Threads.commands) {
                runCatching {
                    val file = Media.importUri(getApplication(), path, uri)
                    if (asAudio) s.addAudio(s.importSound(file.absolutePath).id, playhead)
                    else s.addOverlay(s.import(file.absolutePath).id, playhead)
                }
            }
            busy = null
            result.onSuccess { v ->
                timeline = v
                selected = v.createdId.ifEmpty { null }
                scheduleSave()
            }.onFailure { fail(it) }
        }
    }

    fun clip(id: String): ClipView? = timeline?.rows?.firstNotNullOfOrNull { row -> row.clips.firstOrNull { it.id == id } }

    fun rowOf(id: String): RowView? = timeline?.rows?.firstOrNull { row -> row.clips.any { it.id == id } }

    val selectedClip: ClipView? get() = selected?.let { clip(it) }

    val selectedRow: RowKind? get() = selected?.let { rowOf(it)?.kind }

    /** The main-track clip under the playhead. */
    fun mainClipAtPlayhead(): ClipView? {
        val main = timeline?.rows?.firstOrNull { it.kind == RowKind.MAIN } ?: return null
        val t = playhead
        return main.clips.firstOrNull { t >= it.startUs && t < it.startUs + it.durationUs }
            ?: main.clips.lastOrNull { t >= it.startUs + it.durationUs }
    }

    /** The clips chosen together in multi-select, which taps on the timeline add and take away; null when not choosing several. */
    var chosen: Set<String>? by mutableStateOf(null)

    fun select(id: String?) {
        if (id != selected) clipLevel = null
        selected = id
        panel = null
        if (id == null && dock.lastOrNull() !is DockLevel.Group) dock = listOf(DockLevel.Root)
    }

    fun togglePlay() {
        if (playing) stop() else start()
    }

    fun start() {
        val end = timeline?.durationUs ?: 0L
        if (end <= 0) return
        val from = if (playhead >= end) 0L else playhead
        val request = ++playbackRequest
        // Set this before the async engine call so a second tap can cancel a pending start.
        playbackReady = false
        playing = true
        playhead = from
        viewModelScope.launch {
            val result = withContext(Threads.commands) { runCatching { play(from) } }
            if (request != playbackRequest) return@launch
            result.onSuccess { playbackReady = true }.onFailure { error ->
                playing = false
                fail(error)
            }
        }
    }

    fun stop() {
        playbackRequest++
        playbackReady = false
        playing = false
        viewModelScope.launch(Threads.commands) { runCatching { pause() } }
    }

    /** Follows the player's clock while playing; stops at the end. Called once a frame. */
    fun tick() {
        if (!playing || !playbackReady) return
        val t = positionUs()
        val end = timeline?.durationUs ?: 0L
        if (t >= end && end > 0) {
            playhead = end
            stop()
        } else {
            playhead = t
        }
        if (!isPlaying() && playing) {
            // the player stopped by itself (end of sound, an error)
            playing = false
        }
    }

    /** When the playhead was last scrubbed ([android.os.SystemClock.uptimeMillis]): the monitor reads the light scrub copies until it rests. */
    var scrubbedAt = 0L
        private set

    /** Scrubbing uses proxy frames; stepping and jumping ask directly for the exact frame. */
    fun scrub(to: Long) = seekTo(to, scrubbing = true)

    fun jumpTo(to: Long) = seekTo(to, scrubbing = false)

    private fun seekTo(to: Long, scrubbing: Boolean) {
        scrubbedAt = if (scrubbing) android.os.SystemClock.uptimeMillis() else 0L
        if (playing) stop()
        val target = to.coerceIn(0L, (timeline?.durationUs ?: 0L).coerceAtLeast(0L))
        playhead = target
        viewModelScope.launch(Threads.commands) { runCatching { seek(target) } }
    }

    fun stepFrame(forward: Boolean) {
        val end = timeline?.durationUs ?: return
        jumpTo(frameGrid.step(playhead, forward, end))
    }

    fun jumpCut(forward: Boolean) {
        val view = timeline ?: return
        val main = view.rows.firstOrNull { it.kind == RowKind.MAIN }
        val edges = main?.clips.orEmpty().flatMap { listOf(it.startUs, it.startUs + it.durationUs) }
        val next = if (forward) edges.filter { it > playhead }.minOrNull() else edges.filter { it < playhead }.maxOrNull()
        jumpTo(next ?: if (forward) view.durationUs else 0L)
    }

    internal fun precisionCutTime(duration: Long): Long = if (playhead >= duration) duration else frameGrid.nearest(playhead, duration)

    internal fun editAtPlayhead(clip: ClipView, head: Boolean? = null) {
        val view = timeline ?: return
        val at = precisionCutTime(view.durationUs)
        if (head == null) {
            if (!canSplitAt(clip.startUs, clip.durationUs, at)) {
                message = "Move the playhead inside the clip to split it"
                return
            }
            stop()
            edit { split(listOf(clip.id), at) }
        } else {
            val delta = trimToFrame(clip.startUs, clip.durationUs, at, head) ?: run {
                message = "Move the playhead inside the clip to trim it"
                return
            }
            stop()
            edit { trim(clip.id, head, delta) }
        }
    }

    private var markersRead: Pair<ULong?, List<StudioMarker>> = null to emptyList()

    internal val studioMarkers: List<StudioMarker>
        get() {
            val revision = timeline?.revision ?: return emptyList()
            if (markersRead.first != revision) {
                val text = runCatching { session?.extra(STUDIO_MARKERS) }.getOrNull().orEmpty()
                markersRead = revision to decodeStudioMarkers(text)
            }
            return markersRead.second
        }

    internal fun addStudioMarker() {
        val length = timeline?.durationUs?.takeIf { it > 0L } ?: return
        val at = frameGrid.nearest(playhead, length)
        updateMarkers { markers ->
            when {
                markers.any { it.atUs == at } || markers.size >= MAX_STUDIO_MARKERS -> markers
                else -> {
                    val names = markers.map { it.name }.toSet()
                    val number = (1..MAX_STUDIO_MARKERS).first { "Marker $it" !in names }
                    markers + StudioMarker(at, "Marker $number")
                }
            }
        }
    }

    internal fun renameStudioMarker(at: Long, name: String) {
        val clean = name.trim().take(MAX_MARKER_NAME)
        if (clean.isEmpty()) return
        updateMarkers { list -> list.map { if (it.atUs == at) it.copy(name = clean) else it } }
    }

    internal fun removeStudioMarker(at: Long) = updateMarkers { list -> list.filterNot { it.atUs == at } }

    /** A bundled, silent clip: no network or separate renderer is needed to include it in exports. */
    internal fun insertBrandBumper(intro: Boolean) {
        val s = session ?: return
        if (busy != null) return
        stop()
        panel = null
        busy = "Adding logo reveal"
        viewModelScope.launch {
            val result = withContext(Threads.commands) {
                runCatching {
                    val before = s.view()
                    val ratio = before.width.toDouble() / before.height.toDouble().coerceAtLeast(1.0)
                    val shape = when {
                        ratio < .77 -> "portrait"
                        ratio > 1.3 -> "landscape"
                        else -> "square"
                    }
                    val media = java.io.File(path, "media").apply { mkdirs() }
                    val file = java.io.File(media, "MaginCut Reveal - $shape.mp4")
                    if (!file.isFile || file.length() == 0L) {
                        val temp = java.io.File.createTempFile("magincut-reveal-", ".part", media)
                        try {
                            getApplication<Application>().assets.open("studio/logo_reveal_$shape.mp4").use { source ->
                                temp.outputStream().use { source.copyTo(it) }
                            }
                            check(temp.renameTo(file)) { "Could not copy the logo reveal into this project" }
                        } finally {
                            temp.delete()
                        }
                    }
                    val mediaId = s.import(file.absolutePath).id
                    val start = if (intro) 0L else before.durationUs
                    val mainEnd = before.rows.firstOrNull { it.kind == RowKind.MAIN }?.clips.orEmpty()
                        .maxOfOrNull { it.startUs + it.durationUs } ?: 0L
                    // The magnetic main lane closes all gaps. An outro after an overhanging layer
                    // must live on an overlay lane or it would be pulled back over that layer.
                    val view = if (!intro && start > mainEnd + 1L) {
                        s.addOverlay(mediaId, start)
                    } else {
                        s.addToMainKeepCanvas(listOf(mediaId), start)
                    }
                    val placed = view.rows.asSequence().flatMap { it.clips.asSequence() }
                        .firstOrNull { it.id == view.createdId }?.startUs ?: start
                    view to placed
                }
            }
            busy = null
            result.onSuccess { (view, start) ->
                applyView(view, select = view.createdId.ifBlank { null })
                exportPhoto = false
                jumpTo(start)
                message = "Logo reveal added. Play to preview."
            }.onFailure { fail(it) }
        }
    }

    private fun updateMarkers(transform: (List<StudioMarker>) -> List<StudioMarker>) {
        // Read the newest snapshot on the command thread so rapid changes never overwrite a prior action.
        edit {
            val old = decodeStudioMarkers(extra(STUDIO_MARKERS))
            val next = transform(old)
            if (old == next) view() else apply(markerCommand(next), null)
        }
    }

    /** Output settings shown in the export sheet. */
    var exportResolution: Int? by mutableStateOf(null)
    var exportFps by mutableStateOf(DefaultVideoExportFps)
    /** The bitrate chosen, megabits a second, or null for the one suggested for the video. */
    var exportMbps: Int? by mutableStateOf(null)
    /** Whether the export settings sheet is open. */
    var exportSheet by mutableStateOf(false)
    /** The export makes a GIF rather than a video. */
    var exportGif by mutableStateOf(false)
    /** Export the frame under the playhead, rather than a video or GIF. */
    var exportPhoto by mutableStateOf(false)
    /** The sound clip the Sounds page's choice takes the place of, when it was opened by Replace. */
    var replacingSound by mutableStateOf<String?>(null)
    /** A GIF's short side in pixels. */
    var gifSize by mutableStateOf(320)
    /** A GIF's pictures per second. */
    var gifFps by mutableStateOf(10)

    /** Applies one engine command; with [gesture] named, moves under it fold into one undo step. */
    fun command(json: JSONObject, gesture: String? = null) {
        edit { apply(json.toString(), gesture) }
    }

    /** Ends a slider drag: the next move is a new undo step. */
    fun endGesture() {
        val s = session ?: return
        viewModelScope.launch(Threads.commands) { runCatching { s.endGesture() } }
    }

    /** Changes clip properties: [patch] holds the engine's field names (volume, opacity, flipH...). */
    fun patch(clipId: String, patch: JSONObject, gesture: String? = null) {
        command(JSONObject().put("op", "updateClip").put("clipId", clipId).put("patch", patch), gesture)
    }

    private var beatsRead: Pair<ULong?, Map<String, List<Double>>> = null to emptyMap()

    /** Beat marks by media id, as times in the file in seconds; kept on the timeline, so undo covers them. */
    val beats: Map<String, List<Double>>
        get() {
            val revision = timeline?.revision
            if (beatsRead.first == revision && revision != null) return beatsRead.second
            val read = runCatching {
                val json = session?.extra(BEATS)?.takeIf { it.isNotBlank() }?.let(::JSONObject) ?: JSONObject()
                json.keys().asSequence().associateWith { id ->
                    json.optJSONArray(id)?.let { a -> (0 until a.length()).map { a.optDouble(it) } }.orEmpty()
                }
            }.getOrDefault(emptyMap())
            beatsRead = revision to read
            return read
        }

    private var captionsRead: Pair<ULong?, Set<String>> = null to emptySet()

    /** The titles that are the timeline's captions, by id: made by Auto captions, Enter captions or a caption file. */
    val captions: Set<String>
        get() {
            val revision = timeline?.revision
            if (captionsRead.first == revision && revision != null) return captionsRead.second
            val read = runCatching {
                val ids = session?.extra("maginCutCaptions")?.takeIf { it.isNotBlank() }?.let { JSONArray(it) } ?: JSONArray()
                (0 until ids.length()).map { ids.optString(it) }.toSet()
            }.getOrDefault(emptySet<String>())
            captionsRead = revision to read
            return read
        }

    /** Where [clip]'s beats fall on the timeline, those inside the clip. */
    fun beatTimes(clip: ClipView): List<Long> {
        val marks = beats[clip.mediaId] ?: return emptyList()
        val speed = clip.speed.takeIf { it > 0 } ?: 1.0
        return marks.map { clip.startUs + ((it * 1e6 - clip.sourceStartUs) / speed).toLong() }
            .filter { it >= clip.startUs && it <= clip.startUs + clip.durationUs }
    }

    /** Every beat on the timeline, for edges to snap to. */
    fun allBeatTimes(): List<Long> = timeline?.rows.orEmpty().flatMap { r -> r.clips.flatMap { beatTimes(it) } }

    internal fun snapGuideTimes(): List<Long> {
        val duration = timeline?.durationUs ?: 0L
        return allBeatTimes() + studioMarkers.mapNotNull { it.atUs.takeIf { at -> at < duration } }
    }

    /** Sets the beats of the file behind a clip (null or empty takes them off), as one undo step. */
    fun setBeats(mediaId: String, marks: List<Double>?) {
        val all = JSONObject()
        beats.forEach { (id, list) -> if (id != mediaId) all.put(id, org.json.JSONArray(list)) }
        if (!marks.isNullOrEmpty()) all.put(mediaId, org.json.JSONArray(marks.sorted()))
        command(JSONObject().put("op", "setTimelineExtra").put("key", BEATS).put("value", if (all.length() == 0) JSONObject.NULL else all))
    }

    /** Puts the sound package [id] on [clip]'s sound, or takes it off, saying which. */
    fun toggleCleaner(clip: ClipView, id: String, name: String) {
        val j = clipJson(clip.id) ?: return
        val old = j.optJSONArray("filters") ?: org.json.JSONArray()
        val next = org.json.JSONArray()
        var had = false
        for (i in 0 until old.length()) {
            val link = old.getJSONObject(i)
            if (link.optString("id") == id) had = true else next.put(link)
        }
        if (!had) {
            val all = org.json.JSONArray().put(JSONObject().put("id", id).put("params", JSONObject()))
            for (i in 0 until next.length()) all.put(next.getJSONObject(i))
            patch(clip.id, JSONObject().put("filters", all))
        } else {
            patch(clip.id, JSONObject().put("filters", next))
        }
        message = if (had) "$name off" else "$name on"
    }

    /** The clip as the engine holds it. */
    fun clipJson(id: String): JSONObject? = clip(id)?.json?.let { runCatching { JSONObject(it) }.getOrNull() }

    fun toggleMainSound() {
        val main = timeline?.rows?.firstOrNull { it.kind == RowKind.MAIN } ?: return
        command(
            JSONObject().put("op", "setTrackFlag").put("trackId", main.trackId).put("flag", "muted").put("value", !main.muted),
        )
        message = if (main.muted) "Clip audio on" else "Clip audio muted"
    }

    fun switchToOverlay(clip: ClipView) = edit(select = { clip.id }) { toOverlay(clip.id) }

    fun switchToMain(clip: ClipView) = edit(select = { clip.id }) { toMain(clip.id) }

    fun extractAudio(clip: ClipView) = edit(select = { it.createdId.ifEmpty { null } }) { extractAudio(clip.id) }

    /** Whether [clip]'s sound was pulled out onto a track of its own and is still there. */
    fun extracted(clip: ClipView): Boolean {
        val mark = "\"detachedFrom\":\"${clip.id}\""
        return timeline?.rows?.any { row -> row.clips.any { it.json.contains(mark) } } == true
    }

    /** Takes [clip]'s extracted sound back into it, the sound's track clip gone. */
    fun recoverAudio(clip: ClipView) = command(JSONObject().put("op", "reattachAudio").put("clipId", clip.id))

    /** The project's linkage note: the main clips whose followers stay put. */
    private fun linkageNote(): JSONObject =
        runCatching { session?.extra(LINKAGE_EXTRA)?.takeIf { it.isNotBlank() }?.let(::JSONObject) }.getOrNull() ?: JSONObject()

    /** Whether what sits over main clip [clip] stays put when it moves. */
    fun unlinked(clip: ClipView): Boolean {
        val ids = linkageNote().optJSONArray("unlinked") ?: return false
        return (0 until ids.length()).any { ids.optString(it) == clip.id }
    }

    /** Frees what sits over main clip [clip] from it, or ties it back, as one undo step. */
    fun toggleUnlinked(clip: ClipView) {
        val note = linkageNote()
        val ids = note.optJSONArray("unlinked") ?: org.json.JSONArray()
        val next = org.json.JSONArray()
        var had = false
        for (i in 0 until ids.length()) ids.optString(i).let { if (it == clip.id) had = true else next.put(it) }
        if (!had) next.put(clip.id)
        if (next.length() == 0) note.remove("unlinked") else note.put("unlinked", next)
        command(JSONObject().put("op", "setTimelineExtra").put("key", LINKAGE_EXTRA).put("value", if (note.length() == 0) JSONObject.NULL else note))
        message = if (had) "Linked to this clip" else "Unlinked from this clip"
    }

    fun freeze(clip: ClipView) = edit(select = { it.createdId.ifEmpty { clip.id } }) { freeze(clip.id, playhead) }

    fun mirror(clip: ClipView) {
        val flipped = clipJson(clip.id)?.optBoolean("flipH", false) ?: false
        patch(clip.id, JSONObject().put("flipH", !flipped))
    }

    fun rotate(clip: ClipView) {
        val now = clipJson(clip.id)?.optDouble("rotation", 0.0) ?: 0.0
        var next = now + 90.0
        if (next > 180.0) next -= 360.0
        command(JSONObject().put("op", "setClipTransform").put("clipId", clip.id).put("rotation", next))
    }

    fun replace(clip: ClipView, uri: Uri) {
        val s = session ?: return
        viewModelScope.launch {
            busy = "Importing"
            val result = withContext(Threads.commands) {
                runCatching {
                    val file = Media.importUri(getApplication(), path, uri)
                    s.replaceMedia(clip.id, file.absolutePath)
                }
            }
            busy = null
            result.onSuccess { timeline = it; scheduleSave() }.onFailure { fail(it) }
        }
    }

    fun reverse(clip: ClipView) {
        val s = session ?: return
        viewModelScope.launch {
            busy = "Reversing"
            val result = withContext(Threads.commands) { runCatching { s.reverse(clip.id) } }
            busy = null
            result.onSuccess { timeline = it; scheduleSave() }.onFailure { fail(it) }
        }
    }

    /** Adds a title at the playhead, selects it and hands its id to [onCreated]. */
    fun addText(style: JSONObject, durationUs: Long = 3_000_000, onCreated: (String) -> Unit = {}) {
        edit(select = { v -> v.createdId.ifEmpty { null }?.also(onCreated) }) { addText(playhead, durationUs, style.toString()) }
    }

    /** Adds a filter or effect layer at the playhead and selects it. */
    fun addLayer(effectId: String, name: String, durationUs: Long = 3_000_000) {
        edit(select = { it.createdId.ifEmpty { null } }) { addLayer(effectId, name, playhead, durationUs) }
    }

    /** A picked picture copied into the project and used as [clipId]'s background (the whole project's when null). */
    fun setBackgroundImage(uri: Uri, clipId: String?) {
        val s = session ?: return
        viewModelScope.launch {
            val result = withContext(Threads.commands) {
                runCatching {
                    val file = Media.importUri(getApplication(), path, uri)
                    val json = JSONObject().put("kind", "image").put("path", file.absolutePath).toString()
                    if (clipId != null) s.setClipBackground(clipId, json) else s.setBackground(json)
                }
            }
            result.onSuccess { timeline = it; scheduleSave() }.onFailure { fail(it) }
        }
    }

    /** A sticker picture (already in the project's media folder) placed at the playhead and selected. */
    fun addSticker(file: java.io.File) {
        val s = session ?: return
        viewModelScope.launch {
            val result = withContext(Threads.commands) {
                runCatching { s.addSticker(s.import(file.absolutePath).id, playhead, 3_000_000) }
            }
            result.onSuccess { v -> timeline = v; selected = v.createdId.ifEmpty { null }; scheduleSave() }
                .onFailure { message = it.userMessage }
        }
    }

    /** A drawing (a frame-sized picture) placed over the video at the playhead, where it was drawn. */
    fun addDrawing(file: java.io.File) {
        val s = session ?: return
        viewModelScope.launch {
            val result = withContext(Threads.commands) {
                runCatching { s.addOverlay(s.import(file.absolutePath).id, playhead) }
            }
            result.onSuccess { v -> timeline = v; selected = v.createdId.ifEmpty { null }; scheduleSave() }
                .onFailure { message = it.userMessage }
        }
    }

    /** A picture of the user's own, copied into the project and placed as a sticker. */
    fun addStickerFrom(uri: Uri) {
        viewModelScope.launch {
            val file = withContext(Threads.commands) { runCatching { Media.importUri(getApplication(), path, uri) }.getOrNull() }
            if (file == null) message = "Could not add that picture" else addSticker(file)
        }
    }

    /**
     * A finished voice-over recording (or any sound file, its sound alone) placed on an audio row at
     * [atUs]; [then] gets the new clip's id once it is on the timeline.
     */
    fun addRecording(file: java.io.File, atUs: Long, then: ((String) -> Unit)? = null) {
        val s = session ?: return
        viewModelScope.launch {
            val result = withContext(Threads.commands) {
                runCatching { s.addAudio(s.importSound(file.absolutePath).id, atUs) }
            }
            result.onSuccess { v ->
                timeline = v
                scheduleSave()
                v.createdId.takeIf { it.isNotEmpty() }?.let { then?.invoke(it) }
            }.onFailure { fail(it) }
        }
    }

    /** The teleprompter's script, shown over the preview while a voice-over records. */
    var prompter by mutableStateOf("")

    /** The tool finder is open over the editor. */
    var toolSearch by mutableStateOf(false)

    /** A voice-over is being recorded. */
    var recording by mutableStateOf(false)

    /** The transcript heard for this project, kept while it is open; null until one is made. */
    var transcript: List<com.magin.cut.core.TranscriptLine>? by mutableStateOf(null)

    /** Silences the timeline's sound (while recording a voice-over). */
    fun setMuted(muted: Boolean) {
        viewModelScope.launch(Threads.commands) { runCatching { com.magin.cut.core.setMuted(muted) } }
    }

    /** The first main-track picture's frame, 1080 on its short side: the "original" ratio. */
    val originalSize: Pair<Int, Int>?
        get() {
            val first = timeline?.rows?.firstOrNull { it.kind == RowKind.MAIN }?.clips?.firstOrNull() ?: return null
            val w = first.mediaWidth.toInt()
            val h = first.mediaHeight.toInt()
            if (w <= 0 || h <= 0) return null
            val short = minOf(w, h)
            val scale = if (short > 1080) 1080.0 / short else 1.0
            return ((w * scale).toInt() / 2 * 2) to ((h * scale).toInt() / 2 * 2)
        }

    /** Every picture on the main track scaled to fill the frame (cropping), or back to fitting it. */
    fun fillAll(fill: Boolean) {
        val main = timeline?.rows?.firstOrNull { it.kind == RowKind.MAIN } ?: return
        val batch = org.json.JSONArray()
        main.clips.forEach { c -> batch.put(JSONObject().put("op", "setClipTransform").put("clipId", c.id).put("scale", if (fill) 1.0 else 1.0)) }
        edit { applyBatch(batch.toString()) }
    }

    // the captions as SubRip, between being written and the user saying where they go
    private var captionsOut: String? = null

    /**
     * The timeline's captions written as SubRip; [save] then asks where, from a name made as an
     * export's is. A timeline with no captions says so instead.
     */
    fun exportCaptions(save: (String) -> Unit) {
        val s = session ?: return
        viewModelScope.launch {
            val result = withContext(Threads.commands) { runCatching { s.captionsSrt() } }
            result.onSuccess { text ->
                captionsOut = text
                save("MaginCut_" + java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date()) + ".srt")
            }.onFailure { fail(it) }
        }
    }

    /** Writes the captions [exportCaptions] made to the file the user chose. */
    fun saveCaptions(uri: Uri) {
        val text = captionsOut ?: return
        captionsOut = null
        viewModelScope.launch {
            val result = withContext(Threads.commands) {
                runCatching {
                    getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                        ?: error("Could not write the file.")
                }
            }
            result.onSuccess { message = "Captions saved" }.onFailure { fail(it) }
        }
    }

    /** Reads a SubRip or WebVTT file and places its captions on a text row. */
    fun importCaptions(uri: Uri) {
        val s = session ?: return
        viewModelScope.launch {
            val result = withContext(Threads.commands) {
                runCatching {
                    val bytes = getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Could not read the file.")
                    // caption files are small; anything big is not one
                    if (bytes.size > 4 shl 20) error("That file is too big to be captions.")
                    s.importCaptions(String(bytes, Charsets.UTF_8))
                }
            }
            result.onSuccess { v ->
                applyView(v)
                message = "Captions added"
            }.onFailure { fail(it) }
        }
    }

    /** Takes a view an engine job (captions, a reading) finished with. */
    fun applyView(view: TimelineView, select: String? = null) {
        timeline = view
        if (select != null) selected = select
        scheduleSave()
    }

    /** Shows a failure and logs it. */
    private fun fail(error: Throwable) {
        android.util.Log.w("MaginCut", "edit failed", error)
        message = error.userMessage
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(800)
            withContext(Threads.commands) { runCatching { session?.save() } }
        }
    }

    /** Writes the project now. */
    suspend fun saveNow() {
        saveJob?.cancel()
        withContext(Threads.commands) { runCatching { session?.save() } }
    }

    /** Flush queued edits before leaving. If storage is unavailable, keep the draft open. */
    suspend fun close(): Boolean {
        saveJob?.cancel()
        val result = withContext(Threads.commands) {
            runCatching {
                session?.let { current ->
                    val empty = current.view().rows.all { it.clips.isEmpty() }
                    if (empty) com.magin.cut.core.deleteProject(path) else current.save()
                }
                savedOnClose = true
            }
        }
        result.onFailure { fail(it) }
        return result.isSuccess
    }

    override fun onCleared() {
        super.onCleared()
        session?.let { current ->
            // An explicit close has already saved (or deleted an empty project). A lifecycle
            // teardown still makes one best effort to preserve changes since the last autosave.
            if (!savedOnClose) runCatching { current.save() }
            runCatching { clearPlayback() }
            current.destroy()
        }
    }

    class Factory(private val app: Application, private val path: String) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = EditorViewModel(app, path) as T
    }
}
