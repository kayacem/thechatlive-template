package app.vibo.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.LocalBar
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wc
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.viewinterop.AndroidView
import app.vibo.R
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import app.vibo.data.LiveLog
import app.vibo.data.GenderFilter
import app.vibo.data.Overlay
import app.vibo.data.Person
import app.vibo.data.Screen
import app.vibo.data.ViboModel
import app.vibo.data.FlyingGift
import app.vibo.data.formatTokens
import app.vibo.data.flagOf
import app.vibo.data.giftEmoji
import app.vibo.ui.theme.ViboCoral
import app.vibo.ui.theme.ViboDim
import app.vibo.ui.theme.ViboGradient
import app.vibo.ui.theme.ViboGreen
import app.vibo.ui.theme.ViboMuted
import app.vibo.ui.theme.ViboStroke
import app.vibo.ui.theme.ViboViolet
import app.vibo.ui.theme.glass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AuthScreen(model: ViboModel, login: Boolean) {
    var step by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var age by remember { mutableStateOf("") }
    var gender by remember { mutableStateOf("") }
    var country by remember { mutableStateOf("") }
    var bio by remember { mutableStateOf("") }
    var photoBytes by remember { mutableStateOf<ByteArray?>(null) }
    var countryQuery by remember { mutableStateOf("") }
    var pickingCountry by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val jpeg = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
                    ?.let { profileJpeg(it) }
            }
            if (jpeg != null) photoBytes = jpeg
        }
    }
    BackHandler(enabled = !login && step > 0) { step -= 1 }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp, vertical = 24.dp),
    ) {
        if (login || step == 0) {
            IconButton(onClick = { model.back() }, modifier = Modifier.offset(x = (-12).dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = model.text("auth_back"), tint = Color.White)
            }
        }
        ViboLogo()
        Spacer(Modifier.height(if (login || step == 0) 12.dp else 28.dp))
        ViboText(model.text(if (login) "auth_login_title" else "auth_register_title"), size = 32.sp, weight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        ViboText(model.text(if (login) "auth_login_sub" else "auth_register_sub"), color = ViboMuted, size = 15.sp)
        if (login) {
            Spacer(Modifier.height(22.dp))
            AuthField(model.text("auth_email"), email, email = true) { email = it }
            Spacer(Modifier.height(12.dp))
            AuthField(model.text("auth_password"), password, password = true, revealShow = model.text("auth_show"), revealHide = model.text("auth_hide")) { password = it }
            Spacer(Modifier.height(18.dp))
            PrimaryButton(model.text("auth_login_title"), busy = model.busy) { model.login(email, password) }
            Spacer(Modifier.height(16.dp))
            AuthLink(model.text("auth_need")) { model.showAuth(Screen.Register) }
        } else if (step == 0) {
            Spacer(Modifier.height(22.dp))
            AuthField(model.text("auth_name"), name) { name = it }
            Spacer(Modifier.height(12.dp))
            AuthField(model.text("auth_age"), age, number = true) { age = it }
            Spacer(Modifier.height(18.dp))
            PrimaryButton(model.text("auth_continue")) {
                if (model.continueRegister(name, age)) step = 1
            }
            Spacer(Modifier.height(16.dp))
            AuthLink(model.text("auth_have")) { model.showAuth(Screen.Login) }
        } else if (step == 1) {
            Spacer(Modifier.height(22.dp))
            ViboText(model.text("gender"), color = ViboMuted, size = 12.sp)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GenderPick(model.text("women"), gender == "women") { gender = "women" }
                GenderPick(model.text("men"), gender == "men") { gender = "men" }
                GenderPick(model.text("other"), gender == "other") { gender = "other" }
            }
            Spacer(Modifier.height(12.dp))
            AuthField(model.text("auth_email"), email, email = true) { email = it }
            Spacer(Modifier.height(12.dp))
            AuthField(model.text("auth_password"), password, password = true, revealShow = model.text("auth_show"), revealHide = model.text("auth_hide")) { password = it }
            Spacer(Modifier.height(18.dp))
            PrimaryButton(model.text("auth_continue")) {
                if (model.continueAccount(email, password, gender)) step = 2
            }
            Spacer(Modifier.height(16.dp))
            AuthLink(model.text("auth_back")) { step = 0 }
            AuthLink(model.text("auth_have")) { model.showAuth(Screen.Login) }
        } else {
            ViboText(model.text("auth_optional"), color = ViboMuted, size = 13.sp)
            Spacer(Modifier.height(6.dp))
            ViboText(model.text("auth_extras_sub"), color = ViboDim, size = 13.sp)
            Spacer(Modifier.height(18.dp))
            val preview = remember(photoBytes) {
                photoBytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
            }
            Box(
                Modifier
                    .size(96.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(0.08f))
                    .clickable { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                contentAlignment = Alignment.Center,
            ) {
                if (preview != null) {
                    Image(preview, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    Icon(Icons.Filled.PhotoCamera, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            ViboText(model.text("auth_photo_add"), color = ViboMuted, size = 13.sp)
            Spacer(Modifier.height(16.dp))
            ViboText(model.text("auth_country"), color = ViboMuted, size = 12.sp)
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .glass(16)
                    .clickable { pickingCountry = !pickingCountry }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ViboText(
                    if (country.isEmpty()) model.text("auth_country_none") else model.placeName(country),
                    modifier = Modifier.weight(1f),
                    color = if (country.isEmpty()) ViboMuted else Color.White,
                )
            }
            if (pickingCountry) {
                Spacer(Modifier.height(8.dp))
                AuthField(model.text("auth_country_pick"), countryQuery) { countryQuery = it }
                val matches = remember(countryQuery, model.state.lang) {
                    val q = countryQuery.trim().lowercase()
                    model.countryCodes().filter { q.isEmpty() || it.lowercase().contains(q) || model.placeName(it).lowercase().contains(q) }.take(12)
                }
                matches.forEach { code ->
                    ViboText(
                        model.placeName(code),
                        modifier = Modifier.fillMaxWidth().clickable {
                            country = code
                            pickingCountry = false
                            countryQuery = ""
                        }.padding(vertical = 10.dp),
                    )
                }
                ViboText(
                    model.text("auth_country_none"),
                    modifier = Modifier.fillMaxWidth().clickable {
                        country = ""
                        pickingCountry = false
                    }.padding(vertical = 10.dp),
                    color = ViboMuted,
                )
            }
            Spacer(Modifier.height(12.dp))
            AuthField(model.text("auth_bio"), bio) { if (it.length <= 280) bio = it }
            Spacer(Modifier.height(6.dp))
            ViboText(model.text("auth_bio_hint"), color = ViboDim, size = 12.sp)
            Spacer(Modifier.height(18.dp))
            PrimaryButton(model.text("auth_register_title"), busy = model.busy) {
                model.register(name, email, password, age, gender, country, bio, photoBytes)
            }
            Spacer(Modifier.height(12.dp))
            AuthLink(model.text("auth_skip")) {
                model.register(name, email, password, age, gender)
            }
            AuthLink(model.text("auth_back")) { step = 1 }
        }
    }
}

@Composable
private fun RowScope.GenderPick(label: String, on: Boolean, tap: () -> Unit) {
    Box(
        Modifier
            .weight(1f)
            .height(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .then(if (on) Modifier.background(ViboGradient) else Modifier.glass(16))
            .clickable(onClick = tap),
        contentAlignment = Alignment.Center,
    ) {
        ViboText(label, modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), size = 14.sp, weight = FontWeight.SemiBold, color = if (on) Color.White else ViboMuted, maxLines = 1, align = TextAlign.Center)
    }
}

@Composable
private fun AuthLink(text: String, onClick: () -> Unit) {
    ViboText(
        text,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        size = 14.sp,
        weight = FontWeight.Medium,
        color = Color(0xFFC4B5FD),
        align = TextAlign.Center,
    )
}

@Composable
private fun AuthField(
    label: String,
    value: String,
    password: Boolean = false,
    revealShow: String = "",
    revealHide: String = "",
    email: Boolean = false,
    number: Boolean = false,
    onValue: (String) -> Unit,
) {
    var visible by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    Column(Modifier.fillMaxWidth()) {
        ViboText(
            label,
            modifier = Modifier.clickable { focusRequester.requestFocus() },
            color = ViboMuted,
            size = 12.sp,
        )
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .glass(16)
                .padding(start = 14.dp, end = if (password) 4.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValue,
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                cursorBrush = SolidColor(Color.White),
                visualTransformation = if (password && !visible) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    keyboardType = when {
                        password -> KeyboardType.Password
                        email -> KeyboardType.Email
                        number -> KeyboardType.Number
                        else -> KeyboardType.Text
                    },
                ),
                modifier = Modifier.weight(1f).fillMaxHeight().focusRequester(focusRequester),
                decorationBox = { inner ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) { inner() }
                },
            )
            if (password) {
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = if (visible) revealHide else revealShow,
                        tint = ViboMuted,
                    )
                }
            }
        }
    }
}

@Composable
fun WelcomeScreen(model: ViboModel) {
    val glow by rememberInfiniteTransition(label = "join").animateFloat(
        initialValue = 0.15f,
        targetValue = 0.55f,
        animationSpec = infiniteRepeatable(tween(1150), RepeatMode.Reverse),
        label = "glow",
    )
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(R.drawable.ic_logo),
                    contentDescription = app.vibo.AppConfig.APP_DISPLAY_NAME,
                    modifier = Modifier.size(32.dp).clip(RoundedCornerShape(7.dp)),
                    contentScale = ContentScale.Crop,
                )
                Spacer(Modifier.width(8.dp))
                ViboText(app.vibo.AppConfig.APP_DISPLAY_NAME, size = 22.sp, weight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
            Collage(live = true)
            ViboText(model.text("real_1"), size = 32.sp, weight = FontWeight.SemiBold)
            ViboText(model.text("real_2"), size = 32.sp, weight = FontWeight.SemiBold, brush = ViboGradient)
            Spacer(Modifier.height(8.dp))
            ViboText(model.text("meet_sub"), color = ViboMuted, size = 15.sp)
            Spacer(Modifier.height(18.dp))
            WelcomePoint(Icons.Filled.Videocam, model.text("welcome_video"), 0)
            Spacer(Modifier.height(10.dp))
            WelcomePoint(Icons.Filled.Groups, model.text("welcome_people"), 1)
            Spacer(Modifier.height(10.dp))
            WelcomePoint(Icons.Filled.Public, model.text("welcome_world"), 2)
            Spacer(Modifier.height(12.dp))
        }
        Column(Modifier.padding(horizontal = 22.dp).padding(bottom = 12.dp)) {
            PrimaryButton(
                model.text("welcome_join"),
                modifier = Modifier.shadow(elevation = (glow * 28).dp, shape = RoundedCornerShape(28.dp), ambientColor = ViboCoral, spotColor = ViboCoral),
            ) { model.showAuth(Screen.Register) }
            Spacer(Modifier.height(4.dp))
            AuthLink(model.text("auth_login_title")) { model.showAuth(Screen.Login) }
            ViboText(
                model.text("age_footer"),
                color = ViboDim,
                size = 12.sp,
                align = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun WelcomePoint(icon: ImageVector, text: String, index: Int) {
    var shown by remember { mutableStateOf(false) }
    val offset by animateDpAsState(
        targetValue = if (shown) 0.dp else 18.dp,
        animationSpec = tween(500, delayMillis = 120 + index * 100),
        label = "point",
    )
    val alpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(500, delayMillis = 120 + index * 100),
        label = "pointAlpha",
    )
    LaunchedEffect(Unit) { shown = true }
    Row(
        Modifier
            .fillMaxWidth()
            .offset(y = offset)
            .graphicsLayer { this.alpha = alpha }
            .glass(16)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Color(0xFFC4B5FD), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        ViboText(text, size = 15.sp, weight = FontWeight.Medium)
    }
}

@Composable
fun OnboardingScreen(model: ViboModel) {
    BackHandler { }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(36.dp))
        ViboText(model.text("conduct_hi"), color = ViboMuted, size = 16.sp, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        ViboText(app.vibo.AppConfig.APP_NAME, size = 34.sp, weight = FontWeight.Bold, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(28.dp))
        ConductCard(Icons.Filled.Favorite, Color(0xFFFF5A9A), model.text("conduct_kind_t"), model.text("conduct_kind_b"))
        ConductCard(Icons.Filled.ThumbUp, Color(0xFFFFB020), model.text("conduct_decent_t"), model.text("conduct_decent_b"))
        ConductCard(Icons.Filled.LocalBar, Color(0xFF2DD4BF), model.text("conduct_healthy_t"), model.text("conduct_healthy_b"))
        Spacer(Modifier.height(24.dp))
        PrimaryButton(model.text("conduct_ok")) { model.finishOnboarding() }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ConductCard(icon: ImageVector, tint: Color, title: String, body: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .glass(24)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(52.dp).clip(CircleShape).background(tint),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            ViboText(title, color = tint, size = 16.sp, weight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            ViboText(body, color = ViboMuted, size = 13.sp)
        }
    }
}

@Composable
private fun Collage(live: Boolean = false) {
    val motion = rememberInfiniteTransition(label = "collage")
    val wave by motion.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400), RepeatMode.Reverse),
        label = "wave",
    )
    val bob = if (live) (wave - 0.5f) * 16f else 0f
    Box(Modifier.fillMaxWidth().height(300.dp)) {
        if (live) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .offset(x = 28.dp, y = 22.dp)
                    .size((150 + wave * 70).dp)
                    .border(2.dp, ViboCoral.copy(alpha = 0.55f * (1f - wave)), CircleShape),
            )
        }
        Box(
            Modifier
                .align(Alignment.TopStart)
                .offset(x = 28.dp, y = (22f + bob).dp)
                .size(150.dp)
                .clip(CircleShape)
                .background(ViboGradient),
        )
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-36).dp, y = (18f - bob).dp)
                .size(108.dp)
                .clip(CircleShape)
                .background(ViboCoral),
        )
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .offset(x = 168.dp, y = (-18).dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF1A2033))
                .border(1.dp, ViboStroke, RoundedCornerShape(14.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .scale(if (live) 0.8f + wave * 0.55f else 1f)
                    .clip(CircleShape)
                    .background(ViboCoral.copy(alpha = if (live) 0.55f + wave * 0.45f else 1f)),
            )
            Spacer(Modifier.width(6.dp))
            ViboText(if (live) "1'e 1 Canlı" else "1'e 1", size = 12.sp, weight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun MatchScreen(model: ViboModel) {
    val online = model.active.size
    LaunchedEffect(Unit) { model.offerDaily() }
    val state = model.state
    val context = LocalContext.current
    val livePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        LiveLog.i("MatchScreen", "perm cam=${granted[Manifest.permission.CAMERA]} mic=${granted[Manifest.permission.RECORD_AUDIO]}")
        if (granted[Manifest.permission.RECORD_AUDIO] == true) model.startMatch()
        else model.ping("live_need_mic")
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeaderIcon(Icons.Filled.Schedule, model.text("activities")) { model.open(Screen.Activities) }
            Spacer(Modifier.width(8.dp))
            HeaderIcon(Icons.Filled.Favorite, model.text("favorites")) { model.selectTab(app.vibo.data.Tab.PROFILE) }
            Spacer(Modifier.weight(1f))
            CoinPill(formatTokens(state.coins)) { model.show(Overlay.Credits) }
        }
        Row(Modifier.padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val faces = model.active.take(4)
            val blurred = !state.vip
            StatCard(
                model,
                model.text("online", mapOf("n" to online.toString())),
                Color(0xFFFF7AB6),
                faces,
                blurred,
                { model.open(Screen.Online) },
                Modifier.weight(1f),
            )
            StatCard(
                model,
                model.text("waiting_n", mapOf("n" to online.toString())),
                ViboViolet,
                faces,
                blurred,
                { model.open(Screen.Online) },
                Modifier.weight(1f),
            )
        }
        Column(
            Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            RadarButton(
                searching = state.searching,
                title = if (state.searching) model.text("searching") else model.text("tap_start"),
                subtitle = if (state.searching) model.text("matching_sub") else model.text("free_match"),
            ) {
                val mic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                val cam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                LiveLog.i("MatchScreen", "tap mic=$mic cam=$cam searching=${state.searching}")
                if (mic && cam) model.startMatch()
                else livePermission.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
            }
        }
        Row(Modifier.padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(GenderFilter.MEN to "men", GenderFilter.ALL to "both", GenderFilter.WOMEN to "women").forEach { (filter, key) ->
                val on = state.gender == filter
                ViboText(
                    model.text(key),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (on) ViboGradient else Brush.linearGradient(listOf(Color(0xFF171C2E), Color(0xFF171C2E))))
                        .clickable { model.setMatchGender(filter) }
                        .padding(vertical = 12.dp),
                    align = TextAlign.Center,
                    weight = FontWeight.SemiBold,
                    size = 14.sp,
                )
            }
        }
        if (!state.emailOk) {
            Column(
                Modifier
                    .padding(18.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF2F6BFF))
                    .clickable { model.verifyEmail() }
                    .padding(12.dp),
            ) {
                ViboText(model.text("email_title"), weight = FontWeight.Bold, size = 14.sp)
                ViboText(model.text("email_sub"), size = 12.sp)
            }
        } else {
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun StatCard(
    model: ViboModel,
    label: String,
    tint: Color,
    faces: List<Person>,
    blurred: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(tint)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Box(Modifier.height(30.dp).fillMaxWidth()) {
            faces.forEachIndexed { index, who ->
                SecretFace(
                    model = model,
                    who = who,
                    modifier = Modifier
                        .offset(x = (index * 18).dp)
                        .size(30.dp)
                        .border(2.dp, tint, CircleShape)
                        .padding(2.dp),
                    letter = 11.sp,
                    blurred = blurred,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        ViboText(label, weight = FontWeight.Bold, size = 13.sp, maxLines = 2)
    }
}

@Composable
private fun HeaderIcon(icon: ImageVector, label: String, tint: Color = Color.White, onClick: () -> Unit) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, ViboStroke, CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun FilterChip(icon: ImageVector, title: String, value: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF171C2E))
            .border(1.dp, ViboStroke, RoundedCornerShape(18.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = ViboMuted, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(4.dp))
            ViboText(title, size = 11.sp, color = ViboMuted, maxLines = 1)
        }
        Spacer(Modifier.height(3.dp))
        ViboText(value, size = 14.sp, weight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun RadarButton(searching: Boolean, title: String, subtitle: String, onClick: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "radar")
    val duration = if (searching) 1200 else 2400
    Box(Modifier.size(300.dp), contentAlignment = Alignment.Center) {
        repeat(3) { index ->
            val progress by transition.animateFloat(
                initialValue = 0.45f,
                targetValue = 1.05f,
                animationSpec = infiniteRepeatable(
                    animation = tween(duration, delayMillis = index * 280, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "ring$index",
            )
            Box(
                Modifier
                    .size(280.dp * progress)
                    .border(1.dp, Color.White.copy(alpha = (1.05f - progress).coerceAtLeast(0f) * 0.45f), CircleShape),
            )
        }
        Box(
            Modifier
                .size(188.dp)
                .background(Brush.radialGradient(listOf(ViboCoral.copy(alpha = 0.35f), Color.Transparent))),
        )
        val press = remember { MutableInteractionSource() }
        val held by press.collectIsPressedAsState()
        val scale by animateFloatAsState(if (held) 0.94f else 1f, tween(90), label = "radar")
        Column(
            Modifier
                .size(158.dp)
                .scale(scale)
                .shadow(24.dp, CircleShape, clip = false, ambientColor = ViboCoral.copy(0.45f), spotColor = ViboViolet.copy(0.5f))
                .clip(CircleShape)
                .background(ViboGradient)
                .clickable(interactionSource = press, indication = ripple(color = Color.White.copy(alpha = 0.35f))) { onClick() },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            ViboText(title, size = 26.sp, weight = FontWeight.SemiBold, align = TextAlign.Center, maxLines = 1)
            ViboText(subtitle, size = 12.sp, color = Color.White.copy(alpha = 0.86f), align = TextAlign.Center, maxLines = 1)
        }
    }
}

@Composable
fun CallScreen(model: ViboModel) {
    val state = model.state
    val current = model.somebody(state.callId.orEmpty())
    val shownName = current?.name ?: model.liveName
    val shownAge = current?.age ?: model.liveAge
    val shownCity = current?.city ?: model.liveCity
    val shownFlag = current?.flag ?: flagOf(model.liveCountry)
    val shownInterests = current?.interests?.joinToString(" · ") { model.text(it) }.orEmpty()
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        LiveLog.i("CallScreen", "perm cam=${result[Manifest.permission.CAMERA]} mic=${result[Manifest.permission.RECORD_AUDIO]}")
        model.liveCall?.resume()
    }
    LaunchedEffect(state.callId, state.searching, model.liveCall != null) {
        LiveLog.i("CallScreen", "callId=${state.callId} searching=${state.searching} live=${model.liveCall != null}")
    }
    var asked by remember { mutableStateOf(false) }
    LaunchedEffect(model.liveCall) {
        val link = model.liveCall ?: return@LaunchedEffect
        if (link.hasPermissions()) {
            link.resume()
        } else if (!asked) {
            asked = true
            launcher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
        } else {
            link.resume()
        }
    }
    var seconds by remember(state.callId) { mutableIntStateOf(0) }
    LaunchedEffect(state.callId, state.searching) {
        if (state.searching) return@LaunchedEffect
        while (true) {
            delay(1000)
            seconds++
        }
    }
    var draft by rememberSaveable(state.callId) { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    fun hideLiveKeyboard() {
        focus.clearFocus(force = true)
        keyboard?.hide()
    }
    val liveMessages = state.callId
        ?.let { id -> model.state.chats.firstOrNull { it.personId == id }?.messages.orEmpty() }
        .orEmpty()
        .takeLast(if (imeVisible) 2 else 3)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val link = model.liveCall
        if (link != null) {
            key(link) {
                AndroidView(
                    factory = { viewContext ->
                        LiveLog.i("CallScreen", "bindRemote factory")
                        app.vibo.data.LiveTextureView(viewContext).also { link.bindRemote(it) }
                    },
                    modifier = Modifier.fillMaxSize(),
                    onRelease = {
                        LiveLog.i("CallScreen", "unbind remote")
                        link.unbind(it)
                    },
                )
            }
        } else if (!state.callId.isNullOrEmpty()) {
            Face(model, state.callId.orEmpty(), shownName.ifEmpty { "?" }, Modifier.fillMaxSize(), 64.sp)
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(0.45f), Color.Transparent, Color.Transparent, Color.Black.copy(0.82f)),
                    ),
                ),
        )
        Column(Modifier.fillMaxSize().imePadding().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.Black.copy(alpha = 0.38f))
                        .clickable {
                            hideLiveKeyboard()
                            model.show(Overlay.Report)
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Shield, contentDescription = null, tint = ViboCoral, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    ViboText(model.text("report"), size = 13.sp, weight = FontWeight.Medium)
                }
                Spacer(Modifier.weight(1f))
                CallHangup(model)
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(ViboGreen))
                Spacer(Modifier.width(6.dp))
                ViboText("%02d:%02d".format(seconds / 60, seconds % 60), size = 13.sp, weight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .width(if (imeVisible) 72.dp else 104.dp)
                        .height(if (imeVisible) 100.dp else 146.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(18.dp)),
                ) {
                    if (link != null) {
                        key(link) {
                            AndroidView(
                                factory = { viewContext ->
                                    LiveLog.i("CallScreen", "bindLocal factory")
                                    app.vibo.data.LiveTextureView(viewContext).also { link.bindLocal(it) }
                                },
                                modifier = Modifier.fillMaxSize(),
                                onRelease = {
                                    LiveLog.i("CallScreen", "unbind local")
                                    link.unbind(it)
                                },
                            )
                        }
                    } else {
                        MeFace(model, Modifier.fillMaxSize(), 22.sp)
                    }
                }
            }
            Spacer(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                    ) { hideLiveKeyboard() },
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(end = if (imeVisible) 8.dp else 8.dp)
                    .heightIn(max = if (imeVisible) 72.dp else 118.dp)
                    .animateContentSize(tween(220)),
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.Bottom),
                horizontalAlignment = Alignment.Start,
            ) {
                liveMessages.forEach { message ->
                    key(message.id) {
                        LiveChatBubble(mine = message.mine, text = message.text, original = message.translation)
                    }
                }
            }
            if (!imeVisible && shownName.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ViboText(if (shownAge > 0) "$shownName, $shownAge" else shownName, size = 22.sp, weight = FontWeight.SemiBold)
                    if (shownFlag.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        ViboText(shownFlag, size = 18.sp)
                    }
                    if (current != null) {
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Filled.Verified, contentDescription = model.text("verified"), tint = Color(0xFFA78BFA), modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val detail = if (shownInterests.isEmpty()) shownCity else "$shownCity · $shownInterests"
                    ViboText(detail, modifier = Modifier.weight(1f), color = Color.White.copy(0.86f), size = 13.sp, maxLines = 1)
                    CoinPill(formatTokens(state.coins))
                }
            }
            val peerId = state.callId
            if (!state.searching && !peerId.isNullOrEmpty()) {
                Spacer(Modifier.height(8.dp))
                if (!state.vip && model.messagesUsed >= 5) {
                    ViboText(model.text("club_messages"), color = ViboMuted, size = 13.sp)
                } else {
                    LiveChatComposer(
                        hint = model.text("message_hint"),
                        draft = draft,
                        onDraft = { draft = it },
                        onSend = {
                            model.send(peerId, draft)
                            draft = ""
                        },
                    )
                }
            }
            if (!imeVisible) {
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircleButton(
                        if (state.muted) Icons.Filled.MicOff else Icons.Filled.Mic,
                        "mic",
                        tint = if (state.muted) ViboCoral else Color.White,
                    ) {
                        hideLiveKeyboard()
                        model.toggleMute()
                    }
                    Row(
                        Modifier
                            .weight(1f)
                            .height(54.dp)
                            .clip(RoundedCornerShape(27.dp))
                            .background(Brush.horizontalGradient(listOf(Color(0xFFFF4F74), Color(0xFFFF7D98))))
                            .clickable {
                                hideLiveKeyboard()
                                model.nextPerson()
                            },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ViboText(model.text("next"), size = 16.sp, weight = FontWeight.SemiBold)
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White)
                    }
                    val friend = state.callId?.let { model.isFriend(it) } == true
                    CircleButton(
                        if (friend) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        model.text("friend_add"),
                        tint = if (friend) ViboCoral else Color.White,
                    ) {
                        hideLiveKeyboard()
                        model.addFriend()
                    }
                    CircleButton(Icons.Filled.CardGiftcard, model.text("gift")) {
                        hideLiveKeyboard()
                        model.show(Overlay.Gift)
                    }
                }
            } else {
                Spacer(Modifier.height(8.dp))
            }
        }
        if (state.searching) {
            Box(Modifier.fillMaxSize().zIndex(8f)) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .drawBehind { drawRect(Color.Black.copy(alpha = 0.55f)) },
                )
                Column(
                    Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (!state.callId.isNullOrEmpty()) {
                        Face(
                            model,
                            state.callId.orEmpty(),
                            shownName.ifEmpty { "?" },
                            Modifier.size(96.dp).clip(CircleShape),
                            28.sp,
                        )
                        Spacer(Modifier.height(14.dp))
                    }
                    ViboText(
                        when {
                            shownName.isNotEmpty() -> model.text("calling_who", mapOf("name" to shownName))
                            state.callId != null -> model.text("calling")
                            else -> model.text("searching_next")
                        },
                        size = 16.sp,
                        weight = FontWeight.SemiBold,
                        align = TextAlign.Center,
                    )
                }
                CallHangup(
                    model,
                    Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = 8.dp, end = 16.dp)
                        .zIndex(9f),
                )
            }
        }
    }
}

@Composable
private fun CallHangup(model: ViboModel, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(ViboCoral)
            .clickable { model.endCall() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.CallEnd, contentDescription = model.text("close"), tint = Color.White, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        ViboText(model.text("close"), size = 13.sp, weight = FontWeight.SemiBold)
    }
}

private data class GiftBit(
    val delay: Int,
    val startX: Float,
    val drift: Float,
    val size: Float,
    val duration: Int,
    val spin: Float,
)

@Composable
fun GiftFlyLayer(gifts: List<FlyingGift>, onFinished: (String) -> Unit) {
    Box(Modifier.fillMaxSize()) {
        gifts.forEach { gift ->
            key(gift.id) {
                GiftBurst(kind = gift.kind, onFinished = { onFinished(gift.id) })
            }
        }
    }
}

@Composable
private fun GiftBurst(kind: String, onFinished: () -> Unit) {
    val emoji = giftEmoji(kind)
    val bits = remember(kind) {
        val rng = kotlin.random.Random(System.nanoTime())
        val count = when (kind) {
            "star" -> 16
            "coffee" -> 9
            else -> 13
        }
        List(count) { index ->
            val hero = index == 0
            GiftBit(
                delay = if (hero) 0 else 70 + index * 55,
                startX = if (hero) 0.5f else 0.12f + rng.nextFloat() * 0.76f,
                drift = (rng.nextFloat() - 0.5f) * if (hero) 0.1f else 0.28f,
                size = if (hero) {
                    when (kind) {
                        "star" -> 86f
                        "coffee" -> 74f
                        else -> 78f
                    }
                } else 26f + rng.nextFloat() * 22f,
                duration = if (hero) 2600 else 2000 + rng.nextInt(900),
                spin = (rng.nextFloat() - 0.5f) * 70f,
            )
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        bits.forEachIndexed { index, bit ->
            GiftParticle(emoji = emoji, bit = bit, width = maxWidth.value, height = maxHeight.value, key = index)
        }
    }
    LaunchedEffect(Unit) {
        delay(3_200)
        onFinished()
    }
}

@Composable
private fun GiftParticle(emoji: String, bit: GiftBit, width: Float, height: Float, key: Int) {
    val progress = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        delay(bit.delay.toLong())
        progress.animateTo(1f, tween(bit.duration, easing = FastOutSlowInEasing))
    }
    val t = progress.value
    val alpha = when {
        t < 0.08f -> t / 0.08f
        t > 0.78f -> ((1f - t) / 0.22f).coerceAtLeast(0f)
        else -> 1f
    }
    val scale = when {
        t < 0.14f -> 0.35f + t / 0.14f * 0.9f
        else -> 1.25f - (t - 0.14f) * 0.35f
    }
    val x = (bit.startX + kotlin.math.sin(t * 6.28318f) * bit.drift) * width - bit.size / 2f
    val y = (1f - t) * (height + bit.size) - bit.size * 0.25f
    ViboText(
        emoji,
        size = bit.size.sp,
        modifier = Modifier
            .offset(x.dp, y.dp)
            .graphicsLayer {
                this.alpha = alpha
                scaleX = scale
                scaleY = scale
                rotationZ = bit.spin * t
            },
    )
}

@Composable
private fun LiveChatBubble(mine: Boolean, text: String, original: String) {
    Column(
        Modifier
            .widthIn(max = 200.dp)
            .clip(
                RoundedCornerShape(
                    topStart = 14.dp,
                    topEnd = 14.dp,
                    bottomEnd = 14.dp,
                    bottomStart = if (mine) 14.dp else 4.dp,
                ),
            )
            .background(
                if (mine) ViboGradient else Brush.linearGradient(listOf(Color(0xB31C2336), Color(0xB31C2336))),
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        ViboText(text, size = 13.sp, maxLines = 1)
        if (original.isNotBlank()) {
            ViboText(original, size = 10.sp, color = if (mine) Color.White.copy(0.7f) else ViboMuted, maxLines = 1)
        }
    }
}

@Composable
private fun LiveChatComposer(hint: String, draft: String, onDraft: (String) -> Unit, onSend: () -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    fun sendAndHide() {
        onSend()
        focus.clearFocus(force = true)
        keyboard?.hide()
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xC7000000))
                .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(22.dp))
                .padding(horizontal = 14.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = draft,
                onValueChange = onDraft,
                textStyle = TextStyle(color = Color.White, fontSize = 16.sp, fontFamily = app.vibo.ui.theme.ViboFont),
                cursorBrush = SolidColor(ViboCoral),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { sendAndHide() }),
                modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                decorationBox = { inner ->
                    Box {
                        if (draft.isEmpty()) ViboText(hint, color = Color.White.copy(0.45f), size = 16.sp)
                        inner()
                    }
                },
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(ViboGradient).clickable(onClick = { sendAndHide() }),
            contentAlignment = Alignment.Center,
        ) {
            ViboText("↑", weight = FontWeight.Bold, size = 16.sp)
        }
    }
}
