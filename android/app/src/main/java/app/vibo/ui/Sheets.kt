package app.vibo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vibo.data.COST_COUNTRY
import app.vibo.data.COST_GENDER
import app.vibo.data.GenderFilter
import app.vibo.data.Lang
import app.vibo.data.Overlay
import app.vibo.data.ClubPlan
import app.vibo.data.LivePack
import app.vibo.data.Pack
import app.vibo.data.Screen
import app.vibo.data.ViboModel
import app.vibo.data.formatTokens
import app.vibo.ui.theme.ViboBg
import app.vibo.ui.theme.ViboCoral
import app.vibo.ui.theme.ViboGold
import app.vibo.ui.theme.ViboGradient
import app.vibo.ui.theme.ViboGreen
import app.vibo.ui.theme.ViboDim
import app.vibo.ui.theme.ViboMuted
import app.vibo.ui.theme.ViboViolet
import androidx.compose.foundation.clickable
import kotlinx.coroutines.delay

@Composable
fun OverlayHost(model: ViboModel) {
    when (val overlay = model.state.overlay) {
        Overlay.None -> Unit
        Overlay.Gender -> GenderSheet(model)
        Overlay.Country -> CountrySheet(model)
        Overlay.Spoken -> SpokenSheet(model)
        is Overlay.Purchase -> PurchaseSheet(model, overlay.pack)
        Overlay.Gift -> GiftSheet(model)
        Overlay.Report -> ReportSheet(model)
        Overlay.Language -> LanguageSheet(model)
        Overlay.Delete -> DeleteSheet(model)
        Overlay.Daily -> DailySheet(model)
        Overlay.Credits -> CreditsSheet(model)
        Overlay.LiveCoins -> LiveCoinsSheet(model)
    }
}

@Composable
private fun GenderSheet(model: ViboModel) {
    var pending by remember { mutableStateOf(model.state.gender) }
    val cost = if (pending == GenderFilter.ALL || pending == model.state.gender || model.state.vip) 0 else COST_GENDER
    ViboSheet(onDismiss = { model.dismiss() }) {
        ViboText(model.text("gender"), size = 20.sp, weight = FontWeight.Bold)
        ViboText(if (model.state.vip) model.text("vip_filters") else model.text("price_banner"), color = ViboMuted, size = 13.sp)
        Spacer(Modifier.height(8.dp))
        ChoiceRow(model.text("all"), model.text("filter_free"), pending == GenderFilter.ALL) { pending = GenderFilter.ALL }
        ChoiceRow(model.text("women"), priceLine(model, COST_GENDER), pending == GenderFilter.WOMEN) { pending = GenderFilter.WOMEN }
        ChoiceRow(model.text("men"), priceLine(model, COST_GENDER), pending == GenderFilter.MEN) { pending = GenderFilter.MEN }
        Spacer(Modifier.height(12.dp))
        PrimaryButton(if (cost == 0) model.text("apply_free") else model.text("apply_cost", mapOf("n" to cost.toString()))) {
            model.applyGender(pending)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun CountrySheet(model: ViboModel) {
    val options = listOf("global", "TR", "BR", "DE", "ES", "SE")
    var pending by remember { mutableStateOf(model.state.country) }
    val cost = if (pending == "global" || pending == model.state.country || model.state.vip) 0 else COST_COUNTRY
    ViboSheet(onDismiss = { model.dismiss() }) {
        ViboText(model.text("country"), size = 20.sp, weight = FontWeight.Bold)
        ViboText(if (model.state.vip) model.text("vip_filters") else model.text("price_banner"), color = ViboMuted, size = 13.sp)
        options.forEach { code ->
            ChoiceRow(
                model.countryLabel(code),
                if (code == "global") model.text("filter_free") else priceLine(model, COST_COUNTRY),
                pending == code,
            ) { pending = code }
        }
        Spacer(Modifier.height(12.dp))
        PrimaryButton(if (cost == 0) model.text("apply_free") else model.text("apply_cost", mapOf("n" to cost.toString()))) {
            model.applyCountry(pending)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SpokenSheet(model: ViboModel) {
    val options = listOf("all", "tr", "en", "de", "pt", "es", "sv")
    ViboSheet(onDismiss = { model.dismiss() }) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            ViboText(model.text("language"), size = 20.sp, weight = FontWeight.Bold)
            ViboText(model.text("filter_free"), color = ViboMuted, size = 13.sp)
            options.forEach { code ->
                ChoiceRow(model.spokenLabel(code), "", model.state.spoken == code) { model.applySpoken(code) }
            }
        }
    }
}

@Composable
private fun PurchaseSheet(model: ViboModel, pack: Pack) {
    ViboSheet(onDismiss = { model.dismiss() }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ViboText(model.text("buy_title"), modifier = Modifier.weight(1f), size = 20.sp, weight = FontWeight.Bold)
            Icon(
                Icons.Filled.Close,
                contentDescription = model.text("close"),
                tint = ViboMuted,
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { model.dismiss() },
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                ViboText("${formatTokens(pack.amount)} ${app.vibo.AppConfig.APP_NAME} ${model.text("coins")}", weight = FontWeight.SemiBold, size = 16.sp)
                val advantage = pack.off?.let { " · $it ${model.text("advantage")}" }.orEmpty()
                ViboText("${pack.unit} / ${model.text("token_unit")}$advantage", color = ViboMuted, size = 13.sp)
            }
            ViboText(pack.price, size = 20.sp, weight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            ViboText("✓", color = Color(0xFF3DDC97), weight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            ViboText(model.text("store_note"), color = ViboMuted, size = 13.sp)
        }
        Spacer(Modifier.height(16.dp))
        PrimaryButton(model.text("buy_now", mapOf("price" to pack.price))) { model.buy(pack) }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun GiftSheet(model: ViboModel) {
    ViboSheet(onDismiss = { model.dismiss() }) {
        GiftPickerPanel(model, model.state.callId.orEmpty())
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ReportSheet(model: ViboModel) {
    val reasons = listOf("reason_nudity", "reason_harass", "reason_fake", "reason_spam", "reason_other")
    ViboSheet(onDismiss = { model.dismiss() }) {
        ViboText(model.text("report_title"), size = 20.sp, weight = FontWeight.Bold)
        ViboText(model.text("report_sub"), color = ViboMuted, size = 13.sp)
        Spacer(Modifier.height(10.dp))
        reasons.forEach { key ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .clickable { model.report(key) }
                    .padding(horizontal = 16.dp)
                    .heightIn(min = 56.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                ViboText(model.text(key), weight = FontWeight.SemiBold, size = 16.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        ViboText(
            model.text("block"),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { model.blockCurrent() },
            color = ViboCoral,
            align = TextAlign.Center,
            weight = FontWeight.SemiBold,
            size = 16.sp,
        )
    }
}

@Composable
private fun LanguageSheet(model: ViboModel) {
    val langs = listOf(
        Lang.TR to "lang_tr",
        Lang.EN to "lang_en",
        Lang.DE to "lang_de",
        Lang.FR to "lang_fr",
        Lang.ES to "lang_es",
        Lang.PT to "lang_pt",
        Lang.IT to "lang_it",
        Lang.PL to "lang_pl",
        Lang.RU to "lang_ru",
        Lang.AR to "lang_ar",
    )
    ViboSheet(onDismiss = { model.dismiss() }) {
        ViboText(model.text("language_title"), size = 20.sp, weight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        langs.forEach { (lang, key) ->
            ChoiceRow(model.text(key), "", model.state.lang == lang) { model.setLang(lang) }
        }
    }
}

@Composable
private fun DeleteSheet(model: ViboModel) {
    ViboSheet(onDismiss = { model.dismiss() }) {
        ViboText(model.text("delete_title"), size = 20.sp, weight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        ViboText(model.text("delete_body"), color = ViboMuted, size = 14.sp)
        Spacer(Modifier.height(16.dp))
        PrimaryButton(model.text("delete_yes"), busy = model.busy) { model.deleteAccount() }
        Spacer(Modifier.height(8.dp))
        ViboText(
            model.text("cancel"),
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).clickable { model.dismiss() },
            color = ViboDim,
            align = TextAlign.Center,
        )
    }
}

@Composable
private fun LiveCoinsSheet(model: ViboModel) {
    var left by remember { mutableIntStateOf(15) }
    LaunchedEffect(Unit) {
        while (left > 0) {
            delay(1_000)
            left--
        }
        model.leaveLiveCoins()
    }
    ViboSheet(onDismiss = { model.leaveLiveCoins() }) {
        ViboText(model.text("live_coins_title"), size = 22.sp, weight = FontWeight.Bold, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        ViboText(model.text("live_coins_sub"), color = ViboMuted, size = 13.sp, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        ViboText(model.text("live_coins_sec", mapOf("n" to left.toString())), color = ViboGold, size = 16.sp, weight = FontWeight.SemiBold, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
            LivePack.entries.forEach { pack ->
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF171C2E))
                        .clickable { model.buyLivePack() }
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ViboText("${formatTokens(pack.amount)} ${model.text("token_unit")}", weight = FontWeight.Bold, size = 16.sp)
                    Spacer(Modifier.height(6.dp))
                    ViboText(pack.price, color = ViboGold, weight = FontWeight.SemiBold, size = 15.sp)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        ViboText(
            model.text("live_coins_leave"),
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).clickable { model.leaveLiveCoins() },
            color = ViboDim,
            align = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun DailySheet(model: ViboModel) {
    val rewards = listOf(5, 5, 10, 10, 15, 15, 20)
    ViboSheet(onDismiss = { model.dismiss() }) {
        ViboText(model.text("daily_title"), size = 22.sp, weight = FontWeight.Bold, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        ViboText(model.text("daily_sub"), color = ViboMuted, size = 13.sp, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        ViboText("${model.text("daily_total")}: ${formatTokens(model.state.coins)}", weight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth(), align = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        rewards.chunked(4).forEachIndexed { rowIndex, row ->
            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                row.forEachIndexed { index, reward ->
                    val number = rowIndex * 4 + index
                    val done = number < model.state.streak
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (done) ViboGreen else Color(0xFF241B45))
                            .padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        ViboText("+$reward", weight = FontWeight.Bold, color = if (done) Color(0xFF06281A) else Color.White)
                        ViboText(model.text("day_n", mapOf("n" to (number + 1).toString())), size = 11.sp, color = if (done) Color(0xFF06281A) else ViboMuted)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Spacer(Modifier.height(8.dp))
        PrimaryButton(
            if (model.state.claimedToday) model.text("daily_done") else model.text("daily_claim"),
            enabled = !model.state.claimedToday,
            busy = model.busy,
        ) {
            if (!model.state.claimedToday) model.claimDaily()
        }
    }
}

@Composable
private fun CreditsSheet(model: ViboModel) {
    ViboSheet(onDismiss = { model.dismiss() }) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            ShopPanel(model, closeable = true)
        }
    }
}

@Composable
fun ShopPanel(model: ViboModel, closeable: Boolean = false) {
    var club by remember { mutableStateOf(false) }
    val perks = listOf("perk_profiles", "perk_messages", "perk_visits", "perk_likes", "perk_filter", "perk_week")
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(ViboGradient)
                .padding(16.dp),
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ViboLogo(mark = 28.dp, wordSize = 20.sp)
                    ViboText("Club", size = 20.sp, weight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
                    Spacer(Modifier.weight(1f))
                    if (closeable) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp).clickable { model.dismiss() },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                ViboText(model.text("club_banner"), size = 14.sp, weight = FontWeight.Medium)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF171C2E))
                .padding(4.dp),
        ) {
            ShopTab(model.text("shop_normal"), !club, Modifier.weight(1f)) { club = false }
            ShopTab(model.text("shop_club"), club, Modifier.weight(1f)) { club = true }
        }
        Spacer(Modifier.height(14.dp))
        if (club) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0xFF171C2E)).padding(horizontal = 14.dp, vertical = 6.dp)) {
                perks.forEach { key ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        ViboText(model.text(key), modifier = Modifier.weight(1f), size = 13.sp)
                        Icon(Icons.Filled.Lock, contentDescription = null, tint = ViboDim, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(18.dp))
                        Icon(Icons.Filled.Check, contentDescription = null, tint = ViboGreen, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                ClubPlan.entries.forEach { plan ->
                    ClubPlanCard(model, plan, Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(12.dp))
            ViboText(model.text("cancel_any"), color = ViboDim, size = 12.sp, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly) {
                ViboText(model.text("shop_privacy"), color = ViboDim, size = 12.sp, modifier = Modifier.clickable { model.open(Screen.Rules) })
                ViboText(model.text("shop_terms"), color = ViboDim, size = 12.sp, modifier = Modifier.clickable { model.open(Screen.Rules) })
                ViboText(model.text("shop_restore"), color = ViboDim, size = 12.sp, modifier = Modifier.clickable { model.buyClub() })
            }
            Spacer(Modifier.height(16.dp))
            CoinPacks(model)
        } else {
            CoinPacks(model)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ShopTab(label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (on) ViboBg else Color.Transparent)
            .clickable { onClick() }
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        ViboText(label, weight = FontWeight.SemiBold, size = 14.sp, color = if (on) Color.White else ViboMuted)
    }
}

@Composable
private fun ClubPlanCard(model: ViboModel, plan: ClubPlan, modifier: Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF171C2E))
            .padding(12.dp),
    ) {
        Box(
            Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(if (plan == ClubPlan.WEEK1000) ViboGreen else ViboViolet)
                .padding(horizontal = 8.dp, vertical = 3.dp),
        ) {
            ViboText(model.text(plan.badgeKey), size = 10.sp, weight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        ViboText(model.text("club_off", mapOf("n" to plan.off)), color = ViboGreen, size = 12.sp, weight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        ViboText(model.text("club_free", mapOf("n" to formatTokens(plan.tokens))), weight = FontWeight.Bold, size = 16.sp)
        Spacer(Modifier.height(2.dp))
        ViboText(model.text("club_week_price", mapOf("price" to plan.price)), color = ViboMuted, size = 13.sp)
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ViboBg)
                .clickable { model.buyClub() }
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            ViboText(model.text("club_pick"), weight = FontWeight.SemiBold, size = 14.sp)
        }
    }
}

@Composable
private fun CoinPacks(model: ViboModel) {
    ViboText(model.text("shop_coins_sub"), color = ViboMuted, size = 13.sp)
    Spacer(Modifier.height(10.dp))
    Pack.entries.forEach { pack ->
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF171C2E))
                .clickable { model.show(Overlay.Purchase(pack)) }
                .padding(16.dp)
                .heightIn(min = 72.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                ViboText("${formatTokens(pack.amount)} ${model.text("token_unit")}", weight = FontWeight.Bold, size = 20.sp)
                ViboText("${pack.unit} / ${model.text("token_unit")}", color = ViboDim, size = 12.sp)
            }
            ViboText(pack.price, size = 20.sp, weight = FontWeight.Bold, color = ViboGold)
        }
    }
}

private fun priceLine(model: ViboModel, cost: Int): String {
    return if (model.state.vip) model.text("vip_filters") else "${formatTokens(cost)} ${model.text("token_unit")}"
}
