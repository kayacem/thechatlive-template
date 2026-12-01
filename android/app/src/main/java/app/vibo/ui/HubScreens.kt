package app.vibo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vibo.data.Screen
import app.vibo.data.ViboModel
import app.vibo.ui.theme.ViboCoral
import app.vibo.ui.theme.ViboDim
import app.vibo.ui.theme.ViboGradient
import app.vibo.ui.theme.ViboGreen
import app.vibo.ui.theme.ViboMuted
import app.vibo.ui.theme.ViboStroke
import app.vibo.ui.theme.ViboViolet

@Composable
fun FeedScreen(model: ViboModel) {
    val people = model.feed()
    val lanes = model.feedLanes()
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ViboLogo(mark = 28.dp, wordSize = 22.sp, modifier = Modifier.weight(1f))
            VisitBell(model)
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            lanes.forEach { lane ->
                val on = model.state.lane == lane
                ViboText(
                    model.laneLabel(lane),
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (on) Color.White else Color.White.copy(alpha = 0.08f))
                        .clickable { model.setLane(lane) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    size = 13.sp,
                    weight = FontWeight.SemiBold,
                    color = if (on) Color(0xFF2A1548) else Color.White.copy(alpha = 0.78f),
                )
            }
        }
        StoryStrip(model)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(18.dp)) {
            val cells = people.map { it.id to false } + listOf("club" to true)
            cells.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (id, club) ->
                        if (club) ClubCard(model, Modifier.weight(1f))
                        else PersonCard(model, id, Modifier.weight(1f))
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun PersonCard(model: ViboModel, id: String, modifier: Modifier) {
    val who = model.feed().firstOrNull { it.id == id } ?: return
    ActiveCard(model, who, model.text("seen_now"), modifier, { model.openPeek(who) }, { model.invite(who) })
}

@Composable
private fun ClubCard(model: ViboModel, modifier: Modifier) {
    Column(
        modifier
            .height(210.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(ViboGradient)
            .clickable { model.open(Screen.Vip) }
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        ViboText(model.text("club_pitch"), weight = FontWeight.Bold, size = 16.sp)
        ViboText(
            model.text("club_join"),
            modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(Color.White).padding(horizontal = 12.dp, vertical = 8.dp),
            color = ViboViolet,
            size = 13.sp,
            weight = FontWeight.Bold,
        )
    }
}

@Composable
fun NearbyScreen(model: ViboModel) {
    val people = model.nearby()
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ViboText(model.text("nearby_title"), modifier = Modifier.weight(1f), size = 28.sp, weight = FontWeight.Bold)
            CoinPill(app.vibo.data.formatTokens(model.state.coins)) { model.show(app.vibo.data.Overlay.Credits) }
        }
        Spacer(Modifier.height(12.dp))
        if (people.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                ViboText(model.text("nearby_empty"), color = ViboMuted, size = 15.sp, align = TextAlign.Center)
            }
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                people.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { who ->
                            ActiveCard(model, who, model.text("seen_now"), Modifier.weight(1f), { model.openPeek(who) }, { model.invite(who) })
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
}

@Composable
private fun ActiveCard(
    model: ViboModel,
    who: app.vibo.data.Person,
    seen: String,
    modifier: Modifier,
    onOpen: () -> Unit = {},
    onCall: () -> Unit = {},
) {
    val place = listOf(who.flag, who.city).filter { it.isNotBlank() }.joinToString("  ")
    Box(
        modifier
            .height(210.dp)
            .clip(RoundedCornerShape(26.dp))
            .clickable { onOpen() },
    ) {
        Face(model, who, Modifier.fillMaxSize(), 42.sp)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(0.72f)))))
        Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
            ViboText("${who.name}, ${who.age}", weight = FontWeight.Bold, size = 16.sp)
            if (place.isNotEmpty()) ViboText(place, size = 12.sp)
            SeenLine(true to seen)
        }
        val liked = model.isLiked(who.id)
        Box(
            Modifier
                .align(Alignment.TopStart)
                .padding(10.dp)
                .size(36.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(0.45f))
                .clickable { model.toggleLike(who) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = model.text("like"),
                tint = if (liked) ViboCoral else Color.White,
                modifier = Modifier.size(18.dp),
            )
        }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
                .size(36.dp)
                .clip(CircleShape)
                .background(ViboGreen)
                .clickable { onCall() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Call, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun IncomingScreen(model: ViboModel) {
    val who = model.somebody(model.state.callId.orEmpty())
    val name = who?.name?.ifBlank { null } ?: model.liveName
    val age = who?.age ?: model.liveAge
    val city = who?.city?.ifBlank { null } ?: model.liveCity
    val country = who?.country?.ifBlank { null } ?: model.liveCountry
    val handle = who?.username.orEmpty()
    Column(
        Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(28.dp))
        ViboText(model.text("incoming_live"), color = ViboMuted, size = 14.sp)
        Spacer(Modifier.height(8.dp))
        ViboText(
            if (name.isBlank()) model.text("incoming_unknown") else model.text("incoming_ring", mapOf("name" to name)),
            size = 22.sp,
            weight = FontWeight.Bold,
            align = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        Face(model, model.state.callId.orEmpty(), name.ifBlank { "?" }, Modifier.size(168.dp).clip(CircleShape), 48.sp)
        Spacer(Modifier.height(16.dp))
        ViboText(
            when {
                name.isBlank() -> model.text("incoming_unknown")
                age > 0 -> "$name, $age"
                else -> name
            },
            size = 26.sp,
            weight = FontWeight.Bold,
            align = TextAlign.Center,
        )
        if (handle.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            ViboText("@$handle", size = 16.sp, color = ViboMuted)
        }
        val place = listOfNotNull(
            city.takeIf { it.isNotBlank() },
            country.takeIf { it.isNotBlank() }?.let { model.countryLabel(it) },
        ).filter { it.isNotBlank() }.distinct().joinToString(" · ")
        if (place.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            ViboText(place, size = 16.sp, color = ViboMuted)
        }
        Spacer(Modifier.height(28.dp))
        ViboText(model.text("rule_swear"), color = ViboDim, size = 14.sp)
        Spacer(Modifier.height(10.dp))
        ViboText(model.text("rule_violence"), size = 18.sp, weight = FontWeight.SemiBold, align = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        ViboText(model.text("rule_kind"), color = ViboDim, size = 14.sp)
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(36.dp)) {
            Box(
                Modifier.size(74.dp).clip(CircleShape).background(ViboCoral).clickable { model.back() },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.CallEnd, contentDescription = null, tint = Color.White) }
            Box(
                Modifier.size(74.dp).clip(CircleShape).background(ViboGreen).clickable { model.acceptIncoming() },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Call, contentDescription = null, tint = Color.White) }
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
fun ActivitiesScreen(model: ViboModel) {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).clickable { model.back() },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = Color.White) }
            ViboText(model.text("activities"), modifier = Modifier.weight(1f), size = 20.sp, weight = FontWeight.Bold, align = TextAlign.Center)
            Spacer(Modifier.width(40.dp))
        }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            model.state.activities.forEach { item ->
                val who = model.somebody(item.personId)
                val title = when (item.kind) {
                    "out" -> model.text("act_out", mapOf("name" to (who?.name ?: "")))
                    "in" -> model.text("act_in", mapOf("name" to (who?.name ?: "")))
                    else -> model.text("visit_title")
                }
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Face(
                        model,
                        item.personId,
                        who?.name.orEmpty(),
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .privacyBlur(!model.state.vip && item.kind == "visit"),
                        16.sp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        ViboText(title, weight = FontWeight.SemiBold, size = 15.sp)
                        ViboText(model.text("ago_min", mapOf("n" to item.ago.toString())), color = ViboMuted, size = 12.sp)
                    }
                }
            }
        }
    }
}
