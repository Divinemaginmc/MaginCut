package com.magin.cut.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.magin.cut.R

/** Space Grotesk is already bundled with the editing engine. This copy is an Android UI resource. */
val StudioDisplay = FontFamily(Font(R.font.magin_display, FontWeight.Bold))

private val Blades = listOf(
    "M5 22.6 10.3 9.4h3.7l4.1 6.3-2.4 3.5-3.4-5.2-3.4 8.6H5Z",
    "M14.6 22.6 23.1 9.4H27l-4.5 13.2h-3.8l2.5-7.2-4.6 7.2h-2Z",
)

private fun ease(t: Float): Float {
    val remaining = 1f - t.coerceIn(0f, 1f)
    return 1f - remaining * remaining * remaining
}

/** The two cuts slide into place independently, then a light passes over the mark. */
@Composable
fun StudioMark(modifier: Modifier = Modifier.size(36.dp), progress: Float = 1f) {
    val paths = remember { Blades.map { PathParser().parsePathString(it).toPath() } }
    val plate = remember { Path().apply { addRoundRect(RoundRect(0f, 0f, 32f, 32f, CornerRadius(8f))) } }
    Canvas(modifier) {
        val plateProgress = ease(progress / .48f)
        val unit = size.minDimension / 32f * (.82f + .18f * plateProgress)
        val anchor = center
        translate(anchor.x - 16f * unit, anchor.y - 16f * unit) {
            scale(unit, unit, pivot = Offset.Zero) {
                clipPath(plate) {
                    drawRect(Palette.Accent, size = Size(32f, 32f), alpha = plateProgress)
                    paths.forEachIndexed { i, path ->
                        val p = ease((progress - (.10f + i * .09f)) / .55f)
                        val side = if (i == 0) -1f else 1f
                        translate(side * 24f * (1f - p), -side * 10f * (1f - p)) {
                            drawPath(path, Palette.OnAccent, alpha = plateProgress)
                        }
                    }
                    if (progress in 0.36f..0.99f) {
                        val x = -36f + 88f * (progress - .36f) / .63f
                        drawRect(
                            Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = .45f), Color.Transparent), Offset(x, 0f), Offset(x + 12f, 7f)),
                            size = Size(32f, 32f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StudioSplash(progress: Float, waiting: Boolean) {
    Box(Modifier.fillMaxSize().background(Palette.Black), contentAlignment = Alignment.Center) {
        if (progress > 0f) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(Brush.radialGradient(listOf(Color(0xFF234238).copy(alpha = .75f * ease(progress)), Palette.Black), center, size.minDimension * .64f))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            StudioMark(Modifier.size(84.dp), progress)
            Spacer(Modifier.height(20.dp))
            val words = ease((progress - .42f) / .52f)
            Text(
                stringResource(R.string.app_name),
                style = TextStyle(fontFamily = StudioDisplay, fontWeight = FontWeight.Bold, color = Palette.Text.copy(alpha = words), fontSize = 38.sp, letterSpacing = (-1).sp),
            )
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.brand_tagline), style = Type.Tiny.copy(color = Palette.Accent.copy(alpha = words), letterSpacing = 2.2.sp))
            Spacer(Modifier.height(24.dp))
            if (waiting && progress >= 1f) {
                CircularProgressIndicator(Modifier.size(16.dp), color = Palette.Accent, strokeWidth = 1.5.dp)
                Spacer(Modifier.height(8.dp))
                Text("Preparing your workspace…", style = Type.Small)
            } else {
                Spacer(Modifier.height(42.dp))
            }
        }
    }
}
