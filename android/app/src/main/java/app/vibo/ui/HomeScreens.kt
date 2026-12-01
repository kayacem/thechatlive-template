package app.vibo.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SouthWest
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vibo.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import app.vibo.data.Overlay
import app.vibo.data.Pack
import app.vibo.data.Screen
import app.vibo.data.Tab
import app.vibo.data.CatalogIds
import app.vibo.data.giftEmoji
import app.vibo.data.ViboModel
import app.vibo.data.formatTokens
import app.vibo.ui.theme.ViboCardAlt
import app.vibo.ui.theme.ViboCard
import app.vibo.ui.theme.ViboCoral
import app.vibo.ui.theme.ViboDim
import app.vibo.ui.theme.ViboGold
import app.vibo.ui.theme.ViboGradient
import app.vibo.ui.theme.ViboGreen
import app.vibo.ui.theme.ViboMuted
import app.vibo.ui.theme.ViboStroke
import app.vibo.ui.theme.ViboViolet
import app.vibo.ui.theme.glass

@Composable
fun ChatsScreen(model: ViboModel) {
    var onlineTab by rememberSaveable { mutableStateOf(false) }
    val chats = model.state.chats.filter { it.personId !in model.state.blocked && it.personId !in CatalogIds }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(12.dp))
        ViboText(model.text("chats_title"), size = 30.sp, weight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        ViboText(model.text("past_chats"), color = ViboMuted, size = 13.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (chats.isEmpty()) repeat(5) { Box(Modifier.size(54.dp).clip(CircleShape).border(1.dp, ViboStroke, CircleShape)) }
            chats.forEach { thread ->
                Face(
                    model,
                    thread.personId,
                    thread.title.ifEmpty { "?" },
                    Modifier.size(54.dp).clip(CircleShape).clickable { model.open(Screen.Thread(thread.personId)) },
                    18.sp,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ViboText(model.text("messages"), weight = if (!onlineTab) FontWeight.Bold else FontWeight.Medium, color = if (!onlineTab) Color.White else ViboDim, modifier = Modifier.clickable { onlineTab = false })
            ViboText(model.text("online_tab"), weight = if (onlineTab) FontWeight.Bold else FontWeight.Medium, color = if (onlineTab) Color.White else ViboDim, modifier = Modifier.clickable { onlineTab = true })
        }
        Spacer(Modifier.height(12.dp))
        if (!onlineTab) {
            Row(
                Modifier.fillMaxWidth().glass(22).clickable { model.open(Screen.Thread("support")) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(48.dp).clip(CircleShape).background(ViboGradient), contentAlignment = Alignment.Center) {
                    ViboText("✦", size = 18.sp)
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    ViboText(model.text("support_name"), weight = FontWeight.SemiBold)
                    ViboText(model.text("support_sub"), color = ViboMuted, size = 13.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        if (onlineTab) {
            model.directory().forEach { who ->
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp).clickable { model.openPeek(who) }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Face(model, who, Modifier.size(48.dp).clip(CircleShape), 16.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        ViboText("${who.name}, ${who.age}", weight = FontWeight.SemiBold)
                        if (who.city.isNotBlank() || who.flag.isNotBlank()) ViboText("${who.flag} ${who.city}", color = ViboMuted, size = 12.sp)
                        SeenLine(true to model.text("seen_now"))
                    }
                    Icon(Icons.Filled.Call, contentDescription = null, tint = ViboGreen, modifier = Modifier.size(22.dp).clickable { model.invite(who) })
                }
            }
            return@Column
        }
        if (chats.isEmpty()) {
            ViboText(model.text("empty_chats"), color = ViboMuted, modifier = Modifier.padding(top = 24.dp))
        }
        chats.forEach { thread ->
            val who = model.somebody(thread.personId)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .glass(22)
                    .clickable { model.open(Screen.Thread(thread.personId)) }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Face(
                    model,
                    thread.personId,
                    who?.name ?: thread.title.ifEmpty { "?" },
                    Modifier.size(54.dp).clip(CircleShape),
                    18.sp,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val title = who?.let { "${it.name}, ${it.age}" } ?: thread.title
                        ViboText(title, weight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                        if (who != null && who.flag.isNotBlank()) {
                            Spacer(Modifier.width(4.dp))
                            ViboText(who.flag, size = 12.sp)
                        }
                        Spacer(Modifier.weight(1f))
                        ViboText(model.stampLabel(thread.stamp), color = ViboDim, size = 12.sp)
                    }
                    ViboText(
                        thread.messages.lastOrNull()?.let { last ->
                            if (last.resolvedGift.isNotEmpty()) "${giftEmoji(last.resolvedGift)} ${model.text("gift_title")}" else last.text
                        }.orEmpty(),
                        color = ViboMuted,
                        size = 13.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
fun ThreadScreen(model: ViboModel, personId: String) {
    val who = model.somebody(personId)
    val thread = model.state.chats.firstOrNull { it.personId == personId }
    var draft by rememberSaveable(personId) { mutableStateOf("") }
    var askBlock by remember { mutableStateOf(false) }
    var showGifts by rememberSaveable(personId) { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val online = model.active.any { it.id == personId }
    LaunchedEffect(thread?.messages?.size) {
        scroll.animateScrollTo(scroll.maxValue)
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF0D0B14)).imePadding()) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(Color(0xFF0D0B14))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton { model.back() }
            Spacer(Modifier.width(8.dp))
            if (personId == "support") {
                Box(Modifier.size(42.dp).clip(CircleShape).background(ViboGradient), contentAlignment = Alignment.Center) {
                    ViboText("✦", size = 16.sp)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    ViboText(model.text("support_name"), weight = FontWeight.SemiBold, size = 16.sp, maxLines = 1)
                    ViboText(model.text("support_sub"), color = ViboMuted, size = 12.sp, maxLines = 1)
                }
            } else {
                Face(
                    model,
                    personId,
                    who?.name ?: thread?.title.orEmpty().ifEmpty { "?" },
                    Modifier.size(42.dp).clip(CircleShape),
                    15.sp,
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    val title = who?.let { "${it.name}, ${it.age}" } ?: thread?.title.orEmpty()
                    ViboText(title, weight = FontWeight.SemiBold, size = 16.sp, maxLines = 1)
                    ViboText(
                        if (online) model.text("in_live_chat") else model.text("messages"),
                        color = if (online) ViboGreen else ViboMuted,
                        size = 12.sp,
                        maxLines = 1,
                    )
                }
                if (who != null) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(ViboGreen.copy(0.16f)).clickable { model.invite(who) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Call, contentDescription = null, tint = ViboGreen, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                }
                Box(
                    Modifier.size(40.dp).clip(CircleShape).clickable { askBlock = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.PersonOff, contentDescription = model.text("block_chat"), tint = ViboCoral, modifier = Modifier.size(18.dp))
                }
            }
        }
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scroll)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            if (personId == "support" && thread == null) {
                ChatBubble(mine = false, text = model.text("support_hello"), original = "")
            }
            thread?.messages?.forEach { message ->
                if (message.resolvedGift.isNotEmpty()) {
                    GiftBanner(
                        model,
                        message.mine,
                        message.resolvedGift,
                        who?.name ?: thread.title,
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    )
                } else {
                    ChatBubble(mine = message.mine, text = message.text, original = message.translation)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        if (personId != "support" && !model.state.vip && model.messagesUsed >= 5) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
                    .navigationBarsSafe()
                    .glass(24)
                    .padding(12.dp),
            ) {
                ViboText(model.text("club_messages"), color = ViboMuted, size = 14.sp)
                Spacer(Modifier.height(8.dp))
                PrimaryButton(model.text("join_club")) { model.open(Screen.Vip) }
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(ViboCardAlt)
                        .clickable { showGifts = !showGifts }
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.CardGiftcard,
                        contentDescription = model.text("gift_title"),
                        tint = if (showGifts) Color(0xFFC8F24D) else Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    ViboText(model.text("gift_title"), weight = FontWeight.SemiBold, color = if (showGifts) Color(0xFFC8F24D) else Color.White)
                }
            }
        } else {
        Row(
            Modifier
                .fillMaxWidth()
                .background(Color(0xFF0D0B14))
                .then(if (showGifts) Modifier else Modifier.navigationBarsSafe())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(ViboCardAlt)
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
            androidx.compose.foundation.text.BasicTextField(
                value = draft,
                onValueChange = { draft = it },
                textStyle = androidx.compose.ui.text.TextStyle(
                    color = Color.White,
                    fontSize = 16.sp,
                    fontFamily = app.vibo.ui.theme.ViboFont,
                ),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(ViboCoral),
                modifier = Modifier.weight(1f).padding(vertical = 10.dp),
                decorationBox = { inner ->
                    Box {
                        if (draft.isEmpty()) ViboText(model.text("message_hint"), color = ViboDim, size = 16.sp)
                        inner()
                    }
                },
            )
            }
            if (personId != "support") {
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(if (showGifts) Color(0xFF1C1830) else ViboCardAlt)
                        .border(2.dp, if (showGifts) Color(0xFFC8F24D) else Color.Transparent, CircleShape)
                        .clickable { showGifts = !showGifts },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.CardGiftcard,
                        contentDescription = model.text("gift_title"),
                        tint = if (showGifts) Color(0xFFC8F24D) else Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(ViboGradient)
                    .clickable {
                        model.send(personId, draft)
                        draft = ""
                    },
                contentAlignment = Alignment.Center,
            ) {
                ViboText("↑", weight = FontWeight.Bold, size = 18.sp)
            }
        }
        }
        if (personId != "support" && showGifts) {
            GiftPickerPanel(
                model,
                personId,
                Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 10.dp)
                    .navigationBarsSafe(),
            ) { showGifts = false }
        }
    }
    if (askBlock) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable { askBlock = false },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .padding(24.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF171C2E))
                    .clickable { }
                    .padding(18.dp),
            ) {
                ViboText(model.text("block_pick"), size = 18.sp, weight = FontWeight.Bold)
                Spacer(Modifier.height(14.dp))
                ViboText(
                    model.text("block_chat"),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(ViboGradient)
                        .clickable {
                            askBlock = false
                            model.blockPerson(personId)
                        }
                        .padding(vertical = 12.dp),
                    align = TextAlign.Center,
                    weight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
                ViboText(
                    model.text("block_report"),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            askBlock = false
                            model.prepareReport(personId)
                        }
                        .padding(vertical = 12.dp),
                    color = ViboCoral,
                    align = TextAlign.Center,
                    weight = FontWeight.SemiBold,
                )
            }
        }
    }
    }
}

@Composable
private fun ChatBubble(mine: Boolean, text: String, original: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            Modifier
                .widthIn(max = 280.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomEnd = if (mine) 4.dp else 18.dp,
                        bottomStart = if (mine) 18.dp else 4.dp,
                    ),
                )
                .background(
                    if (mine) Brush.horizontalGradient(listOf(Color(0xFF7C5CFF), Color(0xFF6D4AFF)))
                    else Brush.linearGradient(listOf(Color(0xFF2A2440), Color(0xFF2A2440))),
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            ViboText(text, size = 16.sp)
            if (original.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                ViboText(
                    original,
                    size = 12.sp,
                    color = if (mine) Color.White.copy(alpha = 0.72f) else ViboMuted,
                )
            }
        }
    }
}

@Composable
private fun Modifier.navigationBarsSafe(): Modifier = this.navigationBarsPadding()

@Composable
fun WalletScreen(model: ViboModel) {
    val state = model.state
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                ViboText(model.text("wallet_title"), size = 30.sp, weight = FontWeight.Bold)
                ViboText(model.text("wallet_sub"), color = ViboMuted, size = 13.sp)
            }
            Row(
                Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF2A2416))
                    .border(1.dp, ViboGold.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                    .clickable { model.open(Screen.Vip) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ViboText("♛", color = ViboGold, size = 12.sp)
                Spacer(Modifier.width(4.dp))
                ViboText(if (state.vip) model.text("vip_on") else model.text("vip_chip"), size = 12.sp, weight = FontWeight.SemiBold, color = ViboGold)
            }
        }
        Spacer(Modifier.height(16.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(app.vibo.ui.theme.ViboGradientVertical)
                .padding(18.dp),
        ) {
            Column {
                ViboText(model.text("balance_label"), size = 13.sp, color = Color.White.copy(alpha = 0.82f))
                Spacer(Modifier.height(4.dp))
                ViboText("${formatTokens(state.coins)} ${model.text("coins")}", size = 34.sp, weight = FontWeight.Bold)
                Spacer(Modifier.height(14.dp))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.16f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Info, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    ViboText(model.text("price_banner"), size = 12.sp)
                }
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) { CoinGlyph(tint = Color.White) }
        }
        Spacer(Modifier.height(20.dp))
        ShopPanel(model)
        Spacer(Modifier.height(22.dp))
        Row {
            ViboText(model.text("history"), weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            ViboText(model.text("tx_count", mapOf("n" to state.transactions.size.toString())), color = ViboDim, size = 12.sp)
        }
        Spacer(Modifier.height(10.dp))
        state.transactions.forEach { tx ->
            val incoming = tx.amount > 0
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .glass(18)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(if (incoming) ViboGreen.copy(0.18f) else ViboCoral.copy(0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (incoming) Icons.Filled.SouthWest else Icons.Filled.NorthEast,
                        contentDescription = null,
                        tint = if (incoming) ViboGreen else ViboCoral,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    ViboText(model.txTitle(tx), weight = FontWeight.SemiBold, size = 14.sp, maxLines = 1)
                    ViboText(model.txSubtitle(tx), color = ViboDim, size = 11.sp, maxLines = 1)
                }
                ViboText(
                    (if (incoming) "+" else "") + formatTokens(tx.amount),
                    color = if (incoming) ViboGreen else Color.White,
                    weight = FontWeight.SemiBold,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun PackCard(model: ViboModel, pack: Pack, modifier: Modifier, wide: Boolean = false) {
    val badge = pack.badgeKey?.let { model.text(it) }
    Box(modifier) {
        Column(
            Modifier
                .padding(top = if (badge != null) 10.dp else 0.dp)
                .then(
                    if (badge != null) {
                        Modifier.background(ViboGradient, RoundedCornerShape(22.dp)).padding(1.5.dp)
                    } else {
                        Modifier.border(1.dp, ViboStroke, RoundedCornerShape(22.dp))
                    },
                )
                .clip(RoundedCornerShape(20.dp))
                .background(ViboCard)
                .clickable { model.show(Overlay.Purchase(pack)) }
                .padding(14.dp),
        ) {
            if (wide) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CoinGlyph()
                            Spacer(Modifier.width(8.dp))
                            ViboText("${formatTokens(pack.amount)} ${model.text("token_unit")}", weight = FontWeight.SemiBold)
                        }
                        val extra = pack.off?.let { " · $it ${model.text("advantage")}" }.orEmpty()
                        ViboText("${pack.unit} / ${model.text("token_unit")}$extra", color = ViboMuted, size = 12.sp)
                    }
                    PricePill(pack.price)
                }
            } else {
                CoinGlyph()
                Spacer(Modifier.height(8.dp))
                ViboText("${formatTokens(pack.amount)} ${model.text("token_unit")}", weight = FontWeight.SemiBold)
                ViboText("${pack.unit} / ${model.text("token_unit")}", color = ViboMuted, size = 12.sp)
                if (pack.off != null) ViboText("${pack.off} ${model.text("advantage")}", color = ViboCoral, size = 12.sp)
                Spacer(Modifier.height(10.dp))
                PricePill(pack.price)
            }
        }
        if (badge != null) {
            ViboText(
                badge,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .clip(RoundedCornerShape(20.dp))
                    .background(ViboGradient)
                    .padding(horizontal = 10.dp, vertical = 3.dp),
                size = 11.sp,
                weight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun PricePill(price: String) {
    Box(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        ViboText(price, weight = FontWeight.SemiBold, size = 14.sp)
    }
}

@Composable
fun VipScreen(model: ViboModel) {
    var monthly by rememberSaveable { mutableStateOf(true) }
    val vip = model.state.vip
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BackButton { model.back() }
        }
        Box(
            Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(ViboGradient),
            contentAlignment = Alignment.Center,
        ) {
            ViboText("♛", size = 32.sp, color = Color.White)
        }
        Spacer(Modifier.height(12.dp))
        ViboText(model.text("vip_name"), size = 30.sp, weight = FontWeight.Bold)
        ViboText(model.text("vip_tag"), color = ViboMuted, size = 14.sp, align = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Column(Modifier.fillMaxWidth().glass(24).padding(6.dp)) {
            Benefit(Icons.Filled.Check, ViboViolet, model.text("perk_profiles"), model.text("perk_profiles_sub"))
            Benefit(Icons.Filled.Check, ViboCoral, model.text("perk_messages"), model.text("perk_messages_sub"))
            Benefit(Icons.Filled.Check, ViboGold, model.text("perk_visits"), model.text("perk_visits_sub"))
            Benefit(Icons.Filled.Check, Color(0xFF60A5FA), model.text("perk_likes"), model.text("perk_likes_sub"))
        }
        Spacer(Modifier.height(8.dp))
        ViboText(model.text("vip_line"), color = ViboDim, size = 12.sp, align = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PlanCard(
                model.text("weekly"),
                "₺149,99",
                model.text("per_week"),
                model.text("standard"),
                false,
                !monthly,
                Modifier.weight(1f),
                bonus = model.text("vip_tokens", mapOf("n" to formatTokens(500))),
            ) { monthly = false }
            PlanCard(
                model.text("monthly"),
                "₺349,99",
                model.text("per_month"),
                model.text("most_chosen"),
                true,
                monthly,
                Modifier.weight(1f),
                badge = model.text("save"),
                bonus = model.text("vip_tokens", mapOf("n" to formatTokens(1500))),
            ) { monthly = true }
        }
        Spacer(Modifier.height(18.dp))
        PrimaryButton(if (vip) model.text("cancel_vip") else model.text("go_vip")) {
            if (vip) model.cancelVip() else model.activateVip()
        }
        Spacer(Modifier.height(10.dp))
        ViboText(model.text("cancel_note"), color = ViboDim, size = 12.sp)
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun Benefit(icon: ImageVector, tint: Color, title: String, subtitle: String) {
    Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 2.dp).size(22.dp).clip(CircleShape).background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column {
            ViboText(title, weight = FontWeight.SemiBold, size = 15.sp)
            ViboText(subtitle, color = ViboMuted, size = 12.sp)
        }
    }
}

@Composable
private fun PlanCard(
    title: String,
    price: String,
    period: String,
    caption: String,
    highlighted: Boolean,
    selected: Boolean,
    modifier: Modifier,
    badge: String? = null,
    bonus: String? = null,
    onClick: () -> Unit,
) {
    Box(modifier) {
        Column(
            Modifier
                .padding(top = if (badge != null) 12.dp else 0.dp)
                .then(
                    if (selected) Modifier.background(ViboGradient, RoundedCornerShape(22.dp)).padding(2.dp)
                    else Modifier.border(1.dp, ViboStroke, RoundedCornerShape(22.dp)),
                )
                .clip(RoundedCornerShape(20.dp))
                .background(if (selected) Color(0xFF221838) else ViboCard)
                .clickable { onClick() }
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ViboText(title, modifier = Modifier.weight(1f), color = if (selected) Color.White else ViboMuted, size = 13.sp)
                Box(
                    Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .then(if (selected) Modifier.background(ViboGradient) else Modifier.border(1.5.dp, ViboStroke, CircleShape)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            ViboText(price, size = 22.sp, weight = FontWeight.Bold)
            ViboText(period, color = ViboDim, size = 12.sp)
            if (bonus != null) {
                Spacer(Modifier.height(4.dp))
                ViboText(bonus, color = ViboGold, size = 13.sp, weight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(8.dp))
            ViboText(caption, color = if (highlighted) ViboCoral else ViboDim, size = 12.sp, weight = FontWeight.Medium)
        }
        if (badge != null) {
            ViboText(
                badge,
                modifier = Modifier.align(Alignment.TopEnd).offsetBadge().clip(RoundedCornerShape(12.dp)).background(ViboGradient).padding(horizontal = 8.dp, vertical = 3.dp),
                size = 10.sp,
                weight = FontWeight.SemiBold,
            )
        }
    }
}

private fun Modifier.offsetBadge(): Modifier = this

@Composable
fun ProfileScreen(model: ViboModel) {
    val state = model.state
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val photo = remember(model.mePhoto) {
        model.mePhoto?.let { bytes -> BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val jpeg = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
                    ?.let { profileJpeg(it) }
            }
            if (jpeg != null) model.savePhoto(jpeg)
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ViboText(model.text("profile"), size = 30.sp, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
            HeaderDot(Icons.Filled.Shield) { model.open(Screen.Safety) }
        }
        Spacer(Modifier.height(12.dp))
        Box(contentAlignment = Alignment.BottomCenter) {
            Box(
                Modifier
                    .size(if (state.host) 110.dp else 104.dp)
                    .then(if (state.host) Modifier.border(2.5.dp, ViboGold, CircleShape).padding(3.dp) else Modifier)
                    .clip(CircleShape)
                    .clickable { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            ) {
                if (photo != null) {
                    Image(photo, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    Image(
                        painterResource(
                            when (state.meGender) {
                                "women" -> R.drawable.avatar_women
                                "men" -> R.drawable.avatar_men
                                else -> R.drawable.avatar_other
                            },
                        ),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.PhotoCamera, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                }
            }
            ViboText(
                "%${model.completion()}",
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(ViboGreen)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                size = 11.sp,
                weight = FontWeight.Bold,
                color = Color(0xFF06281A),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            ViboText("${state.meName}, ${state.meAge}", size = 22.sp, weight = FontWeight.Bold)
            if (state.verified) {
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Filled.Verified, contentDescription = null, tint = ViboGreen, modifier = Modifier.size(18.dp))
            }
        }
        if (state.meUsername.isNotEmpty()) {
            ViboText("@${state.meUsername}", color = ViboDim, size = 12.sp)
        }
        val place = listOf(state.meCity, model.placeName(state.meCountry), if (state.meGender in setOf("women", "men", "other")) model.text(state.meGender) else "")
            .filter { it.isNotEmpty() }
            .joinToString(" · ")
        if (place.isNotEmpty()) {
            ViboText(place, color = ViboMuted, size = 13.sp)
        }
        if (state.meBio.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            ViboText(state.meBio, color = ViboMuted, size = 14.sp, align = TextAlign.Center)
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(
                Modifier
                    .weight(0.8f)
                    .glass(22)
                    .clickable { model.show(Overlay.Credits) }
                    .padding(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CoinGlyph()
                    Spacer(Modifier.weight(1f))
                    ViboText(model.text("load_credit"), color = ViboMuted, size = 12.sp)
                }
                Spacer(Modifier.height(10.dp))
                ViboText(formatTokens(state.coins), size = 26.sp, weight = FontWeight.Bold)
                ViboText(model.text("coins"), color = ViboDim, size = 12.sp)
            }
            Column(
                Modifier
                    .weight(1.2f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(ViboGradient)
                    .clickable { model.open(Screen.Vip) }
                    .padding(14.dp),
            ) {
                Row {
                    ViboText("♛", size = 18.sp)
                    Spacer(Modifier.weight(1f))
                    ViboText(
                        if (state.vip) model.text("vip_on") else model.text("go_vip"),
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(0.2f)).padding(horizontal = 8.dp, vertical = 3.dp),
                        size = 11.sp,
                        weight = FontWeight.SemiBold,
                    )
                }
                Spacer(Modifier.height(12.dp))
                ViboText(model.text("vip_name"), weight = FontWeight.Bold, size = 16.sp)
                ViboText(model.text("vip_card_sub"), size = 12.sp, color = Color.White.copy(0.85f))
            }
        }
        if (model.showsHost()) {
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(ViboGradient)
                    .clickable { model.openHost() }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HostMark(40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    ViboText(
                        when {
                            state.host -> model.text("host_panel")
                            state.hostPending -> model.text("host_wait")
                            else -> model.text("host_go")
                        },
                        weight = FontWeight.Bold,
                        size = 16.sp,
                    )
                    ViboText(
                        if (state.hostPending && !state.host) model.text("host_wait") else model.text("host_rate"),
                        size = 12.sp,
                        color = Color.White.copy(0.8f),
                    )
                }
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = Color.White.copy(0.7f), modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(14.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White.copy(0.04f))
                .clickable { model.open(Screen.Visits) }
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ViboText(model.text("who_viewed"), weight = FontWeight.Bold, modifier = Modifier.weight(1f))
                ViboText(model.text("visits_n", mapOf("n" to model.meVisits.toString())), color = ViboDim, size = 12.sp)
            }
            Spacer(Modifier.height(10.dp))
            if (model.visitors.isEmpty()) {
                ViboText(model.text("visits_empty"), color = ViboMuted, size = 13.sp)
            } else {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    model.visitors.take(8).forEach { who ->
                        SecretFace(
                            model = model,
                            who = who,
                            modifier = Modifier.size(48.dp),
                            letter = 14.sp,
                            blurred = !state.vip,
                        )
                    }
                }
                if (!state.vip) {
                    Spacer(Modifier.height(8.dp))
                    ViboText(model.text("visitors_lock"), color = ViboMuted, size = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            ViboText(
                model.text("likes_n", mapOf("n" to model.meLikes.toString())),
                modifier = Modifier.clickable { model.open(Screen.Likes) },
                color = ViboDim,
                size = 13.sp,
            )
            ViboText(model.text("favorites"), color = ViboDim, size = 13.sp)
        }
        Spacer(Modifier.height(14.dp))
        SettingRow(Icons.Filled.PhotoCamera, ViboViolet, model.text("profile_edit"), model.text("profile_edit_sub")) { model.open(Screen.ProfileEdit) }
        SettingRow(Icons.Filled.Shield, ViboViolet, model.text("safety"), model.text("safety_row_sub")) { model.open(Screen.Safety) }
        SettingRow(Icons.Filled.Language, Color(0xFF60A5FA), model.text("app_lang"), model.text("app_lang_sub"), trailing = state.lang.name) { model.show(Overlay.Language) }
        SettingRow(Icons.AutoMirrored.Filled.Logout, ViboMuted, model.text("auth_logout"), model.text("auth_logout_sub")) { model.logout() }
        SettingRow(Icons.Filled.Delete, ViboCoral, model.text("delete"), model.text("delete_sub")) { model.show(Overlay.Delete) }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
fun HostScreen(model: ViboModel) {
    val state = model.state
    val coins = state.coins
    val earned = state.hostEarned
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BackButton { model.back() }
            Spacer(Modifier.width(12.dp))
            ViboText(model.text("host_title"), size = 20.sp, weight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(16.dp))
        HostMark(72.dp)
        Spacer(Modifier.height(8.dp))
        ViboText(
            when {
                state.host -> model.text("host_on")
                state.hostPending -> model.text("host_wait")
                else -> model.text("host_go")
            },
            size = 28.sp,
            weight = FontWeight.Bold,
            align = TextAlign.Center,
        )
        ViboText(
            model.text(if (state.hostPending && !state.host) "host_wait_sub" else "host_sub"),
            color = ViboMuted,
            size = 14.sp,
            align = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        ViboText(
            model.text("host_rate"),
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF2A2416))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            color = ViboGold,
            size = 13.sp,
            weight = FontWeight.SemiBold,
        )
        if (!state.host && !state.hostPending && state.meGender.equals("women", true)) {
            Spacer(Modifier.height(16.dp))
            PrimaryButton(model.text("host_apply")) { model.applyHost() }
        }
        Spacer(Modifier.height(18.dp))
        Column(
            Modifier.fillMaxWidth().glass(22).padding(16.dp),
        ) {
            ViboText(model.text("host_wallet"), color = ViboMuted, size = 13.sp)
            ViboText("${formatTokens(coins)} ${model.text("coins")}", size = 32.sp, weight = FontWeight.Bold)
            ViboText(model.text("host_cash"), color = ViboDim, size = 12.sp)
            ViboText(model.text("host_cash_rate"), color = ViboGold, size = 13.sp, weight = FontWeight.SemiBold)
            ViboText(model.fxLine(), color = ViboDim, size = 12.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HostMoneyCard(model.text("host_try"), model.cashTry(coins), Modifier.weight(1f))
                HostMoneyCard(model.text("host_usd"), model.cashUsd(coins), Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(12.dp))
        Column(
            Modifier.fillMaxWidth().glass(22).padding(16.dp),
        ) {
            ViboText(model.text("host_earned"), color = ViboMuted, size = 13.sp)
            ViboText("${formatTokens(earned)} ${model.text("coins")}", size = 28.sp, weight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HostMoneyCard(model.text("host_try"), model.cashTry(earned), Modifier.weight(1f))
                HostMoneyCard(model.text("host_usd"), model.cashUsd(earned), Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun HostMoneyCard(title: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(0.05f))
            .padding(14.dp),
    ) {
        ViboText(title, color = ViboDim, size = 12.sp)
        ViboText(value, weight = FontWeight.Bold, size = 18.sp)
    }
}

@Composable
fun LikesScreen(model: ViboModel) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BackButton { model.back() }
            Spacer(Modifier.width(12.dp))
            ViboText(model.text("likes_title"), size = 20.sp, weight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(16.dp))
        if (!model.state.vip) {
            ViboText(model.text("likes_n", mapOf("n" to model.meLikes.toString())), color = ViboMuted, size = 15.sp)
            Spacer(Modifier.height(12.dp))
            ViboText(model.text("likes_lock"), color = ViboMuted, size = 14.sp)
            Spacer(Modifier.height(16.dp))
            PrimaryButton(model.text("join_club")) { model.open(Screen.Vip) }
        } else if (model.likers.isEmpty()) {
            ViboText(model.text("likes_empty"), color = ViboMuted, size = 15.sp)
        } else {
            model.likers.forEach { who ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { model.openPeek(who) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Face(model, who, Modifier.size(48.dp).clip(CircleShape), 16.sp)
                    Spacer(Modifier.width(12.dp))
                    ViboText("${who.name}, ${who.age}", weight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Icon(Icons.Filled.Favorite, contentDescription = null, tint = ViboCoral, modifier = Modifier.size(18.dp))
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun VisitsScreen(model: ViboModel) {
    val vip = model.state.vip
    val people = model.visitors
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BackButton { model.back() }
            Spacer(Modifier.width(12.dp))
            ViboText(model.text("who_viewed"), size = 20.sp, weight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(16.dp))
        if (people.isEmpty()) {
            ViboText(model.text("visits_empty"), color = ViboMuted, size = 15.sp)
        } else {
            if (!vip) {
                ViboText(model.text("visitors_lock"), color = ViboMuted, size = 14.sp)
                Spacer(Modifier.height(12.dp))
                PrimaryButton(model.text("join_club")) { model.open(Screen.Vip) }
                Spacer(Modifier.height(16.dp))
            }
            people.forEach { who ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { if (vip) model.openPeek(who) else model.open(Screen.Vip) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SecretFace(
                        model = model,
                        who = who,
                        modifier = Modifier.size(52.dp),
                        letter = 16.sp,
                        blurred = !vip,
                    )
                    Spacer(Modifier.width(12.dp))
                    ViboText(
                        "${who.name}, ${who.age}",
                        weight = FontWeight.SemiBold,
                        modifier = if (vip) Modifier else Modifier.blur(10.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun OnlineScreen(model: ViboModel) {
    val vip = model.state.vip
    val people = model.nearby()
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BackButton { model.back() }
            Spacer(Modifier.width(12.dp))
            ViboText(model.text("online_tab"), size = 20.sp, weight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(16.dp))
        if (people.isEmpty()) {
            ViboText(model.text("online_empty"), color = ViboMuted, size = 15.sp)
        } else {
            if (!vip) {
                ViboText(model.text("online_lock"), color = ViboMuted, size = 14.sp)
                Spacer(Modifier.height(12.dp))
                PrimaryButton(model.text("join_club")) { model.open(Screen.Vip) }
                Spacer(Modifier.height(16.dp))
            }
            people.forEach { who ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { if (vip) model.openPeek(who) else model.open(Screen.Vip) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SecretFace(
                        model = model,
                        who = who,
                        modifier = Modifier.size(52.dp),
                        letter = 16.sp,
                        blurred = !vip,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        ViboText(
                            "${who.name}, ${who.age}",
                            weight = FontWeight.SemiBold,
                            modifier = if (vip) Modifier else Modifier.blur(10.dp),
                        )
                        ViboText(
                            model.text("seen_now"),
                            color = ViboGreen,
                            size = 12.sp,
                            modifier = if (vip) Modifier else Modifier.blur(8.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun PeekScreen(model: ViboModel, personId: String) {
    val who = model.somebody(personId) ?: return
    val place = listOf(who.flag, who.city).filter { it.isNotBlank() }.joinToString("  ")
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BackButton { model.back() }
            Spacer(Modifier.width(12.dp))
            ViboText(model.text("profile"), size = 20.sp, weight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(16.dp))
        Face(model, who, Modifier.fillMaxWidth().height(320.dp).clip(RoundedCornerShape(24.dp)), 48.sp)
        Spacer(Modifier.height(16.dp))
        ViboText("${who.name}, ${who.age}", size = 24.sp, weight = FontWeight.Bold)
        if (who.username.isNotEmpty()) ViboText("@${who.username}", color = ViboDim, size = 13.sp)
        if (place.isNotEmpty()) ViboText(place, color = ViboMuted, size = 15.sp)
        if (who.bio.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            ViboText(who.bio, color = ViboMuted, size = 14.sp, align = TextAlign.Center)
        }
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White.copy(0.08f))
                    .clickable { model.toggleLike(who) }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (model.isLiked(who.id)) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = model.text("like"),
                    tint = if (model.isLiked(who.id)) ViboCoral else Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(ViboGreen)
                    .clickable { model.invite(who) }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Call, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
            }
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(ViboGradient)
                    .clickable { model.openLiveChat(who) }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = model.text("write"), tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
fun ProfileEditScreen(model: ViboModel) {
    val state = model.state
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var country by remember { mutableStateOf(state.meCountry) }
    var bio by remember { mutableStateOf(state.meBio) }
    var username by remember { mutableStateOf(state.meUsername) }
    var query by remember { mutableStateOf("") }
    var picking by remember { mutableStateOf(false) }
    val photo = remember(model.mePhoto) {
        model.mePhoto?.let { bytes -> BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val jpeg = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
                    ?.let { profileJpeg(it) }
            }
            if (jpeg != null) model.savePhoto(jpeg)
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BackButton { model.back() }
            Spacer(Modifier.width(12.dp))
            ViboText(model.text("profile_edit"), size = 20.sp, weight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(18.dp))
        Box(
            Modifier
                .size(104.dp)
                .clip(CircleShape)
                .clickable { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            contentAlignment = Alignment.Center,
        ) {
            if (photo != null) {
                Image(photo, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Icon(Icons.Filled.PhotoCamera, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        ViboText(model.text("auth_photo_add"), color = ViboMuted, size = 13.sp)
        Spacer(Modifier.height(18.dp))
        ViboText(model.text("auth_username"), modifier = Modifier.fillMaxWidth(), color = ViboMuted, size = 12.sp)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().glass(16).padding(horizontal = 14.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            ViboText("@", color = ViboMuted)
            androidx.compose.foundation.text.BasicTextField(
                value = username,
                onValueChange = {
                    username = it.lowercase()
                        .replace('ç', 'c').replace('ğ', 'g').replace('ı', 'i').replace('ö', 'o').replace('ş', 's').replace('ü', 'u')
                        .filter { ch -> ch in 'a'..'z' || ch in '0'..'9' || ch == '_' }
                        .take(20)
                },
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 16.sp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(16.dp))
        ViboText(model.text("auth_country"), modifier = Modifier.fillMaxWidth(), color = ViboMuted, size = 12.sp)
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .glass(16)
                .clickable { picking = !picking }
                .padding(16.dp),
        ) {
            ViboText(
                if (country.isEmpty()) model.text("auth_country_none") else model.placeName(country),
                color = if (country.isEmpty()) ViboMuted else Color.White,
            )
        }
        if (picking) {
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().glass(16).padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.foundation.text.BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 16.sp),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { inner ->
                        Box {
                            if (query.isEmpty()) ViboText(model.text("auth_country_pick"), color = ViboMuted)
                            inner()
                        }
                    },
                )
            }
            val matches = remember(query, model.state.lang) {
                val q = query.trim().lowercase()
                model.countryCodes().filter { q.isEmpty() || it.lowercase().contains(q) || model.placeName(it).lowercase().contains(q) }.take(12)
            }
            matches.forEach { code ->
                ViboText(
                    model.placeName(code),
                    modifier = Modifier.fillMaxWidth().clickable {
                        country = code
                        picking = false
                        query = ""
                    }.padding(vertical = 10.dp),
                )
            }
            ViboText(
                model.text("auth_skip"),
                modifier = Modifier.fillMaxWidth().clickable {
                    country = ""
                    picking = false
                }.padding(vertical = 10.dp),
                color = ViboMuted,
            )
        }
        Spacer(Modifier.height(16.dp))
        ViboText(model.text("auth_bio"), modifier = Modifier.fillMaxWidth(), color = ViboMuted, size = 12.sp)
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().glass(16).padding(14.dp)) {
            androidx.compose.foundation.text.BasicTextField(
                value = bio,
                onValueChange = { if (it.length <= 280) bio = it },
                textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 16.sp),
                modifier = Modifier.fillMaxWidth().height(96.dp),
                decorationBox = { inner ->
                    Box {
                        if (bio.isEmpty()) ViboText(model.text("auth_bio_hint"), color = ViboMuted)
                        inner()
                    }
                },
            )
        }
        Spacer(Modifier.height(18.dp))
        PrimaryButton(model.text("profile_save"), busy = model.busy) { model.saveProfile(country, bio, username) }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun HeaderDot(icon: ImageVector, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(0.06f)).border(1.dp, ViboStroke, CircleShape).clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun SettingRow(icon: ImageVector, tint: Color, title: String, subtitle: String, trailing: String? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .glass(20)
            .clickable { onClick() }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            ViboText(title, weight = FontWeight.SemiBold, size = 15.sp)
            ViboText(subtitle, color = ViboMuted, size = 12.sp, maxLines = 1)
        }
        if (trailing != null) {
            ViboText(trailing, modifier = Modifier.clip(CircleShape).background(Color.White.copy(0.06f)).padding(horizontal = 8.dp, vertical = 4.dp), size = 12.sp, weight = FontWeight.SemiBold)
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = ViboDim)
    }
}

@Composable
fun BackButton(onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(0.06f)).border(1.dp, ViboStroke, CircleShape).clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
    }
}

fun profileJpeg(bytes: ByteArray): ByteArray? {
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    val rotation = runCatching {
        when (ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    }.getOrDefault(0f)
    val turned = if (rotation == 0f) decoded else {
        Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, Matrix().apply { postRotate(rotation) }, true)
    }
    val side = minOf(turned.width, turned.height)
    val cropped = Bitmap.createBitmap(turned, (turned.width - side) / 2, (turned.height - side) / 2, side, side)
    val scaled = if (side == 512) cropped else Bitmap.createScaledBitmap(cropped, 512, 512, true)
    val jpeg = ByteArrayOutputStream().use { out ->
        scaled.compress(Bitmap.CompressFormat.JPEG, 72, out)
        out.toByteArray()
    }
    return jpeg.takeIf { it.size in 32..350_000 }
}

fun storyJpeg(bytes: ByteArray): ByteArray? {
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    val rotation = runCatching {
        when (ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    }.getOrDefault(0f)
    val turned = if (rotation == 0f) decoded else {
        Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, Matrix().apply { postRotate(rotation) }, true)
    }
    val maxW = 1080
    val maxH = 1920
    val scale = minOf(1f, minOf(maxW.toFloat() / turned.width, maxH.toFloat() / turned.height))
    val width = maxOf(1, (turned.width * scale).toInt())
    val height = maxOf(1, (turned.height * scale).toInt())
    val scaled = if (width == turned.width && height == turned.height) turned else Bitmap.createScaledBitmap(turned, width, height, true)
    for (quality in listOf(72, 58, 44)) {
        val jpeg = ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
            out.toByteArray()
        }
        if (jpeg.size in 32..350_000) return jpeg
    }
    return null
}
