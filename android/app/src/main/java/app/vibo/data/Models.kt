package app.vibo.data

enum class Lang { TR, EN, DE, AR, ES, RU, FR, PT, IT, PL;

    companion object {
        fun device(): Lang {
            val code = java.util.Locale.getDefault().language.uppercase(java.util.Locale.ROOT)
            return entries.firstOrNull { it.name == code } ?: EN
        }
    }
}

enum class Tab { FEED, NEARBY, MATCH, CHATS, PROFILE }

sealed interface FeedLane {
    data object Global : FeedLane
    data object New : FeedLane
    data class Country(val code: String) : FeedLane
}

enum class GenderFilter { ALL, WOMEN, MEN }

sealed interface Screen {
    data object Welcome : Screen
    data object Register : Screen
    data object Login : Screen
    data object Onboarding : Screen
    data class Main(val tab: Tab) : Screen
    data object Call : Screen
    data object Incoming : Screen
    data object Activities : Screen
    data object Wallet : Screen
    data class Thread(val personId: String) : Screen
    data object Vip : Screen
    data object Safety : Screen
    data object Rules : Screen
    data object Blocked : Screen
    data object Reports : Screen
    data object Verify : Screen
    data object ProfileEdit : Screen
    data object Likes : Screen
    data object Visits : Screen
    data object Online : Screen
    data class Peek(val personId: String) : Screen
    data object Host : Screen
    data object Story : Screen
}

data class StoryItem(
    val id: String,
    val userId: String,
    val name: String,
    val createdAt: Int,
    val likes: Int,
    val liked: Boolean,
    val seen: Boolean,
    val mine: Boolean,
)

data class StoryRing(
    val userId: String,
    val name: String,
    val mine: Boolean,
    val hot: Boolean,
    val items: List<StoryItem>,
)

sealed interface Overlay {
    data object None : Overlay
    data object Gender : Overlay
    data object Country : Overlay
    data object Spoken : Overlay
    data class Purchase(val pack: Pack) : Overlay
    data object Gift : Overlay
    data object Report : Overlay
    data object Language : Overlay
    data object Delete : Overlay
    data object Daily : Overlay
    data object Credits : Overlay
    data object LiveCoins : Overlay
}

enum class Pack(
    val amount: Int,
    val price: String,
    val unit: String,
    val off: String?,
    val badgeKey: String?,
) {
    J500(500, "₺249", "₺0,50", null, null),
    J1500(1500, "₺449", "₺0,30", null, null),
}

enum class LivePack(val amount: Int, val price: String) {
    P500(500, "₺249"),
    P1500(1500, "₺449"),
}

enum class ClubPlan(
    val tokens: Int,
    val price: String,
    val off: String,
    val badgeKey: String,
) {
    WEEK1000(1000, "₺239,99", "%50", "club_hot"),
    WEEK2000(2000, "₺454,99", "%70", "club_best"),
}

data class Person(
    val id: String,
    val name: String,
    val age: Int,
    val country: String,
    val flag: String,
    val city: String,
    val gender: GenderFilter,
    val languages: Set<String>,
    val interests: List<String>,
    val lgbtq: Boolean = false,
    val fresh: Boolean = false,
    val hasPhoto: Boolean = false,
    val bio: String = "",
    val username: String = "",
)

data class Msg(
    val mine: Boolean,
    val text: String,
    val translation: String = "",
    val id: String = java.util.UUID.randomUUID().toString(),
    val giftKind: String = parseGiftKind(text).orEmpty(),
) {
    val resolvedGift: String get() = giftKind.ifEmpty { parseGiftKind(text).orEmpty() }
}

sealed interface Stamp {
    data class Clock(val value: String) : Stamp
    data object Yesterday : Stamp
    data object Monday : Stamp
    data object Now : Stamp
}

data class ChatThread(
    val personId: String,
    val messages: List<Msg>,
    val stamp: Stamp,
    val title: String = "",
)

data class Tx(
    val kind: String,
    val detail: String,
    val amount: Int,
    val ref: String = "",
)

data class ReportItem(
    val name: String,
    val reasonKey: String,
    val at: Long,
)

data class ViboState(
    val onboarded: Boolean = false,
    val lang: Lang = Lang.device(),
    val coins: Int = 120,
    val vip: Boolean = false,
    val host: Boolean = false,
    val hostPending: Boolean = false,
    val hostEarned: Int = 0,
    val verified: Boolean = true,
    val gender: GenderFilter = GenderFilter.ALL,
    val country: String = "global",
    val spoken: String = "tr",
    val screen: Screen = Screen.Welcome,
    val overlay: Overlay = Overlay.None,
    val searching: Boolean = false,
    val callId: String? = null,
    val muted: Boolean = false,
    val front: Boolean = true,
    val toast: String? = null,
    val chats: List<ChatThread> = emptyList(),
    val transactions: List<Tx> = emptyList(),
    val reports: List<ReportItem> = emptyList(),
    val blocked: Set<String> = emptySet(),
    val lane: FeedLane = FeedLane.Global,
    val streak: Int = 0,
    val claimedToday: Boolean = false,
    val claimedOn: String = "",
    val emailOk: Boolean = false,
    val locationOn: Boolean = false,
    val nearbyCountry: String = "",
    val activities: List<Activity> = defaultActivities(),
    val meName: String = "",
    val meEmail: String = "",
    val meAge: Int = 0,
    val meCity: String = "",
    val meId: String = "",
    val meUsername: String = "",
    val meGender: String = "",
    val meCountry: String = "",
    val meBio: String = "",
)

data class Activity(val kind: String, val personId: String, val ago: Int)

fun defaultActivities() = emptyList<Activity>()

object Me {
    const val id = "can"
    const val name = "Can"
    const val age = 25
    const val city = "İstanbul"
    const val flag = "🇹🇷"
    val interests = listOf("i_coffee", "i_music", "i_travel")
}

val People = emptyList<Person>()

val CatalogIds = setOf(
    "elif", "kerem", "maya", "sofia", "lukas", "aylin", "nora", "amara", "kenji", "priya",
    "omar", "chloe", "mateo", "hana", "jonas", "leila", "andrei", "fatima", "luca", "aisha",
    "wei", "ingrid", "diego", "camila", "hassan", "emma", "raka", "can", "support",
)

fun isLiveId(id: String): Boolean {
    if (id.length != 6 || id in CatalogIds) return false
    return id.all { it in '0'..'9' || it in 'a'..'f' }
}

fun person(id: String?): Person? = null

const val COIN_TRY = 0.50
const val USD_TRY = 50.60
const val COST_GENDER = 15
const val COST_COUNTRY = 20
const val GIFT_ROSE = 10
const val GIFT_COFFEE = 25
const val GIFT_STAR = 100

data class GiftItem(
    val kind: String,
    val emoji: String,
    val cost: Int,
    val titleKey: String,
)

val GiftCatalog = listOf(
    GiftItem("rose", "🌹", 10, "gift_rose"),
    GiftItem("coffee", "☕", 25, "gift_coffee"),
    GiftItem("teddy", "🧸", 50, "gift_teddy"),
    GiftItem("surprise", "🎁", 80, "gift_surprise"),
    GiftItem("diamond", "💎", 150, "gift_diamond"),
    GiftItem("crown", "👑", 300, "gift_crown"),
    GiftItem("choco", "🍫", 20, "gift_choco"),
    GiftItem("balloon", "🎈", 15, "gift_balloon"),
)

data class FlyingGift(
    val id: String = java.util.UUID.randomUUID().toString(),
    val kind: String,
    val mine: Boolean,
)

fun giftItem(kind: String): GiftItem? = GiftCatalog.firstOrNull { it.kind == kind }

fun giftKindOf(cost: Int): String = GiftCatalog.firstOrNull { it.cost == cost }?.kind ?: "rose"

fun giftEmoji(kind: String): String = giftItem(kind)?.emoji ?: "🌹"

fun giftTitleKey(kind: String): String = giftItem(kind)?.titleKey ?: "gift_rose"

fun giftPayload(kind: String): String = "::gift:$kind::"

fun parseGiftKind(text: String): String? {
    val clean = text.trim()
    if (!clean.startsWith("::gift:") || !clean.endsWith("::")) return null
    val kind = clean.removePrefix("::gift:").removeSuffix("::")
    return if (GiftCatalog.any { it.kind == kind }) kind else null
}

fun formatTry(coins: Int, tryPerCoin: Double = COIN_TRY): String {
    val kurus = kotlin.math.round(coins * tryPerCoin * 100).toInt()
    val whole = kurus / 100
    val frac = kotlin.math.abs(kurus % 100)
    return "₺${formatTokens(whole)},${frac.toString().padStart(2, '0')}"
}

fun formatUsd(coins: Int, usdPerCoin: Double): String {
    val cents = kotlin.math.round(coins * usdPerCoin * 100).toInt()
    val whole = cents / 100
    val frac = kotlin.math.abs(cents % 100)
    return "$${formatTokens(whole)}.${frac.toString().padStart(2, '0')}"
}

fun formatUsdTry(usdTry: Double): String {
    val kurus = kotlin.math.round(usdTry * 100).toInt()
    val whole = kurus / 100
    val frac = kotlin.math.abs(kurus % 100)
    return "1 $ = ₺${formatTokens(whole)},${frac.toString().padStart(2, '0')}"
}

fun formatTokens(value: Int): String {
    val sign = if (value < 0) "-" else ""
    val digits = kotlin.math.abs(value).toString()
    val grouped = digits.reversed().chunked(3).joinToString(".").reversed()
    return sign + grouped
}
