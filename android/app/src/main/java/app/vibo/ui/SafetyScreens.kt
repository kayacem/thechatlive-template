package app.vibo.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import app.vibo.data.Screen
import app.vibo.data.ViboModel
import app.vibo.ui.theme.ViboBlue
import app.vibo.ui.theme.ViboCoral
import app.vibo.ui.theme.ViboDim
import app.vibo.ui.theme.ViboGradient
import app.vibo.ui.theme.ViboGreen
import app.vibo.ui.theme.ViboMuted
import app.vibo.ui.theme.ViboViolet
import app.vibo.ui.theme.glass

@Composable
fun SafetyScreen(model: ViboModel) {
    val state = model.state
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth()) {
            BackButton { model.back() }
            ViboText(model.text("safety"), modifier = Modifier.align(Alignment.Center), weight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(18.dp))
        Box(contentAlignment = Alignment.BottomEnd) {
            Box(
                Modifier
                    .size(84.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Brush.radialGradient(listOf(ViboViolet.copy(0.55f), Color(0xFF1A1030)))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Shield, contentDescription = null, tint = Color(0xFFC4B5FD), modifier = Modifier.size(40.dp))
            }
            Box(
                Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(ViboGreen),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = Color(0xFF06281A), modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
        ViboText(model.text("safety_title"), size = 26.sp, weight = FontWeight.Bold, align = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        ViboText(model.text("safety_body"), color = ViboMuted, size = 14.sp, align = TextAlign.Center)
        Spacer(Modifier.height(18.dp))
        SettingRow(
            Icons.Filled.Verified,
            ViboGreen,
            model.text("face"),
            model.text("face_sub"),
            trailing = if (state.verified) model.text("verified") else model.text("not_verified"),
        ) { model.open(Screen.Verify) }
        SettingRow(
            Icons.Filled.PersonOff,
            ViboCoral,
            model.text("blocked"),
            model.text("blocked_sub", mapOf("n" to state.blocked.size.toString())),
        ) { model.open(Screen.Blocked) }
        SettingRow(
            Icons.Filled.Block,
            ViboViolet,
            model.text("reports"),
            model.text("reports_sub"),
            trailing = state.reports.size.toString(),
        ) { model.open(Screen.Reports) }
        SettingRow(Icons.AutoMirrored.Filled.MenuBook, ViboBlue, model.text("rules"), model.text("rules_sub")) { model.open(Screen.Rules) }
        ViboText(
            model.text("legal"),
            modifier = Modifier.fillMaxWidth().glass(18).padding(14.dp),
            color = ViboDim,
            size = 12.sp,
        )
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun RulesScreen(model: ViboModel) {
    val rules = listOf(
        "rules_1_t" to "rules_1_b",
        "rules_2_t" to "rules_2_b",
        "rules_3_t" to "rules_3_b",
        "rules_4_t" to "rules_4_b",
        "rules_5_t" to "rules_5_b",
    )
    DetailColumn(model.text("rules"), onBack = { model.back() }) {
        rules.forEach { (title, body) ->
            Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).glass(20).padding(16.dp)) {
                ViboText(model.text(title), weight = FontWeight.SemiBold, size = 16.sp)
                Spacer(Modifier.height(6.dp))
                ViboText(model.text(body), color = ViboMuted, size = 14.sp)
            }
        }
    }
}

@Composable
fun BlockedScreen(model: ViboModel) {
    val people = model.state.blocked.map { id ->
        val known = model.state.chats.firstOrNull { it.personId == id }?.title
            ?: model.active.firstOrNull { it.id == id }?.name
        app.vibo.data.Person(id, known ?: id, 0, "", "", "", app.vibo.data.GenderFilter.ALL, emptySet(), emptyList())
    }
    DetailColumn(model.text("blocked"), onBack = { model.back() }) {
        if (people.isEmpty()) ViboText(model.text("empty_blocked"), color = ViboMuted)
        people.forEach { who ->
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp).glass(18).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(ViboGradient), contentAlignment = Alignment.Center) {
                    ViboText(who.name.take(1).uppercase(), weight = FontWeight.SemiBold)
                }
                Spacer(Modifier.width(12.dp))
                ViboText(who.name, modifier = Modifier.weight(1f), weight = FontWeight.SemiBold)
                ViboText(
                    model.text("unblock"),
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(0.06f))
                        .clickable { model.unblock(who.id) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    size = 13.sp,
                )
            }
        }
    }
}

@Composable
fun ReportsScreen(model: ViboModel) {
    DetailColumn(model.text("reports"), onBack = { model.back() }) {
        if (model.state.reports.isEmpty()) ViboText(model.text("empty_reports"), color = ViboMuted)
        model.state.reports.forEach { report ->
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).glass(18).padding(14.dp)) {
                Row {
                    ViboText(report.name, modifier = Modifier.weight(1f), weight = FontWeight.SemiBold)
                    ViboText(model.text("report_status"), color = ViboGoldSafe, size = 12.sp)
                }
                ViboText(model.text(report.reasonKey), color = ViboMuted, size = 13.sp)
            }
        }
    }
}

private val ViboGoldSafe = Color(0xFFF6C453)

@Composable
fun VerifyScreen(model: ViboModel) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    val verified = model.state.verified
    DetailColumn(model.text("verify_title"), onBack = { model.back() }) {
        ViboText(if (verified) model.text("verify_done") else model.text("verify_body"), color = ViboMuted, size = 14.sp)
        Spacer(Modifier.height(16.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(360.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(Color.Black),
        ) {
            if (granted) SelfCamera(front = true, modifier = Modifier.fillMaxSize())
            else InitialFill(model.state.meName, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(16.dp))
        if (!verified) {
            PrimaryButton(model.text("verify_btn")) {
                if (!granted) launcher.launch(Manifest.permission.CAMERA) else model.markVerified()
            }
        } else {
            ViboText(model.text("verified"), color = ViboGreen, weight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth(), align = TextAlign.Center)
        }
    }
}

@Composable
private fun DetailColumn(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack)
            Spacer(Modifier.width(12.dp))
            ViboText(title, size = 20.sp, weight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(16.dp))
        content()
        Spacer(Modifier.height(12.dp))
    }
}

