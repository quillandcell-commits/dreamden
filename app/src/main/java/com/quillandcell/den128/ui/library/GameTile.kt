package com.quillandcell.den128.ui.library

import com.quillandcell.den128.ui.common.Pad
import com.quillandcell.den128.ui.common.onControllerButton
import com.quillandcell.den128.ui.common.focusOutline
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import android.graphics.BitmapFactory
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.quillandcell.den128.domain.Playtime
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quillandcell.den128.data.db.GameWithDiscs

/** Library tile: the game's cover, or a tile in the app's own colours with the title on it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GameTile(g: GameWithDiscs, onPlay: () -> Unit, onLongPress: () -> Unit, modifier: Modifier = Modifier) {
    val title = g.game.title
    Card(
        modifier.focusOutline(12)
            .onControllerButton(Pad.Y, onLongPress)   // Y = Game options, the controller's long-press
            .combinedClickable(onClick = onPlay, onClickLabel = "Play", onLongClick = onLongPress, onLongClickLabel = "Game options"),
    ) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))) {
                val cover = rememberCover(g.game.coverPath)
                CoverArt(title, cover, Modifier.fillMaxSize())
                if (g.game.discCount > 1) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.55f), shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
                    ) {
                        Text("${g.game.discCount} discs", color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                }
                if (g.game.favorite) {
                    Icon(Icons.Filled.Star, contentDescription = "Favorite", tint = Color(0xFFFFC94D),
                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
                }
            }
            Column(Modifier.padding(10.dp)) {
                Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                val played = Playtime.format(g.game.playTimeSec)
                Text(listOf(formatLabel(g), played).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.labelSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** One line of the list view: small cover, title, format and when it was last played. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GameRow(g: GameWithDiscs, onPlay: () -> Unit, onLongPress: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        modifier.fillMaxWidth().focusOutline(12)
            .onControllerButton(Pad.Y, onLongPress)
            .combinedClickable(onClick = onPlay, onClickLabel = "Play", onLongClick = onLongPress, onLongClickLabel = "Game options"),
    ) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CoverArt(g.game.title, rememberCover(g.game.coverPath), Modifier.size(60.dp).clip(RoundedCornerShape(8.dp)), small = true)
            Column(Modifier.weight(1f)) {
                Text(g.game.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                val parts = listOf(formatLabel(g), if (g.game.discCount > 1) "${g.game.discCount} discs" else "", lastPlayed(g.game.lastPlayedAt))
                Text(parts.filter { it.isNotEmpty() }.joinToString(" · "), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (g.game.favorite) Icon(Icons.Filled.Star, contentDescription = "Favorite", tint = Color(0xFFE9A531), modifier = Modifier.padding(end = 6.dp))
        }
    }
}

private fun formatLabel(g: GameWithDiscs) = g.orderedDiscs.firstOrNull()?.fileName?.substringAfterLast('.', "")?.uppercase() ?: ""

private fun lastPlayed(at: Long?): String {
    if (at == null) return "Not played yet"
    val now = System.currentTimeMillis()
    return if (now - at < DateUtils.MINUTE_IN_MILLIS) "Played just now"
        else "Played " + DateUtils.getRelativeTimeSpanString(at, now, DateUtils.MINUTE_IN_MILLIS).toString().replaceFirstChar { it.lowercase() }
}

/** The cover if there is one, else a drawn tile. */
@Composable
fun CoverArt(title: String, cover: ImageBitmap?, modifier: Modifier = Modifier, small: Boolean = false) {
    if (cover != null) {
        // Nearly square covers fill the tile; tall or wide ones are shown whole.
        val ratio = cover.width.toFloat() / cover.height.coerceAtLeast(1)
        Image(cover, contentDescription = null, contentScale = if (ratio in 0.8f..1.4f) ContentScale.Crop else ContentScale.Fit,
            modifier = modifier.background(Color(0xFF0B2A30)))
    } else PlaceholderTile(title, modifier, small)
}

/** Teal and gold, like the app's icon: [top, bottom, accent]. The title picks one, so a game always looks the same. */
private val TILE_COLORS = listOf(
    listOf(Color(0xFF1F6A73), Color(0xFF0F3D44), Color(0xFFE9A531)),
    listOf(Color(0xFF17525F), Color(0xFF0A2A3A), Color(0xFF7FD1C7)),
    listOf(Color(0xFF2C7A6B), Color(0xFF103F3B), Color(0xFFF4CF7A)),
    listOf(Color(0xFFB97A1E), Color(0xFF5A3A12), Color(0xFFFFE2A6)),
    listOf(Color(0xFF2A5B7C), Color(0xFF10293F), Color(0xFFE9A531)),
    listOf(Color(0xFF3B6F5A), Color(0xFF16352D), Color(0xFFB9E3C6)),
)

@Composable
private fun PlaceholderTile(title: String, modifier: Modifier, small: Boolean) {
    val c = TILE_COLORS[(title.lowercase().hashCode() and 0x7fffffff) % TILE_COLORS.size]
    Box(
        modifier.background(Brush.verticalGradient(listOf(c[0], c[1]))).drawBehind {
            // a disc rising from the corner
            val r = size.minDimension * 0.62f
            val at = Offset(size.width * 0.92f, size.height * 0.98f)
            drawCircle(Color.White.copy(alpha = 0.07f), r, at)
            drawCircle(c[2].copy(alpha = 0.35f), r, at, style = Stroke(size.minDimension * 0.012f))
            drawCircle(c[2].copy(alpha = 0.22f), r * 0.66f, at, style = Stroke(size.minDimension * 0.008f))
            drawCircle(c[1], r * 0.2f, at)
            drawCircle(c[2].copy(alpha = 0.6f), r * 0.2f, at, style = Stroke(size.minDimension * 0.012f))
        },
    ) {
        if (small) Text(initials(title), color = Color.White.copy(alpha = 0.95f), fontSize = 20.sp, fontWeight = FontWeight.Black,
            modifier = Modifier.align(Alignment.Center).clearAndSetSemantics {})
        else Column(Modifier.align(Alignment.TopStart).padding(14.dp).clearAndSetSemantics {}) {   // the title is read out below the tile
            Box(Modifier.width(26.dp).height(3.dp).background(c[2], RoundedCornerShape(2.dp)))
            Text(shortTitle(title), color = Color.White, fontWeight = FontWeight.Bold, maxLines = 4, overflow = TextOverflow.Ellipsis,
                fontSize = if (shortTitle(title).length > 24) 16.sp else 20.sp, lineHeight = if (shortTitle(title).length > 24) 19.sp else 23.sp,
                modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** Decodes a cover off the main thread (small, already scaled down when it was stored). */
@Composable
fun rememberCover(path: String?): ImageBitmap? {
    val bmp by produceState<ImageBitmap?>(null, path) {
        value = path?.let { p -> withContext(Dispatchers.IO) { BitmapFactory.decodeFile(p)?.asImageBitmap() } }
    }
    return bmp
}

/** Without "(USA) (En,Fr)" and the like. */
private fun shortTitle(title: String) = title.replace(Regex("""\(.*?\)|\[.*?]"""), " ").replace(Regex("""\s{2,}"""), " ").trim().ifEmpty { title }

private fun initials(title: String): String {
    val words = shortTitle(title).split(Regex("""[\s:\-_]+""")).filter { it.isNotBlank() && it[0].isLetterOrDigit() }
    return words.take(2).joinToString("") { it.take(1).uppercase() }.ifEmpty { "?" }
}
