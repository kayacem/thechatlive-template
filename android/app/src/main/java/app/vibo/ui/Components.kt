package app.vibo.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.vibo.R
import app.vibo.data.LiveLog
import app.vibo.data.Person
import app.vibo.data.Screen
import app.vibo.data.GiftCatalog
import app.vibo.data.Tab
import app.vibo.data.ViboModel
import app.vibo.data.formatTokens
import app.vibo.data.giftEmoji
import app.vibo.data.giftTitleKey
import app.vibo.ui.theme.ViboCardAlt
import app.vibo.ui.theme.ViboCoral
import app.vibo.ui.theme.ViboDim
import app.vibo.ui.theme.ViboFont
import app.vibo.ui.theme.ViboGold
import app.vibo.ui.theme.ViboGradient
import app.vibo.ui.theme.ViboGreen
import app.vibo.ui.theme.ViboMuted
import app.vibo.ui.theme.ViboStroke
import app.vibo.ui.theme.ViboText
import app.vibo.ui.theme.ViboViolet

@Composable
fun ViboText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = ViboText,
    size: TextUnit = 15.sp,
    weight: FontWeight = FontWeight.Normal,
    align: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    brush: Brush? = null,
) {
    Text(
        text = text,
        modifier = modifier,
        color = if (brush != null) Color.Unspecified else color,
        fontSize = size,
        fontWeight = weight,
        fontFamily = ViboFont,
        textAlign = align,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = if (brush != null) TextStyle(brush = brush) else TextStyle.Default,
    )
}

@Composable
fun ViboLogo(mark: Dp = 28.dp, word: Boolean = true, wordSize: TextUnit = 22.sp, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Image(
            painter = painterResource(R.drawable.ic_logo),
            contentDescription = app.vibo.AppConfig.APP_NAME,
            modifier = Modifier
                .size(mark)
                .clip(RoundedCornerShape(mark * 0.22f)),
            contentScale = ContentScale.Crop,
        )
        if (word) {
            Spacer(Modifier.width(8.dp))
            ViboText(app.vibo.AppConfig.APP_NAME, size = wordSize, weight = FontWeight.Bold)
        }
    }
}

@Composable
fun VisitBell(model: ViboModel, modifier: Modifier = Modifier) {
    val n = model.meVisits
    Box(
        modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, ViboStroke, CircleShape)
            .clickable { model.open(Screen.Visits) },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Notifications, contentDescription = model.text("visitors"), tint = Color.White, modifier = Modifier.size(18.dp))
        if (n > 0) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 2.dp, y = (-2).dp)
                    .clip(CircleShape)
                    .background(ViboCoral)
                    .padding(horizontal = 4.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center,
            ) {
                ViboText(if (n > 99) "99+" else n.toString(), size = 9.sp, weight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun PrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(28.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && !busy) 0.96f else 1f, tween(90), label = "press")
    val lit = enabled || busy
    Box(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .scale(scale)
            .shadow(
                elevation = if (lit) 16.dp else 0.dp,
                shape = shape,
                clip = false,
                ambientColor = ViboCoral.copy(alpha = 0.38f),
                spotColor = ViboViolet.copy(alpha = 0.45f),
            )
            .clip(shape)
            .background(if (lit) ViboGradient else Brush.horizontalGradient(listOf(Color(0xFF2A3148), Color(0xFF2A3148))))
            .clickable(
                interactionSource = interaction,
                indication = ripple(color = Color.White.copy(alpha = 0.35f)),
                enabled = enabled && !busy,
            ) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        if (busy) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
        } else {
            ViboText(text, size = 17.sp, weight = FontWeight.SemiBold, color = if (enabled) Color.White else ViboDim)
        }
    }
}

@Composable
fun SeenLine(seen: Pair<Boolean, String>) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (seen.first) ViboGreen else Color.White.copy(alpha = 0.55f)),
        )
        Spacer(Modifier.width(5.dp))
        ViboText(
            seen.second,
            size = 11.sp,
            weight = FontWeight.SemiBold,
            color = if (seen.first) ViboGreen else Color.White.copy(alpha = 0.8f),
        )
    }
}

fun catalogPortraitRes(id: String): Int? = when (id) {
    "elif" -> R.drawable.portrait_elif
    "kerem" -> R.drawable.portrait_kerem
    "maya" -> R.drawable.portrait_maya
    "sofia" -> R.drawable.portrait_sofia
    "lukas" -> R.drawable.portrait_lukas
    "aylin" -> R.drawable.portrait_aylin
    "nora" -> R.drawable.portrait_nora
    "amara" -> R.drawable.portrait_amara
    "kenji" -> R.drawable.portrait_kenji
    "priya" -> R.drawable.portrait_priya
    "omar" -> R.drawable.portrait_omar
    "chloe" -> R.drawable.portrait_chloe
    "mateo" -> R.drawable.portrait_mateo
    "hana" -> R.drawable.portrait_hana
    "jonas" -> R.drawable.portrait_jonas
    "leila" -> R.drawable.portrait_leila
    "andrei" -> R.drawable.portrait_andrei
    "fatima" -> R.drawable.portrait_fatima
    "luca" -> R.drawable.portrait_luca
    "aisha" -> R.drawable.portrait_aisha
    "wei" -> R.drawable.portrait_wei
    "ingrid" -> R.drawable.portrait_ingrid
    "diego" -> R.drawable.portrait_diego
    "camila" -> R.drawable.portrait_camila
    "hassan" -> R.drawable.portrait_hassan
    "emma" -> R.drawable.portrait_emma
    "raka" -> R.drawable.portrait_raka
    else -> null
}

fun portraitRes(id: String): Int = catalogPortraitRes(id) ?: R.drawable.portrait_can

@Composable
fun Avatar(
    id: String,
    size: Dp,
    modifier: Modifier = Modifier,
    ring: Brush? = null,
) {
    Box(
        modifier
            .size(size)
            .then(if (ring != null) Modifier.border(2.dp, ring, CircleShape) else Modifier)
            .padding(if (ring != null) 3.dp else 0.dp)
            .clip(CircleShape),
    ) {
        Image(
            painter = painterResource(portraitRes(id)),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
    }
}

@Composable
fun InitialMark(name: String, size: Dp, modifier: Modifier = Modifier) {
    val letter = name.trim().firstOrNull()?.uppercase() ?: "?"
    Box(
        modifier.size(size).clip(CircleShape).background(ViboGradient),
        contentAlignment = Alignment.Center,
    ) {
        ViboText(letter, size = (size.value * 0.38f).sp, weight = FontWeight.Bold)
    }
}

@Composable
fun InitialFill(name: String, modifier: Modifier = Modifier) {
    val letter = name.trim().firstOrNull()?.uppercase() ?: "?"
    Box(modifier.background(ViboCardAlt), contentAlignment = Alignment.Center) {
        ViboText(letter, size = 36.sp, weight = FontWeight.Bold)
    }
}

@Composable
fun Face(model: ViboModel, who: Person, modifier: Modifier = Modifier, letter: TextUnit = 18.sp) {
    Face(model, who.id, who.name, modifier, letter)
}

@Composable
fun Face(model: ViboModel, id: String, name: String, modifier: Modifier = Modifier, letter: TextUnit = 18.sp) {
    val bytes = model.faces[id]
    LaunchedEffect(id) { model.wantFace(id) }
    val bitmap = remember(bytes) {
        bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
    }
    Box(modifier.background(ViboGradient), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(bitmap, contentDescription = name, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            ViboText(name.take(1).uppercase().ifEmpty { "?" }, size = letter, weight = FontWeight.Bold)
        }
    }
}

@Composable
fun MeFace(model: ViboModel, modifier: Modifier = Modifier, letter: TextUnit = 18.sp) {
    val bytes = model.mePhoto
    val bitmap = remember(bytes) {
        bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
    }
    Box(modifier.background(ViboGradient), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(bitmap, contentDescription = model.state.meName, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            ViboText(model.state.meName.take(1).uppercase().ifEmpty { "?" }, size = letter, weight = FontWeight.Bold)
        }
    }
}

fun Modifier.privacyBlur(enabled: Boolean): Modifier {
    if (!enabled) return this
    return this
        .graphicsLayer {
            scaleX = 0.14f
            scaleY = 0.14f
        }
        .graphicsLayer {
            scaleX = 1f / 0.14f
            scaleY = 1f / 0.14f
        }
        .blur(14.dp)
}

@Composable
fun SecretFace(
    model: ViboModel,
    who: Person,
    modifier: Modifier = Modifier,
    letter: TextUnit = 18.sp,
    blurred: Boolean,
) {
    Box(modifier.clip(CircleShape), contentAlignment = Alignment.Center) {
        Face(model, who, Modifier.fillMaxSize().privacyBlur(blurred), letter)
        if (blurred) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.22f)))
    }
}

@Composable
fun HostMark(size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(size)
            .shadow(size * 0.18f, RoundedCornerShape(size * 0.34f), ambientColor = Color(0x66FF5A7A), spotColor = Color(0x66FFC44D))
            .clip(RoundedCornerShape(size * 0.34f))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFFFF8EC8), ViboCoral, Color(0xFFFFC44D)),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Filled.AutoAwesome,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(size * 0.52f).graphicsLayer { rotationZ = -14f },
        )
    }
}

@Composable
fun CoinGlyph(modifier: Modifier = Modifier, tint: Color = ViboGold) {
    Box(
        modifier
            .size(18.dp)
            .clip(CircleShape)
            .background(Brush.radialGradient(listOf(Color(0xFFFFE7A3), tint))),
        contentAlignment = Alignment.Center,
    ) {
        ViboText("V", size = 9.sp, weight = FontWeight.Bold, color = Color(0xFF5A3B00))
    }
}

@Composable
fun CoinPill(amount: String, onClick: (() -> Unit)? = null) {
    Row(
        Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .border(1.dp, ViboStroke, RoundedCornerShape(20.dp))
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoinGlyph()
        Spacer(Modifier.width(6.dp))
        ViboText(amount, size = 13.sp, weight = FontWeight.SemiBold)
    }
}

@Composable
fun CircleButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    background: Color = Color.White.copy(alpha = 0.12f),
    onClick: () -> Unit,
) {
    Box(
        modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(background)
            .border(1.dp, Color.White.copy(alpha = 0.08f), CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
    }
}

@Composable
fun ViboTabBar(
    selected: Tab,
    feed: String,
    nearby: String,
    match: String,
    chats: String,
    profile: String,
    onSelect: (Tab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = listOf(
        Triple(Tab.FEED, feed, Icons.Outlined.Home),
        Triple(Tab.NEARBY, nearby, Icons.Outlined.NearMe),
        Triple(Tab.MATCH, match, Icons.Outlined.FavoriteBorder),
        Triple(Tab.CHATS, chats, Icons.Outlined.ChatBubbleOutline),
        Triple(Tab.PROFILE, profile, Icons.Outlined.Person),
    )
    Box(
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 22.dp, end = 22.dp, bottom = 10.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .shadow(22.dp, RoundedCornerShape(32.dp), ambientColor = Color.Black.copy(alpha = 0.45f), spotColor = Color.Black.copy(alpha = 0.55f))
                .clip(RoundedCornerShape(32.dp))
                .background(Color(0xFF161326))
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { (tab, label, icon) ->
                val active = tab == selected
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (active) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                        .clickable { onSelect(tab) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        icon,
                        contentDescription = label,
                        tint = if (active) Color.White else Color.White.copy(alpha = 0.42f),
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun ViboSheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
            ) { onDismiss() },
    ) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                ) {}
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(Color(0xFF121624))
                .border(1.dp, ViboStroke, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(bottom = 14.dp)
                    .width(42.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = 0.18f)),
            )
            content()
        }
    }
}

@Composable
fun ToastBanner(message: String) {
    Box(Modifier.fillMaxWidth().padding(top = 52.dp, start = 24.dp, end = 24.dp), contentAlignment = Alignment.TopCenter) {
        ViboText(
            message,
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF1C2236))
                .border(1.dp, ViboStroke, RoundedCornerShape(18.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            size = 14.sp,
            weight = FontWeight.Medium,
            align = TextAlign.Center,
        )
    }
}

@Composable
fun SelfCamera(front: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    if (!granted) {
        InitialFill("", modifier)
        return
    }
    val view = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    AndroidView(factory = { view }, modifier = modifier.clip(RoundedCornerShape(22.dp)))
    DisposableEffect(front, owner) {
        val gone = java.util.concurrent.atomic.AtomicBoolean(false)
        val future = ProcessCameraProvider.getInstance(context)
        val executor = ContextCompat.getMainExecutor(context)
        future.addListener({
            if (gone.get()) return@addListener
            val provider = runCatching { future.get() }.onFailure { LiveLog.e("SelfCamera", "provider", it) }.getOrNull() ?: return@addListener
            if (gone.get()) {
                runCatching { provider.unbindAll() }
                return@addListener
            }
            val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
            val facing = CameraSelector.LENS_FACING_FRONT
            val selector = CameraSelector.Builder().requireLensFacing(facing).build()
            runCatching {
                provider.unbindAll()
                if (gone.get()) return@runCatching
                provider.bindToLifecycle(owner, selector, preview)
                LiveLog.i("SelfCamera", "bound facing=$facing")
            }.onFailure { LiveLog.e("SelfCamera", "bind", it) }
        }, executor)
        onDispose {
            gone.set(true)
            LiveLog.i("SelfCamera", "dispose")
            runCatching {
                if (future.isDone) future.get().unbindAll()
            }.onFailure { LiveLog.e("SelfCamera", "unbind", it) }
        }
    }
}

@Composable
fun ChoiceRow(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) Color.White.copy(alpha = 0.06f) else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 14.dp)
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            ViboText(title, weight = FontWeight.SemiBold, size = 15.sp)
            if (subtitle.isNotEmpty()) ViboText(subtitle, color = ViboMuted, size = 12.sp)
        }
        if (selected) ViboText("✓", color = ViboCoral, weight = FontWeight.Bold)
    }
}

@Composable
fun GiftBanner(model: ViboModel, mine: Boolean, kind: String, peerName: String, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF7C5CFF), Color(0xFFC084FC))))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ViboText(giftEmoji(kind), size = 28.sp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            ViboText(model.text(if (mine) "gift_you_sent" else "gift_they_sent"), weight = FontWeight.Bold, size = 15.sp)
            ViboText(
                model.text(
                    if (mine) "gift_meta_to" else "gift_meta_from",
                    mapOf("gift" to model.text(giftTitleKey(kind)), "name" to peerName),
                ),
                size = 12.sp,
                color = Color.White.copy(alpha = 0.9f),
            )
        }
    }
}

@Composable
fun GiftPickerPanel(model: ViboModel, personId: String, modifier: Modifier = Modifier, onSent: () -> Unit = {}) {
    var selected by remember { mutableStateOf("coffee") }
    val current = GiftCatalog.firstOrNull { it.kind == selected } ?: GiftCatalog[1]
    Column(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xFF161225))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ViboText(model.text("gift_title"), size = 18.sp, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
            ViboText("🪙", size = 16.sp)
            Spacer(Modifier.width(6.dp))
            ViboText(formatTokens(model.state.coins), size = 16.sp, weight = FontWeight.Bold, color = Color(0xFFFBBF24))
        }
        Spacer(Modifier.height(12.dp))
        GiftCatalog.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { gift ->
                    val on = selected == gift.kind
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (on) Color(0xFF1C1830) else Color.Transparent)
                            .border(2.dp, if (on) Color(0xFFC8F24D) else Color.Transparent, RoundedCornerShape(16.dp))
                            .clickable { selected = gift.kind }
                            .padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        ViboText(gift.emoji, size = 30.sp)
                        Spacer(Modifier.height(4.dp))
                        ViboText(model.text(gift.titleKey), size = 12.sp, color = Color(0xFFCFC7E2), maxLines = 1)
                        ViboText("${gift.cost}", size = 14.sp, weight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(50.dp)
                .clip(RoundedCornerShape(25.dp))
                .background(Brush.horizontalGradient(listOf(Color(0xFF7C5CFF), Color(0xFF6D48FF))))
                .clickable {
                    model.sendGift(current.kind, personId)
                    onSent()
                },
            contentAlignment = Alignment.Center,
        ) {
            ViboText(model.text("gift_send_btn"), size = 16.sp, weight = FontWeight.Bold)
        }
    }
}
