package app.vibo.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vibo.data.ViboModel
import app.vibo.ui.theme.ViboCoral
import app.vibo.ui.theme.ViboMuted
import app.vibo.ui.theme.ViboStroke
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val StoryHot = Brush.sweepGradient(
    listOf(Color(0xFFF58529), Color(0xFFDD2A7B), Color(0xFF8134AF), Color(0xFFF58529)),
)

@Composable
fun StoryStrip(model: ViboModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val jpeg = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
                    ?.let { storyJpeg(it) }
            }
            if (jpeg != null) model.postStory(jpeg) else model.ping("story_fail")
        }
    }
    LaunchedEffect(Unit) { model.refreshStories() }
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.clickable {
                pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
        ) {
            Box(
                Modifier.size(64.dp).clip(CircleShape).border(1.dp, ViboStroke, CircleShape),
                contentAlignment = Alignment.Center,
            ) { ViboText("+", size = 22.sp, weight = FontWeight.Bold) }
            ViboText(model.text("story_add"), size = 11.sp, color = ViboMuted)
        }
        val rings = model.storyRings()
        val ringIds = rings.map { it.userId }.toSet()
        rings.forEach { ring ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.width(68.dp).clickable { model.openStories(ring.userId) },
            ) {
                Box(
                    Modifier.size(68.dp).clip(CircleShape).background(if (ring.hot) StoryHot else Brush.linearGradient(listOf(ViboStroke, ViboStroke))),
                    contentAlignment = Alignment.Center,
                ) {
                    Face(model, ring.userId, ring.name, Modifier.size(60.dp).clip(CircleShape), 16.sp)
                }
                ViboText(if (ring.mine) model.text("story_yours") else ring.name, size = 11.sp, maxLines = 1)
            }
        }
        model.feed().filter { it.id !in ringIds }.forEach { who ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.width(68.dp).clickable { model.openPeek(who) },
            ) {
                Face(model, who, Modifier.size(64.dp).clip(CircleShape), 16.sp)
                ViboText(who.name, size = 11.sp, maxLines = 1)
            }
        }
    }
}

@Composable
fun StoryScreen(model: ViboModel) {
    val item = model.watchingStory()
    val ring = model.storyRings().firstOrNull { it.userId == item?.userId }
    val items = ring?.items.orEmpty()
    val index = items.indexOfFirst { it.id == item?.id }.coerceAtLeast(0)
    val bytes = item?.id?.let { model.storyPhoto(it) }
    val bitmap = remember(bytes) {
        bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
    }
    LaunchedEffect(item?.id) {
        model.wantStoryPhoto(item?.id.orEmpty())
        delay(5_000)
        model.storyStep(1)
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (bitmap != null) {
            Image(bitmap, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
        Row(Modifier.fillMaxSize()) {
            Box(
                Modifier.weight(1f).fillMaxHeight().pointerInput(item?.id) {
                    detectTapGestures { model.storyStep(-1) }
                },
            )
            Box(
                Modifier.weight(2f).fillMaxHeight().pointerInput(item?.id) {
                    detectTapGestures { model.storyStep(1) }
                },
            )
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                items.forEachIndexed { slot, _ ->
                    Box(
                        Modifier.weight(1f).height(2.dp).clip(CircleShape)
                            .background(if (slot <= index) Color.White else Color.White.copy(alpha = 0.28f)),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item != null) {
                    Face(model, item.userId, item.name, Modifier.size(36.dp).clip(CircleShape), 14.sp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        ViboText(if (item.mine) model.text("story_yours") else item.name, size = 14.sp, weight = FontWeight.SemiBold)
                        ViboText(storyAge(item.createdAt), size = 11.sp, color = Color.White.copy(alpha = 0.75f))
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }
                Box(
                    Modifier.size(36.dp).clip(CircleShape).clickable { model.back() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Close, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.clip(CircleShape).clickable { model.toggleStoryLike() }.padding(12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            if (item?.liked == true) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = model.text("like"),
                            tint = if (item?.liked == true) ViboCoral else Color.White,
                            modifier = Modifier.size(26.dp),
                        )
                        if ((item?.likes ?: 0) > 0) {
                            ViboText("${item?.likes}", size = 14.sp, weight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

private fun storyAge(created: Int): String {
    val seconds = maxOf(0, ((System.currentTimeMillis() / 1000L) - created).toInt())
    if (seconds < 60) return "1dk"
    if (seconds < 3600) return "${seconds / 60}dk"
    return "${maxOf(1, seconds / 3600)}sa"
}
