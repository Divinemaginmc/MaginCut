package com.magin.cut.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.magin.cut.R
import com.magin.cut.core.ProjectSummary
import com.magin.cut.engine.clock
import com.magin.cut.ui.Glyph
import com.magin.cut.ui.LucideIcons
import com.magin.cut.ui.Palette
import com.magin.cut.ui.StudioButton
import com.magin.cut.ui.StudioCard
import com.magin.cut.ui.StudioControl
import com.magin.cut.ui.StudioDragHandle
import com.magin.cut.ui.StudioGutter
import com.magin.cut.ui.StudioIconButton
import com.magin.cut.ui.StudioKicker
import com.magin.cut.ui.StudioMark
import com.magin.cut.ui.StudioSheet
import com.magin.cut.ui.Type

private val PosterShape = RoundedCornerShape(22.dp)
private val ToolTints = listOf(Palette.Accent, Palette.Lilac, Palette.Sky, Palette.Marker)

@Composable
internal fun StudioLanding(
    projects: List<ProjectSummary>?,
    shortcuts: List<Shortcut>,
    onNewVideo: () -> Unit,
    onEditPhoto: () -> Unit,
    onShortcut: (Shortcut) -> Unit,
    onOpen: (ProjectSummary) -> Unit,
    onAllProjects: () -> Unit,
    onAllTools: () -> Unit,
    onSearch: () -> Unit,
) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = StudioGutter, end = StudioGutter, top = 7.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            StudioMark(Modifier.size(38.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.app_name), style = Type.Display.copy(fontSize = 24.sp, lineHeight = 26.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                StudioKicker("MOTION STUDIO")
            }
            StudioIconButton(LucideIcons.Search, "Search projects", outlined = true, onClick = onSearch)
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item(key = "poster") {
                StudioPoster()
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = StudioGutter, vertical = 11.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    StudioButton("New project", Modifier.weight(1.22f), icon = LucideIcons.Plus, onClick = onNewVideo)
                    StudioButton("Edit photo", Modifier.weight(1f), icon = LucideIcons.Image, primary = false, onClick = onEditPhoto)
                }
            }
            item(key = "workspace") {
                Spacer(Modifier.height(9.dp))
                val latest = projects?.firstOrNull()
                SectionHeading(if (latest == null) "Your projects" else "Continue editing", "Projects", onAllProjects)
                when {
                    projects == null -> Box(Modifier.fillMaxWidth().height(82.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(21.dp), color = Palette.Accent, strokeWidth = 2.dp)
                    }
                    latest == null -> EmptyProjects(onNewVideo)
                    else -> ResumeDraft(latest) { onOpen(latest) }
                }
            }
            item(key = "tools") {
                Spacer(Modifier.height(16.dp))
                SectionHeading("Quick tools", "All tools", onAllTools)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = StudioGutter),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(shortcuts.take(4), key = { it.id }) { tool ->
                        val tint = ToolTints[shortcuts.indexOf(tool).coerceAtLeast(0) % ToolTints.size]
                        QuickTool(tool, tint) { onShortcut(tool) }
                    }
                }
            }
            if (projects != null && projects.size > 1) item(key = "recent") {
                Spacer(Modifier.height(16.dp))
                SectionHeading("Recent drafts", "View all", onAllProjects)
                LazyRow(contentPadding = PaddingValues(horizontal = StudioGutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(projects.drop(1).take(8), key = { it.path }) { project -> RecentDraft(project) { onOpen(project) } }
                }
            }
        }
    }
}

@Composable
private fun StudioPoster() {
    Box(
        Modifier.fillMaxWidth().padding(horizontal = StudioGutter).clip(PosterShape)
            .background(Palette.Chrome).border(1.dp, Color.White.copy(alpha = .16f), PosterShape),
    ) {
        Image(
            painterResource(R.drawable.studio_ridgeline), contentDescription = null,
            modifier = Modifier.matchParentSize(), alignment = Alignment.CenterEnd, contentScale = ContentScale.Crop,
        )
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(.0f to Color(0xEF0B1618), .56f to Color(0xB6142224), 1f to Color(0x12101718))))
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(.36f to Color.Transparent, 1f to Color(0xB4091517))))
        Canvas(Modifier.matchParentSize()) {
            val inset = 12.dp.toPx()
            val line = 13.dp.toPx()
            val green = Palette.Accent.copy(alpha = .86f)
            for (top in listOf(true, false)) {
                val y = if (top) inset else size.height - inset
                val x = size.width - inset
                drawLine(green, Offset(x - line, y), Offset(x, y), 1.dp.toPx())
                drawLine(green, Offset(x, y), Offset(x, y + if (top) line else -line), 1.dp.toPx())
            }
        }
        Column(
            Modifier.fillMaxWidth().heightIn(min = 198.dp).padding(start = 17.dp, end = 20.dp, top = 19.dp, bottom = 19.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Box(Modifier.size(6.dp).background(Palette.Accent, CircleShape))
                StudioKicker("CREATE ON DEVICE", color = Palette.Accent)
            }
            Spacer(Modifier.height(10.dp))
            Text("Make the\nmoment move.", style = Type.Display.copy(color = Color.White, fontSize = 39.sp, lineHeight = 40.sp, letterSpacing = (-1.5).sp))
            Spacer(Modifier.height(7.dp))
            Text("A studio for your next cut.", style = Type.Small.copy(color = Color(0xFFE1EDE8), fontSize = 13.sp))
        }
    }
}

@Composable
private fun SectionHeading(title: String, action: String, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = StudioGutter), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = Type.Display.copy(fontSize = 21.sp, lineHeight = 23.sp), modifier = Modifier.weight(1f))
        Row(
            Modifier.heightIn(min = 44.dp).clip(StudioControl).clickable(role = Role.Button, onClick = onAction).padding(start = 9.dp, end = 3.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(action, style = Type.Small.copy(color = Palette.Accent))
            Glyph(LucideIcons.ChevronRight, Palette.Accent, size = 14.dp)
        }
    }
}

@Composable
private fun EmptyProjects(onCreate: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = StudioGutter).clip(StudioCard).background(Palette.Chrome)
            .border(1.dp, Palette.Divider, StudioCard).clickable(role = Role.Button, onClick = onCreate).padding(11.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        StudioToolGlyph(LucideIcons.FolderOpen, Palette.Accent)
        Column(Modifier.weight(1f)) {
            Text("Your first cut goes here", style = Type.BodyStrong)
            Text("Drafts save on this device.", style = Type.Small)
        }
        Glyph(LucideIcons.ChevronRight, Palette.TextTertiary, size = 17.dp)
    }
}

@Composable
private fun ResumeDraft(project: ProjectSummary, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = StudioGutter).clip(StudioCard).background(Palette.Chrome)
            .border(1.dp, Palette.Divider, StudioCard).clickable(role = Role.Button, onClick = onClick).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        ProjectThumb(project, Modifier.size(86.dp, 61.dp), showDuration = false)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            StudioKicker("LAST EDITED", color = Palette.Accent)
            Text(project.name.ifBlank { "Untitled project" }, style = Type.BodyStrong, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(clock(project.durationUs), style = Type.Timecode.copy(color = Palette.TextSecondary, fontSize = 11.sp))
        }
        Box(Modifier.size(33.dp).clip(CircleShape).background(Palette.AccentSoft), contentAlignment = Alignment.Center) {
            Glyph(LucideIcons.ChevronRight, Palette.Accent, size = 17.dp)
        }
    }
}

@Composable
private fun ProjectThumb(project: ProjectSummary, modifier: Modifier, showDuration: Boolean = true) {
    val cover = rememberCover(project)
    Box(modifier.clip(RoundedCornerShape(9.dp)).background(Palette.Card), contentAlignment = Alignment.Center) {
        if (cover != null) {
            Image(cover.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Glyph(LucideIcons.Clapperboard, Palette.TextTertiary, size = 23.dp)
        }
        if (showDuration) Text(
            clock(project.durationUs), style = Type.Timecode.copy(fontSize = 10.sp),
            modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp).clip(RoundedCornerShape(5.dp))
                .background(Color.Black.copy(alpha = .76f)).padding(horizontal = 5.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun RecentDraft(project: ProjectSummary, onClick: () -> Unit) {
    Column(
        Modifier.width(142.dp).clip(StudioCard).background(Palette.Chrome).border(1.dp, Palette.Divider, StudioCard)
            .clickable(role = Role.Button, onClick = onClick).padding(6.dp),
    ) {
        ProjectThumb(project, Modifier.fillMaxWidth().height(74.dp))
        Text(project.name.ifBlank { "Untitled" }, style = Type.BodyStrong, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 3.dp, vertical = 7.dp))
    }
}

@Composable
internal fun StudioToolGlyph(icon: ImageVector, tint: Color) {
    Box(Modifier.size(37.dp).clip(RoundedCornerShape(11.dp)).background(tint.copy(alpha = .14f)), contentAlignment = Alignment.Center) {
        Glyph(icon, tint, size = 18.dp)
    }
}

@Composable
private fun QuickTool(tool: Shortcut, tint: Color, onClick: () -> Unit) {
    Column(
        Modifier.width(141.dp).heightIn(min = 110.dp).clip(StudioCard)
            .background(Brush.verticalGradient(listOf(tint.copy(alpha = .11f), Palette.Chrome)))
            .border(1.dp, Palette.Divider, StudioCard).clickable(role = Role.Button, onClick = onClick)
            .padding(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            StudioToolGlyph(tool.icon, tint)
            Glyph(LucideIcons.ChevronRight, Palette.TextTertiary, size = 13.dp)
        }
        Spacer(Modifier.height(7.dp))
        Text(tool.label, style = Type.BodyStrong.copy(fontSize = 13.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(tool.description, style = Type.Small.copy(fontSize = 11.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CreatorToolsSheet(shortcuts: List<Shortcut>, onClose: () -> Unit, onTool: (Shortcut) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val words = query.trim()
    val shown = shortcuts.filter { it.label.contains(words, ignoreCase = true) || it.description.contains(words, ignoreCase = true) }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = StudioSheet, containerColor = Palette.Panel, contentColor = Palette.Text,
        dragHandle = { StudioDragHandle() },
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = StudioGutter, end = 10.dp, top = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                StudioKicker("CREATE SOMETHING", color = Palette.Accent)
                Text("Creator tools", style = Type.Display)
            }
            StudioIconButton(LucideIcons.X, "Close creator tools", onClick = onClose)
        }
        OutlinedTextField(
            value = query, onValueChange = { query = it }, singleLine = true,
            label = { Text("Find a tool") },
            leadingIcon = { Glyph(LucideIcons.Search, Palette.TextSecondary, size = 19.dp) },
            shape = StudioControl, modifier = Modifier.fillMaxWidth().padding(horizontal = StudioGutter, vertical = 9.dp),
        )
        LazyColumn(
            Modifier.fillMaxWidth().heightIn(max = 436.dp),
            contentPadding = PaddingValues(start = StudioGutter, end = StudioGutter, top = 2.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (shown.isEmpty()) item {
                Text("No tools match your search.", style = Type.Small, modifier = Modifier.padding(vertical = 23.dp))
            }
            items(shown, key = { it.id }) { tool ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(StudioCard).background(Palette.Chrome)
                        .clickable(role = Role.Button) { onTool(tool) }.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    StudioToolGlyph(tool.icon, ToolTints[shortcuts.indexOf(tool).coerceAtLeast(0) % ToolTints.size])
                    Column(Modifier.weight(1f)) {
                        Text(tool.label, style = Type.BodyStrong)
                        Text(tool.description, style = Type.Small)
                    }
                    Glyph(LucideIcons.ChevronRight, Palette.TextTertiary, size = 16.dp)
                }
            }
        }
    }
}
