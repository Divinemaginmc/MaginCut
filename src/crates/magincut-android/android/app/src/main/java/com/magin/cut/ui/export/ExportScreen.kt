package com.magin.cut.ui.export

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.magin.cut.core.ExportListener
import com.magin.cut.core.ExportSettings
import com.magin.cut.core.GifSettings
import com.magin.cut.core.Motion
import com.magin.cut.core.cancelExport
import com.magin.cut.core.exportPath
import com.magin.cut.core.exportSize
import com.magin.cut.core.startExport
import com.magin.cut.core.startGifExport
import com.magin.cut.engine.ExportService
import com.magin.cut.engine.Threads
import com.magin.cut.engine.intoBitmap
import com.magin.cut.engine.userMessage
import com.magin.cut.ui.Glyph
import com.magin.cut.ui.LucideIcons
import com.magin.cut.ui.Palette
import com.magin.cut.ui.StudioButton
import com.magin.cut.ui.StudioCard
import com.magin.cut.ui.StudioControl
import com.magin.cut.ui.StudioGutter
import com.magin.cut.ui.StudioIconButton
import com.magin.cut.ui.StudioKicker
import com.magin.cut.ui.Type
import com.magin.cut.ui.editor.EditorViewModel
import com.magin.cut.ui.editor.exportKbps
import com.magin.cut.ui.editor.exportResolutionOf
import com.magin.cut.ui.editor.supportedExportFps
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface Stage {
    data object Rendering : Stage
    data object Cancelling : Stage
    data object Saving : Stage
    data class Done(val uri: Uri) : Stage
    data class Failed(val message: String, val renderedFile: File? = null) : Stage
}

private val Stage.working: Boolean
    get() = this is Stage.Rendering || this is Stage.Saving || this is Stage.Cancelling

// Native callbacks can arrive after the screen is no longer composed. Publishing a finished file
// and stopping the foreground service must not depend on a live Compose scope.
private val galleryScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

/** Draw the output, publish it to the gallery and offer sharing only after publication succeeds. */
@Composable
fun ExportScreen(vm: EditorViewModel, onClose: () -> Unit, onHome: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    val photo = remember { vm.exportPhoto }
    val gif = remember { vm.exportGif && !photo }
    val mime = if (photo) "image/jpeg" else if (gif) "image/gif" else "video/mp4"
    var stage by remember { mutableStateOf<Stage>(Stage.Rendering) }
    var cover by remember { mutableStateOf<Bitmap?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var attempt by remember { mutableIntStateOf(0) }
    var nativeRequested by remember { mutableStateOf(false) }
    var askedForNotifications by remember { mutableStateOf(false) }

    suspend fun saveRendered(file: File, notify: Boolean) {
        nativeRequested = false
        stage = Stage.Saving
        val result = withContext(Dispatchers.IO) { publishRendered(app, file, gif) }
        if (notify) {
            val message = if (result.isSuccess) {
                if (gif) "Saved to Pictures/MaginCut" else "Saved to Movies/MaginCut"
            } else {
                "Could not save the MaginCut export"
            }
            ExportService.finish(app, message)
        }
        stage = result.fold(
            onSuccess = { Stage.Done(it) },
            onFailure = { Stage.Failed("The file was rendered but couldn’t be saved to your gallery. Check available storage and try again.", file) },
        )
    }

    fun leave() {
        when (val current = stage) {
            Stage.Saving, Stage.Cancelling -> Unit // Finish publishing or wait for native cancellation.
            Stage.Rendering -> if (nativeRequested) {
                // This is queued behind the start call if the user backs out as it begins.
                stage = Stage.Cancelling
                scope.launch(Threads.commands) { runCatching { cancelExport() } }
            } else {
                onClose()
            }
            is Stage.Failed -> {
                current.renderedFile?.let { file -> galleryScope.launch(Dispatchers.IO) { runCatching { file.delete() } } }
                onClose()
            }
            is Stage.Done -> onClose()
        }
    }

    val permission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) {}
    BackHandler { leave() }

    LaunchedEffect(attempt) {
        if (!photo && !askedForNotifications && android.os.Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            askedForNotifications = true
            runCatching { permission.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
        }
        val session = vm.session
        val timeline = vm.timeline
        if (session == null || timeline == null || timeline.durationUs <= 0L) {
            stage = Stage.Failed("There’s nothing to export yet.")
            return@LaunchedEffect
        }
        if (photo) {
            val size = exportSize(timeline.width, timeline.height, exportResolutionOf(vm).toUInt())
            val at = if (vm.playhead >= timeline.durationUs) vm.frameGrid.lastFrame(timeline.durationUs) else vm.playhead
            val picture = withContext(Threads.preview) {
                runCatching { session.frame(at, size[0], size[1], Motion.STILL).intoBitmap(null) }.getOrNull()
            }
            if (picture == null) {
                stage = Stage.Failed("Could not draw the current frame.")
            } else {
                cover = picture
                stage = Stage.Saving
                val uri = withContext(Dispatchers.IO) { publishPhoto(app, picture) }
                stage = if (uri != null) Stage.Done(uri) else Stage.Failed("The photo could not be saved. Check available storage and try again.")
            }
            return@LaunchedEffect
        }
        cover = withContext(Threads.preview) {
            runCatching {
                val w = 360
                val h = (w * timeline.height.toFloat() / timeline.width.toFloat()).roundToInt() / 2 * 2
                session.frame(0, w.toUInt(), h.coerceAtLeast(2).toUInt(), Motion.STILL).intoBitmap(null)
            }.getOrNull()
        }
        val res = exportResolutionOf(vm)
        val size = exportSize(timeline.width, timeline.height, res.toUInt())
        val kbps = exportKbps(vm, size[0].toInt(), size[1].toInt())
        val fps = supportedExportFps(vm.exportFps).toUInt()
        val gifSize = vm.gifSize.toUInt()
        val gifFps = vm.gifFps.toUInt()
        val name = exportName(if (gif) "gif" else "mp4")
        val out = withContext(Threads.commands) { runCatching { exportPath(name) } }.getOrElse { error ->
            stage = Stage.Failed(error.userMessage)
            return@LaunchedEffect
        }
        val listener = object : ExportListener {
            override fun onProgress(fraction: Float) {
                ExportService.progress(app, fraction)
                scope.launch { if (stage == Stage.Rendering) progress = fraction.coerceIn(0f, 1f) }
            }

            override fun onDone(path: String) {
                galleryScope.launch { saveRendered(File(path), notify = true) }
            }

            override fun onFailed(message: String, cancelled: Boolean) {
                ExportService.finish(app, if (cancelled) null else "Export failed")
                scope.launch {
                    nativeRequested = false
                    if (cancelled) onClose() else stage = Stage.Failed(message)
                }
            }
        }
        nativeRequested = true
        ExportService.start(app)
        val started = withContext(Threads.commands) {
            runCatching {
                if (gif) startGifExport(session, GifSettings(out, gifSize, gifFps), listener)
                else startExport(session, ExportSettings(res.toUInt(), fps, kbps.toUInt(), false, out), listener)
            }
        }
        started.onFailure {
            ExportService.finish(app, null)
            nativeRequested = false
            stage = Stage.Failed(it.userMessage)
        }
    }

    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(view, stage.working) {
        view.keepScreenOn = stage.working
        onDispose { view.keepScreenOn = false }
    }

    val format = if (photo) "JPEG" else if (gif) "GIF" else "MP4"
    val album = if (gif || photo) "Pictures/MaginCut" else "Movies/MaginCut"
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Palette.Panel, Palette.Black)))
            .clickable(enabled = false) {}.statusBarsPadding().navigationBarsPadding(),
    ) {
        val previewHeight = (maxHeight * .43f).coerceIn(150.dp, 330.dp)
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 6.dp, end = StudioGutter, top = 5.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                StudioIconButton(
                    LucideIcons.ChevronLeft, if (stage == Stage.Rendering) "Cancel export" else "Back to editor",
                    enabled = stage != Stage.Saving && stage != Stage.Cancelling, onClick = ::leave,
                )
                Column(Modifier.weight(1f)) {
                    StudioKicker("MAGINCUT STUDIO", color = Palette.Accent)
                    Text("Export", style = Type.Display.copy(fontSize = 24.sp, lineHeight = 27.sp))
                }
                StudioKicker(format, Modifier.clip(StudioControl).background(Palette.Card).padding(horizontal = 10.dp, vertical = 6.dp), color = Palette.Text)
            }
            Column(
                Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                    .padding(start = StudioGutter, end = StudioGutter, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val st = stage
                Box(
                    Modifier.fillMaxWidth().height(previewHeight).clip(StudioCard).background(Color.Black)
                        .border(1.dp, Palette.Divider, StudioCard), contentAlignment = Alignment.Center,
                ) {
                    val sample = cover
                    if (sample != null) {
                        Image(sample.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    } else {
                        Glyph(LucideIcons.Film, Palette.TextTertiary, size = 32.dp)
                    }
                    if (st is Stage.Done && !gif && !photo) {
                        androidx.compose.ui.viewinterop.AndroidView(
                            factory = { ctx ->
                                android.widget.VideoView(ctx).apply {
                                    setOnPreparedListener { mp ->
                                        mp.isLooping = true
                                        mp.setVolume(0f, 0f)
                                        start()
                                    }
                                    setVideoURI(st.uri)
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                            onRelease = { it.stopPlayback() },
                        )
                    }
                }
                when (st) {
                    Stage.Rendering, Stage.Saving, Stage.Cancelling -> {
                        val title = when (st) {
                            Stage.Saving -> "Saving to gallery"
                            Stage.Cancelling -> "Stopping export"
                            else -> if (photo) "Drawing your frame" else "Rendering your edit"
                        }
                        val detail = when (st) {
                            Stage.Saving -> album
                            Stage.Cancelling -> "Waiting for the renderer to stop."
                            else -> if (photo) "Preparing a JPEG of the playhead frame." else "You can leave MaginCut in the background."
                        }
                        ExportStatusCard(title, detail, Palette.Accent, LucideIcons.Download) {
                            if (!photo && st == Stage.Rendering) {
                                val part = progress.coerceIn(0f, 1f)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    StudioKicker("RENDER PROGRESS")
                                    Text("${(part * 100).roundToInt()}%", style = Type.Timecode.copy(color = Palette.Accent))
                                }
                                Spacer(Modifier.height(6.dp))
                                Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(Palette.Divider).progressSemantics(part)) {
                                    Box(Modifier.fillMaxWidth(part).height(5.dp).background(Palette.Accent))
                                }
                            } else {
                                LinearProgressIndicator(Modifier.fillMaxWidth(), color = Palette.Accent, trackColor = Palette.Divider)
                            }
                        }
                    }
                    is Stage.Done -> ExportStatusCard("Saved to MaginCut", album, Palette.Accent, LucideIcons.CircleCheck) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StudioButton("Share", Modifier.weight(1f), icon = LucideIcons.Share2) {
                                share(context, st.uri, mime).onFailure { vm.message = "Could not share the export" }
                            }
                            StudioButton("Open", Modifier.weight(1f), icon = LucideIcons.ExternalLink, primary = false) {
                                open(context, st.uri, mime).onFailure { vm.message = "No app could open this export" }
                            }
                        }
                    }
                    is Stage.Failed -> ExportStatusCard(
                        if (st.renderedFile != null) "Couldn’t save to gallery" else "Export didn’t finish",
                        st.message, Palette.Danger, LucideIcons.TriangleAlert,
                    ) {
                        StudioButton(if (st.renderedFile != null) "Retry save" else "Try again", Modifier.fillMaxWidth(), icon = LucideIcons.RotateCcw) {
                            val pending = st.renderedFile
                            if (pending != null && pending.isFile) {
                                stage = Stage.Saving
                                progress = 1f
                                galleryScope.launch { saveRendered(pending, notify = false) }
                            } else {
                                stage = Stage.Rendering
                                progress = 0f
                                attempt++
                            }
                        }
                    }
                }
            }
            val footer = Modifier.fillMaxWidth().padding(start = StudioGutter, end = StudioGutter, bottom = 10.dp)
            when (stage) {
                Stage.Rendering -> StudioButton("Cancel export", footer, primary = false, onClick = ::leave)
                is Stage.Done -> StudioButton("Back to studio", footer, primary = false, onClick = onHome)
                else -> Unit
            }
        }
    }
}

@Composable
private fun ExportStatusCard(
    title: String, detail: String, tint: Color, icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().clip(StudioCard).background(Palette.Chrome).border(1.dp, Palette.Divider, StudioCard).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(38.dp).clip(StudioControl).background(tint.copy(alpha = .14f)), contentAlignment = Alignment.Center) {
                Glyph(icon, tint, size = 20.dp)
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = Type.Display.copy(fontSize = 20.sp, lineHeight = 22.sp))
                Text(detail, style = Type.Small)
            }
        }
        content()
    }
}

/** Opens the saved file in whatever app the phone shows videos or pictures with. */
private fun open(context: Context, uri: Uri, mime: String): Result<Unit> = runCatching {
    context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
}

private fun exportName(extension: String) =
    "MaginCut_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date()) + ".$extension"

/** Publishes atomically from the gallery's perspective. Failed writes never leave an empty listing. */
private fun publishToGallery(context: Context, name: String, mime: String, pictures: Boolean, write: (OutputStream) -> Unit): Uri {
    val collection = if (pictures) MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        else MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    val folder = if (pictures) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_MOVIES
    val resolver = context.contentResolver
    val uri = requireNotNull(resolver.insert(collection, ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, mime)
        put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/MaginCut")
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    })) { "The gallery could not create a file" }
    var published = false
    try {
        requireNotNull(resolver.openOutputStream(uri)) { "The gallery could not open the output" }.use(write)
        val count = resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        check(count > 0) { "The gallery could not complete the save" }
        published = true
        return uri
    } finally {
        if (!published) runCatching { resolver.delete(uri, null, null) }
    }
}

private fun publishPhoto(context: Context, picture: Bitmap): Uri? = runCatching {
    publishToGallery(context, exportName("jpg"), "image/jpeg", pictures = true) { out ->
        check(picture.compress(Bitmap.CompressFormat.JPEG, 95, out)) { "Could not encode the frame" }
    }
}.getOrNull()

/** Retain the original render in cache until publication succeeds, so retry doesn't re-encode it. */
private fun publishRendered(context: Context, file: File, gif: Boolean): Result<Uri> = runCatching {
    check(file.isFile && file.length() > 0L) { "The rendered file is missing" }
    val uri = publishToGallery(context, file.name, if (gif) "image/gif" else "video/mp4", pictures = gif) { out ->
        file.inputStream().use { it.copyTo(out, 1 shl 16) }
    }
    runCatching { file.delete() }
    uri
}

private fun share(context: Context, uri: Uri, mime: String): Result<Unit> = runCatching {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mime
        clipData = ClipData.newUri(context.contentResolver, "MaginCut export", uri)
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, null))
}
