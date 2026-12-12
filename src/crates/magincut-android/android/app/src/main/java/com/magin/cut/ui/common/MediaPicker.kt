package com.magin.cut.ui.common

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.magin.cut.ui.Glyph
import com.magin.cut.ui.LucideIcons
import com.magin.cut.ui.Palette
import com.magin.cut.ui.StudioButton
import com.magin.cut.ui.StudioCard
import com.magin.cut.ui.StudioChoices
import com.magin.cut.ui.StudioControl
import com.magin.cut.ui.StudioGutter
import com.magin.cut.ui.StudioIconButton
import com.magin.cut.ui.StudioKicker
import com.magin.cut.ui.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What a pick may hold. */
enum class MediaKinds { VIDEO, IMAGE, BOTH }

/**
 * An open request for media: what it may hold, one or many, and where the choice goes. With
 * [onCollage], a Collage tab sits beside the first, picking two to nine photos or videos for it.
 */
class MediaRequest(
    val kinds: MediaKinds,
    val multiple: Boolean,
    val onCancel: () -> Unit,
    val onPicked: (List<Uri>) -> Unit,
    val onCollage: ((List<Uri>) -> Unit)? = null,
)

/**
 * The app's own media picker, drawn over everything while a request is open: the phone's videos
 * and photos in a grid, newest first, by album. Without leave to read them it hands over to the
 * system's picker instead.
 */
object MediaPick {
    var request by mutableStateOf<MediaRequest?>(null)

    /** The project open in the editor, whose media the picker marks as already brought in. */
    var project: String? = null

    fun open(
        kinds: MediaKinds,
        multiple: Boolean,
        onCancel: () -> Unit = {},
        onCollage: ((List<Uri>) -> Unit)? = null,
        onPicked: (List<Uri>) -> Unit,
    ) {
        request = MediaRequest(kinds, multiple, onCancel, onPicked, onCollage)
    }
}

/** A video or picture on the phone. */
private class Item(val uri: Uri, val video: Boolean, val durationMs: Long, val bucketId: Long, val bucket: String, val name: String)

/** An album: its id (null for all of them), name, how many it holds, and its newest item. */
private class Album(val id: Long?, val name: String, val count: Int, val cover: Item)

private val thumbs = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}

/** The leave the picker needs: all media, or (Android 14 on) the user's own choice of it. */
private fun permissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun canRead(context: Context): Boolean = permissions().any {
    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
}

/**
 * Whether the user let the app see only the photos and videos they chose (Android 14 on): the grid
 * then holds those alone, the ones picked for earlier projects, until they choose more.
 */
private fun limited(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < 34) return false
    fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    return granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) &&
        !granted(Manifest.permission.READ_MEDIA_VIDEO) && !granted(Manifest.permission.READ_MEDIA_IMAGES)
}

/** The phone's videos and pictures, newest first. */
private fun loadMedia(context: Context): List<Item> {
    val out = ArrayList<Item>()
    val projection = arrayOf(
        MediaStore.Files.FileColumns._ID,
        MediaStore.Files.FileColumns.MEDIA_TYPE,
        MediaStore.MediaColumns.DURATION,
        MediaStore.MediaColumns.BUCKET_ID,
        MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
        MediaStore.MediaColumns.DISPLAY_NAME,
    )
    val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE}=? OR ${MediaStore.Files.FileColumns.MEDIA_TYPE}=?"
    val args = arrayOf(
        MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
        MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
    )
    context.contentResolver.query(
        MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL),
        projection,
        selection,
        args,
        "${MediaStore.MediaColumns.DATE_ADDED} DESC",
    )?.use { c ->
        val id = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
        val type = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
        val duration = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
        val bucketId = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
        val bucket = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
        val name = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
        while (c.moveToNext()) {
            val video = c.getInt(type) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
            val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            out.add(
                Item(
                    ContentUris.withAppendedId(base, c.getLong(id)),
                    video,
                    if (c.isNull(duration)) 0L else c.getLong(duration),
                    c.getLong(bucketId),
                    c.getString(bucket) ?: "",
                    c.getString(name)?.ifBlank { null } ?: if (video) "Video" else "Photo",
                ),
            )
        }
    }
    return out
}

/** A length as the reference shows it on a tile: minutes and seconds, a part second counted whole. */
private fun clock(ms: Long): String {
    val s = (ms + 999) / 1000
    return "%02d:%02d".format(s / 60, s % 60)
}

/** Hosts the picker over the app; put once at the root. */
@Composable
fun MediaPickerHost() {
    val req = MediaPick.request ?: return
    val context = LocalContext.current
    var allowed by remember(req) { mutableStateOf(canRead(context)) }
    fun finish(uris: List<Uri>) {
        MediaPick.request = null
        if (uris.isEmpty()) req.onCancel() else req.onPicked(uris)
    }
    val many = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { finish(it) }
    val one = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { finish(listOfNotNull(it)) }
    val systemPicker: () -> Unit = {
        val type = when (req.kinds) {
            MediaKinds.VIDEO -> ActivityResultContracts.PickVisualMedia.VideoOnly
            MediaKinds.IMAGE -> ActivityResultContracts.PickVisualMedia.ImageOnly
            MediaKinds.BOTH -> ActivityResultContracts.PickVisualMedia.ImageAndVideo
        }
        if (req.multiple) many.launch(PickVisualMediaRequest(type)) else one.launch(PickVisualMediaRequest(type))
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        allowed = canRead(context)
        if (!allowed) systemPicker()
    }
    LaunchedEffect(req) { if (!allowed) ask.launch(permissions()) }
    if (allowed) key(req) {
        MediaPickerPage(req, onClose = { finish(emptyList()) }, onDone = ::finish) { uris ->
            MediaPick.request = null
            req.onCollage?.invoke(uris)
        }
    }
}

/**
 * The picker's page: an album menu and Videos and Photos tabs over a grid of the phone's media,
 * newest first. A tap on a tile's ring chooses it (numbered in the order chosen), and anywhere
 * else on it opens it large; the chosen line up in a tray over Add. A pick of one closes on the
 * first choice.
 */
@Composable
private fun MediaPickerPage(req: MediaRequest, onClose: () -> Unit, onDone: (List<Uri>) -> Unit, onCollage: (List<Uri>) -> Unit) {
    val context = LocalContext.current
    val tabs = when (req.kinds) {
        MediaKinds.VIDEO -> listOf("Videos")
        MediaKinds.IMAGE -> listOf("Photos")
        MediaKinds.BOTH -> listOf("Videos", "Photos")
    } + listOfNotNull("Collage".takeIf { req.onCollage != null })
    var tab by remember { mutableIntStateOf(0) }
    var album by remember { mutableStateOf<Long?>(null) }
    var albums by remember { mutableStateOf(false) }
    // read again once the user has chosen more of their media, or let the app see all of it
    var reads by remember { mutableIntStateOf(0) }
    var partial by remember { mutableStateOf(limited(context)) }
    val more = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        partial = limited(context)
        reads++
    }
    val all by produceState<List<Item>?>(null, reads) { value = withContext(Dispatchers.IO) { runCatching { loadMedia(context) }.getOrDefault(emptyList()) } }
    val picks = remember { mutableStateListOf<Item>() }
    val collagePicks = remember { mutableStateListOf<Item>() }
    LaunchedEffect(all) {
        val visible = all ?: return@LaunchedEffect
        val allowedUris = visible.mapTo(hashSetOf()) { it.uri }
        picks.removeAll { it.uri !in allowedUris }
        collagePicks.removeAll { it.uri !in allowedUris }
    }
    // what the open project holds already, marked on its tiles
    val imported = remember { MediaPick.project?.let { com.magin.cut.engine.Media.imported(it) }.orEmpty() }
    // a tile opened large, before it is chosen
    var previewing by remember { mutableStateOf<Item?>(null) }
    BackHandler { if (albums) albums = false else onClose() }
    val videos = tabs[tab] == "Videos"
    // the Collage tab shows photos and videos together, and picks several
    val collage = tabs[tab] == "Collage"
    val multiple = req.multiple || collage
    // Photos and videos can be added in one pass; Collage has an independent selection.
    val chosen = if (collage) collagePicks else picks
    val selectionLimit = if (collage) 9 else 50
    val shown = remember(all, collage, videos, album) {
        all.orEmpty().filter { (collage || it.video == videos) && (album == null || it.bucketId == album) }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Palette.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 6.dp, end = StudioGutter, top = 5.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            StudioIconButton(LucideIcons.X, "Close media picker", onClick = onClose)
            Column(Modifier.weight(1f)) {
                StudioKicker("ON THIS DEVICE", color = Palette.Accent)
                Text("Import media", style = Type.Display.copy(fontSize = 24.sp, lineHeight = 27.sp))
            }
            StudioIconButton(
                if (albums) LucideIcons.ChevronUp else LucideIcons.FolderOpen,
                if (albums) "Close albums" else "Browse albums", accent = albums, outlined = true,
            ) { albums = !albums }
        }
        if (tabs.size > 1) {
            StudioChoices(tabs, tab, Modifier.padding(horizontal = StudioGutter)) { next ->
                if (tab != next) {
                    album = null
                    tab = next
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = StudioGutter, end = StudioGutter, top = 10.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            val name = album?.let { id -> all?.firstOrNull { it.bucketId == id }?.bucket?.ifBlank { "Other" } ?: "Album" } ?: "Recents"
            Text(if (albums) "Albums" else name, style = Type.BodyStrong, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (all != null && !albums) {
                Text("${shown.size} ${if (shown.size == 1) "item" else "items"}", style = Type.Small)
            }
        }
        if (partial) {
            Row(
                Modifier.fillMaxWidth().padding(start = StudioGutter, end = StudioGutter, bottom = 7.dp)
                    .clip(StudioCard).background(Palette.AccentSoft).padding(horizontal = 8.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Only selected media is visible.", style = Type.Small.copy(color = Palette.Text), modifier = Modifier.weight(1f))
                StudioButton("Manage", primary = false, height = 48.dp) { more.launch(permissions()) }
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                all == null -> CircularProgressIndicator(color = Palette.Accent, modifier = Modifier.align(Alignment.Center).size(28.dp), strokeWidth = 2.dp)
                shown.isEmpty() -> Column(
                    Modifier.align(Alignment.Center).padding(StudioGutter), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Glyph(if (videos) LucideIcons.Film else LucideIcons.Image, Palette.TextTertiary, size = 27.dp)
                    Text(if (collage) "No media here" else if (videos) "No videos here" else "No photos here", style = Type.BodyStrong)
                    if (album != null) StudioButton("Show recents", primary = false) { album = null }
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(88.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = StudioGutter, end = StudioGutter, top = 2.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    items(shown, key = { it.uri.toString() }) { item ->
                        val place = chosen.indexOfFirst { it.uri == item.uri }
                        Tile(
                            item, place, imported = item.uri.toString() in imported,
                            canPick = !multiple || place >= 0 || chosen.size < selectionLimit,
                            onOpen = { previewing = item },
                        ) {
                            when {
                                !multiple -> onDone(listOf(item.uri))
                                place >= 0 -> chosen.removeAt(place)
                                chosen.size < selectionLimit -> chosen.add(item)
                            }
                        }
                    }
                }
            }
            if (albums) {
                AlbumList(all.orEmpty().filter { collage || it.video == videos }, album) { id ->
                    album = id
                    albums = false
                }
            }
        }
        if (multiple) {
            Column(Modifier.fillMaxWidth().background(Palette.Chrome)) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Divider))
                if (chosen.isNotEmpty()) {
                    LazyRow(
                        Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(start = StudioGutter, end = StudioGutter, top = 9.dp, bottom = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        items(chosen.toList(), key = { it.uri.toString() }) { item ->
                            Box(
                                Modifier.size(56.dp).clip(StudioControl).semantics { contentDescription = "Remove ${item.name}" }
                                    .clickable(role = Role.Button) { chosen.remove(item) },
                            ) {
                                Thumb(item, Modifier.fillMaxSize())
                                Box(
                                    Modifier.align(Alignment.TopEnd).padding(3.dp).size(18.dp).background(Palette.Chrome, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) { Glyph(LucideIcons.X, Palette.Text, size = 12.dp) }
                            }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = StudioGutter, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    val status = when {
                        collage -> "${chosen.size} selected · Choose 2–9"
                        chosen.size >= selectionLimit -> "${chosen.size} selected · Limit reached"
                        chosen.isEmpty() -> "Select media"
                        else -> "${chosen.size} selected"
                    }
                    Text(status, style = Type.Small, modifier = Modifier.weight(1f))
                    StudioButton("Add", icon = LucideIcons.Plus, enabled = chosen.size >= (if (collage) 2 else 1)) {
                        if (collage) onCollage(chosen.map { it.uri }) else onDone(chosen.map { it.uri })
                    }
                }
            }
        }
    }
    previewing?.let { item ->
        val place = chosen.indexOfFirst { it.uri == item.uri }
        MediaPreview(
            item, place, multiple,
            canPick = place >= 0 || chosen.size < selectionLimit,
            canApply = (!collage || chosen.size + (if (place < 0) 1 else 0) >= 2) && (!multiple || place >= 0 || chosen.size < selectionLimit),
            onClose = { previewing = null },
            onPick = { if (place >= 0) chosen.removeAt(place) else if (chosen.size < selectionLimit) chosen.add(item) },
            onAdd = {
                previewing = null
                if (!multiple) {
                    onDone(listOf(item.uri))
                } else {
                    if (place < 0 && chosen.size < selectionLimit) chosen.add(item)
                    if (!collage) onDone(chosen.map { it.uri }) else if (chosen.size >= 2) onCollage(chosen.map { it.uri })
                }
            },
        )
    }
}

private fun shadowed(size: Int) = Type.Small.copy(
    color = Color.White,
    fontSize = size.sp,
    shadow = Shadow(Color(0x99000000), blurRadius = 3f),
)

/**
 * One tile: the picture, its length for a video, and a ring that fills with its number when chosen.
 * The ring chooses it; anywhere else opens it large first, as the reference's picker does.
 */
@Composable
private fun Tile(item: Item, place: Int, imported: Boolean, canPick: Boolean, onOpen: () -> Unit, onPick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().aspectRatio(1f).clip(StudioControl).semantics { contentDescription = "Preview ${item.name}" }
            .clickable(role = Role.Button, onClick = onOpen),
    ) {
        Thumb(item, Modifier.fillMaxSize())
        if (place >= 0) {
            Box(Modifier.fillMaxSize().background(Palette.AccentSoft.copy(alpha = .45f)).border(2.dp, Palette.Accent, StudioControl))
        }
        // already in the project, as the reference marks it
        if (imported) {
            Text(
                "Imported",
                style = Type.Small.copy(color = Color.White, fontSize = 10.sp),
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 4.dp, bottom = if (item.video) 20.dp else 4.dp).clip(RoundedCornerShape(3.dp))
                    .background(Color(0x99000000)).padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
        if (item.video) {
            Text(clock(item.durationMs), style = shadowed(12), modifier = Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 4.dp))
        }
        // the ring, with room round it for a thumb
        Box(
            Modifier.align(Alignment.TopEnd).size(46.dp)
                .semantics { contentDescription = if (place >= 0) "Remove ${item.name} from selection" else "Select ${item.name}" }
                .clickable(enabled = canPick, role = Role.Button, onClick = onPick),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(20.dp).clip(CircleShape)
                    .background(if (place >= 0) Palette.Accent else Palette.Black.copy(alpha = .55f))
                    .then(if (place >= 0) Modifier else Modifier.border(1.5.dp, Color.White, CircleShape)),
                contentAlignment = Alignment.Center,
            ) {
                if (place >= 0) Text("${place + 1}", style = Type.Small.copy(color = Palette.OnAccent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold))
            }
        }
    }
}

/**
 * A picture or video of the phone's, large over the picker: a photo shown whole, a video playing
 * (the media volume is the phone's). The ring at the top chooses it, Add takes what is chosen.
 */
@Composable
private fun MediaPreview(
    item: Item, place: Int, multiple: Boolean, canPick: Boolean, canApply: Boolean,
    onClose: () -> Unit, onPick: () -> Unit, onAdd: () -> Unit,
) {
    val context = LocalContext.current
    androidx.activity.compose.BackHandler(onBack = onClose)
    val picture by produceState<android.graphics.Bitmap?>(null, item.uri) {
        value = withContext(Dispatchers.IO) { runCatching { context.contentResolver.loadThumbnail(item.uri, Size(1080, 1920), null) }.getOrNull() }
    }
    Box(Modifier.fillMaxSize().background(Color.Black).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}) {
        if (item.video) {
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { ctx ->
                    android.widget.VideoView(ctx).apply {
                        setVideoURI(item.uri)
                        setOnPreparedListener { player -> player.isLooping = true; start() }
                    }
                },
                onRelease = { it.stopPlayback() },
                modifier = Modifier.align(Alignment.Center).fillMaxWidth(),
            )
        } else {
            picture?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
        }
        Row(
            Modifier.fillMaxWidth().background(Palette.Black.copy(alpha = .86f)).statusBarsPadding()
                .heightIn(min = 52.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StudioIconButton(LucideIcons.ChevronLeft, "Back to media", onClick = onClose)
            Text(item.name, style = Type.BodyStrong, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (multiple) {
                Box(
                    Modifier.size(48.dp).semantics { contentDescription = if (place >= 0) "Remove from selection" else "Select" }
                        .clickable(enabled = canPick, role = Role.Button, onClick = onPick),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(24.dp).clip(CircleShape)
                            .then(if (place >= 0) Modifier.background(Palette.Accent) else Modifier.border(1.5.dp, Color.White, CircleShape)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (place >= 0) Text("${place + 1}", style = Type.Small.copy(color = Palette.OnAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold))
                    }
                }
            }
        }
        StudioButton(
            "Add", Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(StudioGutter),
            icon = LucideIcons.Plus, enabled = canApply, onClick = onAdd,
        )
    }
}

/** A thumbnail from the phone's media store, kept in memory once made. */
@Composable
private fun Thumb(item: Item, modifier: Modifier) {
    val context = LocalContext.current
    val key = item.uri.toString()
    val picture by produceState(thumbs.get(key), key) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.loadThumbnail(item.uri, Size(240, 240), null) }.getOrNull()?.also { thumbs.put(key, it) }
            }
        }
    }
    Box(modifier.background(Palette.Card)) {
        picture?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}

/** The albums of [items], all of them first, as a list over the grid. */
@Composable
private fun AlbumList(items: List<Item>, current: Long?, onChoose: (Long?) -> Unit) {
    val list = remember(items) {
        val groups = items.groupBy { it.bucketId }
        buildList {
            items.firstOrNull()?.let { add(Album(null, "Recents", items.size, it)) }
            groups.forEach { (id, group) -> add(Album(id, group.first().bucket.ifEmpty { "Other" }, group.size, group.first())) }
        }
    }
    LazyColumn(
        Modifier.fillMaxSize().background(Palette.Black),
        contentPadding = PaddingValues(horizontal = StudioGutter, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(list, key = { it.id?.let { id -> "album-$id" } ?: "recents" }) { a ->
            Row(
                Modifier.fillMaxWidth().clip(StudioCard).background(if (a.id == current) Palette.AccentSoft else Palette.Card)
                    .clickable(role = Role.Button) { onChoose(a.id) }.padding(8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Thumb(a.cover, Modifier.size(52.dp).clip(StudioControl))
                Column(Modifier.weight(1f)) {
                    Text(a.name, style = Type.BodyStrong.copy(color = if (a.id == current) Palette.Accent else Palette.Text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${a.count} ${if (a.count == 1) "item" else "items"}", style = Type.Small)
                }
                Glyph(if (a.id == current) LucideIcons.Check else LucideIcons.ChevronRight, if (a.id == current) Palette.Accent else Palette.TextTertiary, size = 16.dp)
            }
        }
    }
}
