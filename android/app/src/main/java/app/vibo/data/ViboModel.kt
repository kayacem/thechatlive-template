package app.vibo.data

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private val catalogIds = CatalogIds

class ViboModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("vibo", Context.MODE_PRIVATE)
    private val stack = mutableListOf<Screen>()
    private var searchJob: Job? = null
    private var ringJob: Job? = null
    private var liveSpendJob: Job? = null
    private var toastJob: Job? = null
    private var replyJob: Job? = null
    private var dailyOffered = false
    private var dailyWaiting = false
    private var reportTarget: String? = null
    private var reportAlsoBlock = false
    private var sessionWatch: Job? = null
    private var stateLoaded = false
    private var pendingState: JSONObject? = null
    private var flushing = false

    var state by mutableStateOf(ViboState(screen = Screen.Welcome, verified = false, coins = 120))
        private set
    var mePhoto by mutableStateOf<ByteArray?>(null)
    var liveName by mutableStateOf("")
    var liveAge by mutableStateOf(0)
    var liveCity by mutableStateOf("")
    var liveCountry by mutableStateOf("")
    var liveCall by mutableStateOf<LiveCall?>(null)
        private set
    var clock by mutableStateOf(System.currentTimeMillis())
        private set
    var active by mutableStateOf<List<Person>>(emptyList())
        private set
    var countryRanks by mutableStateOf<List<String>>(emptyList())
        private set
    var faces by mutableStateOf<Map<String, ByteArray>>(emptyMap())
        private set
    var stories by mutableStateOf<List<StoryItem>>(emptyList())
        private set
    var storyPhotos by mutableStateOf<Map<String, ByteArray>>(emptyMap())
        private set
    var storyWatch by mutableStateOf("")
        private set
    var meLikes by mutableStateOf(0)
        private set
    var likedIds by mutableStateOf<Set<String>>(emptySet())
        private set
    var likers by mutableStateOf<List<Person>>(emptyList())
        private set
    var meVisits by mutableStateOf(0)
        private set
    var visitedIds by mutableStateOf<Set<String>>(emptySet())
        private set
    var visitors by mutableStateOf<List<Person>>(emptyList())
        private set
    var peeks by mutableStateOf<Map<String, Person>>(emptyMap())
        private set
    var profilesUsed by mutableStateOf(0)
        private set
    var messagesUsed by mutableStateOf(0)
        private set
    var tryPerCoin by mutableStateOf(COIN_TRY)
        private set
    var usdTry by mutableStateOf(USD_TRY)
        private set
    var flyingGifts by mutableStateOf<List<FlyingGift>>(emptyList())
        private set
    private val faceMiss = mutableSetOf<String>()
    private val faceWait = mutableSetOf<String>()
    private val storyMiss = mutableSetOf<String>()
    private val storyWait = mutableSetOf<String>()
    var busy by mutableStateOf(false)
        private set
    private val presence = PresenceClient(
        token = { SecureStore.token(getApplication()) },
        onEvent = { handleSocket(it) },
    )
    private var pendingCall = ""
    private var hangingUp = false

    init {
        LiveLog.bind(getApplication())
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) { presence.open() }
        })
        if (!SecureStore.token(getApplication()).isNullOrEmpty()) {
            state = state.copy(screen = Screen.Main(Tab.FEED))
            watchSession()
            viewModelScope.launch {
                pullState(true)
                pullPresence()
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(5_000)
                clock = System.currentTimeMillis()
                pullPresence()
            }
        }
        viewModelScope.launch { refreshFx() }
    }

    fun cashTry(coins: Int) = formatTry(coins, tryPerCoin)

    fun cashUsd(coins: Int): String {
        val rate = if (usdTry > 0) tryPerCoin / usdTry else tryPerCoin / USD_TRY
        return formatUsd(coins, rate)
    }

    fun fxLine() = formatUsdTry(usdTry)

    private fun takeFx(obj: JSONObject?) {
        if (obj == null) return
        val tryRate = obj.optDouble("tryPerCoin", Double.NaN)
        if (tryRate.isFinite() && tryRate > 0) tryPerCoin = tryRate
        val market = obj.optDouble("usdTry", Double.NaN)
        if (market.isFinite() && market in 25.0..200.0) {
            usdTry = market
            return
        }
        val usdCoin = obj.optDouble("usdPerCoin", Double.NaN)
        if (usdCoin.isFinite() && usdCoin > 0 && usdCoin < 0.02) {
            usdTry = tryPerCoin / usdCoin
        }
    }

    private suspend fun refreshFx() {
        val rate = withContext(Dispatchers.IO) { AuthApi.fetchUsdTry() } ?: return
        usdTry = rate
    }

    fun text(key: String, args: Map<String, String> = emptyMap()) = L10n.t(state.lang, key, args)

    fun ping(key: String) = note(key)

    fun finishOnboarding() {
        stack.clear()
        edit { it.copy(onboarded = true, screen = Screen.Main(Tab.FEED), overlay = Overlay.Daily) }
    }

    fun showAuth(screen: Screen) {
        stack.clear()
        edit(false) { it.copy(screen = screen, overlay = Overlay.None) }
    }

    fun continueRegister(name: String, ageText: String): Boolean {
        val cleanName = name.trim()
        val age = ageText.trim().toIntOrNull() ?: 0
        if (cleanName.length !in 2..40) {
            note("auth_name_len")
            return false
        }
        if (age !in 18..99) {
            note("auth_age_min")
            return false
        }
        return true
    }

    fun continueAccount(email: String, password: String, gender: String): Boolean {
        val cleanEmail = email.trim().lowercase()
        if (gender != "women" && gender != "men" && gender != "other") {
            note("auth_need_gender")
            return false
        }
        if (!validEmail(cleanEmail) || !strongPassword(password)) {
            note("auth_account")
            return false
        }
        return true
    }

    fun register(
        name: String,
        email: String,
        password: String,
        ageText: String,
        gender: String,
        country: String = "",
        bio: String = "",
        photo: ByteArray? = null,
    ) {
        val cleanName = name.trim()
        val cleanEmail = email.trim().lowercase()
        val age = ageText.trim().toIntOrNull() ?: 0
        val cleanCountry = country.trim().uppercase()
        val cleanBio = bio.trim().take(280)
        if (cleanName.length !in 2..40) {
            note("auth_name_len")
            return
        }
        if (age !in 18..99) {
            note("auth_age_min")
            return
        }
        if (gender != "women" && gender != "men" && gender != "other") {
            note("auth_need_gender")
            return
        }
        if (!validEmail(cleanEmail) || !strongPassword(password)) {
            note("auth_account")
            return
        }
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    AuthApi.register(cleanName, cleanEmail, password, age, cleanCountry, "", gender, cleanBio)
                }
                when (result) {
                    is AuthCall.Ok -> {
                        enter(result.user, result.token, fromAuth = true, conduct = true)
                        if (photo != null) savePhoto(photo)
                    }
                    is AuthCall.Fail -> note(result.key)
                }
            } finally {
                busy = false
            }
        }
    }

    fun login(email: String, password: String) {
        if (busy) return
        val cleanEmail = email.trim().lowercase()
        busy = true
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { AuthApi.login(cleanEmail, password) }
                when (result) {
                    is AuthCall.Ok -> enter(result.user, result.token, fromAuth = true)
                    is AuthCall.Fail -> note(result.key)
                }
            } finally {
                busy = false
            }
        }
    }

    fun logout() {
        sessionWatch?.cancel()
        sessionWatch = null
        val token = SecureStore.token(getApplication())
        searchJob?.cancel()
        ringJob?.cancel()
        replyJob?.cancel()
        liveCall?.stop()
        liveCall = null
        stack.clear()
        stateLoaded = false
        pendingState = null
        mePhoto = null
        active = emptyList()
        countryRanks = emptyList()
        faces = emptyMap()
        faceMiss.clear()
        faceWait.clear()
        meLikes = 0
        likedIds = emptySet()
        likers = emptyList()
        clearClub()
        presence.close()
        SecureStore.clear(getApplication())
        prefs.edit().clear().apply()
        edit(false) {
            it.copy(
                meName = "",
                meEmail = "",
                meAge = 0,
                meCity = "",
                meId = "",
                meUsername = "",
                meGender = "",
                meCountry = "",
                meBio = "",
                screen = Screen.Login,
                overlay = Overlay.None,
            )
        }
        if (!token.isNullOrEmpty()) {
            viewModelScope.launch(Dispatchers.IO) { AuthApi.logout(token) }
        }
    }

    fun selectTab(tab: Tab) {
        searchJob?.cancel()
        stack.clear()
        edit(false) { it.copy(screen = Screen.Main(tab), overlay = Overlay.None, searching = false) }
    }

    fun open(screen: Screen) {
        if (state.screen != screen) stack.add(state.screen)
        edit(false) { it.copy(screen = screen, overlay = Overlay.None) }
    }

    fun back() {
        if (state.overlay != Overlay.None) {
            dismiss()
            return
        }
        if (state.screen is Screen.Call) {
            endCall()
            return
        }
        if (state.screen is Screen.Incoming && pendingCall.isNotEmpty()) {
            presence.send(JSONObject().put("type", "reject").put("call", pendingCall).toString())
            pendingCall = ""
        }
        val prev = pop()
        if (prev != null) {
            edit(false) { it.copy(screen = prev) }
            return
        }
        if (state.screen is Screen.Login || state.screen is Screen.Register) {
            edit(false) { it.copy(screen = Screen.Welcome) }
        }
    }

    fun show(overlay: Overlay) = edit(false) { it.copy(overlay = overlay) }

    fun dismiss() {
        if (state.overlay is Overlay.LiveCoins) {
            leaveLiveCoins()
            return
        }
        reportTarget = null
        reportAlsoBlock = false
        edit(false) { it.copy(overlay = Overlay.None) }
    }

    fun leaveLiveCoins() {
        if (state.screen is Screen.Call) {
            endCall()
            return
        }
        reportTarget = null
        reportAlsoBlock = false
        edit(false) { it.copy(overlay = Overlay.None) }
    }

    fun buyLivePack() {
        note("shop_soon")
    }

    fun setLang(lang: Lang) = edit { it.copy(lang = lang, overlay = Overlay.None) }

    fun toggleMute() {
        edit(false) { it.copy(muted = !it.muted) }
        liveCall?.setMuted(state.muted)
    }

    fun flipCamera() {
        edit(false) { it.copy(front = true) }
        liveCall?.setFront(true)
    }

    fun isFriend(id: String) = state.chats.any { it.personId == id }

    fun pool(): List<Person> = staged()

    fun startMatch() {
        LiveLog.i("startMatch", "searching=${state.searching} screen=${state.screen}")
        if (state.searching) {
            searchJob?.cancel()
            state = state.copy(searching = false)
            val token = SecureStore.token(getApplication())
            if (!token.isNullOrEmpty()) {
                viewModelScope.launch(Dispatchers.IO) { AuthApi.liveLeave(token, "") }
            }
            return
        }
        if (!state.host && state.coins <= 0) {
            show(Overlay.LiveCoins)
            return
        }
        searchJob?.cancel()
        state = state.copy(searching = true, toast = null)
        searchJob = viewModelScope.launch { seekLive(true) }
    }

    fun nextPerson() {
        LiveLog.i("nextPerson", "screen=${state.screen} live=${liveCall != null}")
        if (state.screen !is Screen.Call) return
        if (!state.host && state.coins <= 0) {
            showLiveCoins()
            return
        }
        stopLiveSpend()
        searchJob?.cancel()
        liveCall?.stop()
        liveCall = null
        liveName = ""
        liveAge = 0
        liveCity = ""
        liveCountry = ""
        flyingGifts = emptyList()
        state = state.copy(searching = true, callId = null)
        searchJob = viewModelScope.launch { seekLive(false) }
    }

    fun endCall() {
        hangingUp = true
        LiveLog.i("endCall", "screen=${state.screen} live=${liveCall != null} pending=${pendingCall.isNotEmpty()}")
        stopLiveSpend()
        searchJob?.cancel()
        ringJob?.cancel()
        val call = pendingCall
        pendingCall = ""
        presence.send(JSONObject().put("type", "reject").put("call", call).toString())
        viewModelScope.launch(Dispatchers.IO) {
            val token = SecureStore.token(getApplication()).orEmpty()
            if (token.isNotEmpty()) AuthApi.liveLeave(token, call)
        }
        val hadCall = liveCall != null
        liveCall?.stop()
        liveCall = null
        liveName = ""
        liveAge = 0
        liveCity = ""
        liveCountry = ""
        flyingGifts = emptyList()
        var prev = pop()
        while (prev is Screen.Call) prev = pop()
        val destination = prev ?: Screen.Main(Tab.MATCH)
        state = state.copy(searching = false, screen = destination, callId = null, overlay = Overlay.None)
        if (hadCall) Ads.onCallFinished(state.vip)
    }

    private suspend fun seekLive(push: Boolean) {
        val token = SecureStore.token(getApplication())
        if (token.isNullOrEmpty()) {
            state = state.copy(searching = false)
            note("auth_offline")
            return
        }
        val body = JSONObject()
            .put("gender", state.meGender)
            .put("country", state.meCountry)
            .put("wantGender", state.gender.name)
            .put("wantCountry", state.country)
            .put("blocked", JSONArray(state.blocked.toList()))
        while (true) {
            if (push) {
                val screen = state.screen
                if (liveCall != null || screen is Screen.Call) return
                if (screen !is Screen.Main || screen.tab != Tab.MATCH) {
                    state = state.copy(searching = false)
                    withContext(Dispatchers.IO) { AuthApi.liveLeave(token, "") }
                    return
                }
            }
            val ticket = withContext(Dispatchers.IO) { AuthApi.liveJoin(token, body) }
            if (ticket.failed) {
                LiveLog.e("seekLive", "join failed")
                state = state.copy(searching = false)
                note("auth_offline")
                return
            }
            if (ticket.matched) {
                LiveLog.i("seekLive", "matched call=${ticket.callId} peer=${ticket.peerId} role=${ticket.role}")
                beginLive(ticket, token, push)
                return
            }
            delay(500)
        }
    }

    private fun beginLive(ticket: LiveTicket, token: String, push: Boolean) {
        LiveLog.i(
            "beginLive",
            "peer=${ticket.peerId} role=${ticket.role} call=${ticket.callId} ice=${ticket.ice.length()} push=$push screen=${state.screen}",
        )
        if (push && state.screen !is Screen.Call) stack.add(state.screen)
        liveName = ticket.peerName
        liveAge = ticket.peerAge
        liveCity = ticket.peerCity
        liveCountry = ticket.peerCountry
        liveCall?.stop()
        val link = LiveCall(getApplication())
        link.onRemoteGone = { remoteEnded() }
        link.onGift = { receiveGift(it) }
        link.prepare()
        liveCall = link
        state = state.copy(
            searching = false,
            screen = Screen.Call,
            callId = ticket.peerId,
            muted = false,
            front = true,
        )
        runCatching { link.start(token, ticket.callId, ticket.role, ticket.ice) }
            .onFailure { err ->
                LiveLog.e("beginLive", "start threw", err)
                if (liveCall === link) {
                    liveCall = null
                    note("auth_offline")
                    endCall()
                }
            }
        startLiveSpend()
        if (!state.host && state.coins <= 0) showLiveCoins()
    }

    private fun startLiveSpend() {
        liveSpendJob?.cancel()
        liveSpendJob = viewModelScope.launch {
            while (isActive) {
                delay(2_000)
                if (state.screen !is Screen.Call) return@launch
                if (state.searching || state.overlay is Overlay.LiveCoins) continue
                spendLiveCoin()
            }
        }
    }

    private fun stopLiveSpend() {
        liveSpendJob?.cancel()
        liveSpendJob = null
    }

    private fun showLiveCoins() {
        if (state.overlay is Overlay.LiveCoins) return
        show(Overlay.LiveCoins)
    }

    private suspend fun spendLiveCoin() {
        if (!state.host && state.coins <= 0) {
            showLiveCoins()
            return
        }
        val token = SecureStore.token(getApplication())
        val wallet = if (!token.isNullOrEmpty()) {
            withContext(Dispatchers.IO) { AuthApi.liveTick(token) }
        } else null
        val host = wallet?.optBoolean("host", state.host) ?: state.host
        val fallback = if (host) state.coins else (state.coins - 1).coerceAtLeast(0)
        val coins = wallet?.optInt("coins", fallback) ?: fallback
        val earned = wallet?.optInt("hostEarned", state.hostEarned) ?: state.hostEarned
        edit(false) {
            it.copy(
                coins = coins.coerceAtLeast(0),
                host = host || it.host,
                hostEarned = earned.coerceAtLeast(0),
            )
        }
        if (!host && (wallet?.optBoolean("empty") == true || coins <= 0)) showLiveCoins()
    }

    private fun remoteEnded() {
        LiveLog.i("remoteEnded", "screen=${state.screen}")
        if (state.screen !is Screen.Call) return
        note("live_ended")
        endCall()
    }

    fun applyGender(filter: GenderFilter) {
        if (filter == state.gender) {
            dismiss()
            return
        }
        val cost = if (filter == GenderFilter.ALL || state.vip) 0 else COST_GENDER
        if (state.coins < cost) {
            note("need_coins")
            return
        }
        val detail = filter.name.lowercase()
        edit {
            it.copy(
                gender = filter,
                coins = it.coins - cost,
                overlay = Overlay.None,
                transactions = if (cost == 0) it.transactions else listOf(Tx("gender", detail, -cost)) + it.transactions,
            )
        }
        if (cost > 0) note("filter_applied")
    }

    fun applyCountry(code: String) {
        if (code == state.country) {
            dismiss()
            return
        }
        val cost = if (code == "global" || state.vip) 0 else COST_COUNTRY
        if (state.coins < cost) {
            note("need_coins")
            return
        }
        edit {
            it.copy(
                country = code,
                coins = it.coins - cost,
                overlay = Overlay.None,
                transactions = if (cost == 0) it.transactions else listOf(Tx("country", code, -cost)) + it.transactions,
            )
        }
        if (cost > 0) note("filter_applied")
    }

    fun applySpoken(code: String) = edit { it.copy(spoken = code, overlay = Overlay.None) }

    private fun staged(): List<Person> {
        return active.filter { it.id !in state.blocked && isLiveId(it.id) }
    }

    fun feed(): List<Person> {
        val pool = staged()
        return when (val lane = state.lane) {
            FeedLane.Global -> pool
            FeedLane.New -> pool.filter { it.fresh }
            is FeedLane.Country -> pool.filter {
                val code = it.country.trim()
                code.isEmpty() || code.equals(lane.code, ignoreCase = true)
            }
        }
    }

    fun feedLanes(): List<FeedLane> {
        val ranked = countryOrder()
        val selected = (state.lane as? FeedLane.Country)?.code?.trim()?.uppercase()
        val codes = if (selected != null && selected.length == 2 && selected !in ranked) ranked + selected else ranked
        return listOf(FeedLane.Global, FeedLane.New) + codes.map { FeedLane.Country(it) }
    }

    fun laneLabel(lane: FeedLane): String = when (lane) {
        FeedLane.Global -> text("lane_global")
        FeedLane.New -> "${text("lane_new")} (${active.count { it.fresh }})"
        is FeedLane.Country -> {
            val flag = flagOf(lane.code)
            val name = countryLabel(lane.code)
            if (flag.isNotEmpty()) "$flag $name" else name
        }
    }

    private fun countryOrder(): List<String> {
        val ranked = countryRanks.map { it.trim().uppercase() }.filter { it.length == 2 }.distinct()
        if (ranked.isNotEmpty()) return ranked
        return active
            .map { it.country.trim().uppercase() }
            .filter { it.length == 2 }
            .groupingBy { it }.eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key }
    }

    fun nearby(): List<Person> = staged()

    fun isLiked(id: String) = id in likedIds

    fun toggleLike(who: Person) {
        if (who.id.isEmpty() || who.id == state.meId) return
        val token = SecureStore.token(getApplication()) ?: return
        val on = who.id !in likedIds
        likedIds = if (on) likedIds + who.id else likedIds - who.id
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { AuthApi.toggleLike(token, who.id) }
            if (result == null) {
                likedIds = if (on) likedIds - who.id else likedIds + who.id
                note("auth_offline")
            } else {
                likedIds = if (result) likedIds + who.id else likedIds - who.id
            }
        }
    }

    private fun applyLiked(json: JSONObject) {
        meLikes = json.optInt("count", meLikes + 1)
        val from = json.optJSONObject("from") ?: return
        val who = personFrom(from) ?: return
        likers = listOf(who) + likers.filter { it.id != who.id }
        wantFace(who.id)
        note("liked_you", mapOf("name" to who.name))
    }

    private suspend fun loadLikes(token: String) {
        val pack = withContext(Dispatchers.IO) { AuthApi.loadLikes(token) } ?: return
        meLikes = pack.received
        likedIds = pack.liked
        likers = pack.people.filter { it.id !in catalogIds }
        pullFaces(likers)
    }

    private fun clearClub() {
        meVisits = 0
        visitedIds = emptySet()
        visitors = emptyList()
        peeks = emptyMap()
        profilesUsed = 0
        messagesUsed = 0
    }

    fun somebody(id: String): Person? {
        if (!isLiveId(id)) return null
        return peeks[id] ?: visitors.firstOrNull { it.id == id } ?: likers.firstOrNull { it.id == id }
            ?: active.firstOrNull { it.id == id }
    }

    fun openPeek(who: Person) {
        if (who.id.isEmpty() || who.id == state.meId) return
        val token = SecureStore.token(getApplication()) ?: return
        viewModelScope.launch {
            when (val result = withContext(Dispatchers.IO) { AuthApi.openVisit(token, who.id) }) {
                is VisitCall.Ok -> {
                    peeks = peeks + (result.who.id to result.who)
                    visitedIds = visitedIds + result.who.id
                    profilesUsed = result.used
                    wantFace(result.who.id)
                    open(Screen.Peek(result.who.id))
                }
                VisitCall.Club -> needClub("club_profiles")
                VisitCall.Failed -> note("auth_offline")
            }
        }
    }

    private fun needClub(key: String) {
        note(key)
        if (state.screen !is Screen.Vip) open(Screen.Vip)
    }

    private fun applyVisit(json: JSONObject) {
        meVisits = json.optInt("count", meVisits + 1)
        note("visit_title")
        val from = json.optJSONObject("from") ?: return
        val who = personFrom(from) ?: return
        visitors = listOf(who) + visitors.filter { it.id != who.id }
        wantFace(who.id)
    }

    private suspend fun loadVisits(token: String) {
        val pack = withContext(Dispatchers.IO) { AuthApi.loadVisits(token) } ?: return
        meVisits = pack.received
        visitedIds = pack.visited
        visitors = pack.people.filter { it.id !in catalogIds }
        profilesUsed = pack.profilesUsed
        messagesUsed = pack.messagesUsed
        pullFaces(pack.people)
    }

    fun face(id: String): ByteArray? = faces[id]

    private fun pullFaces(people: List<Person>) {
        people.forEach { wantFace(it.id) }
    }

    fun wantFace(id: String, attempt: Int = 0) {
        if (id.isEmpty() || id == "support" || id in catalogIds || id in faces || id in faceMiss || id in faceWait) return
        val token = SecureStore.token(getApplication()) ?: return
        faceWait.add(id)
        viewModelScope.launch {
            val photo = withContext(Dispatchers.IO) { AuthApi.loadPeoplePhoto(token, id) }
            faceWait.remove(id)
            when (photo) {
                is RemotePhoto.Image -> faces = faces + (id to photo.bytes)
                RemotePhoto.None -> faceMiss.add(id)
                RemotePhoto.Failed -> if (attempt < 4) {
                    delay(800L * (attempt + 1))
                    wantFace(id, attempt + 1)
                }
            }
        }
    }

    fun refreshStories() {
        val token = SecureStore.token(getApplication()) ?: return
        viewModelScope.launch {
            val rows = withContext(Dispatchers.IO) { AuthApi.loadStories(token) } ?: return@launch
            stories = rows.filter { it.userId !in state.blocked && it.userId !in catalogIds }
            stories.forEach { wantFace(it.userId) }
        }
    }

    fun postStory(bytes: ByteArray) {
        val token = SecureStore.token(getApplication()) ?: return
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { AuthApi.postStory(token, bytes) }
            if (ok) {
                note("story_posted")
                refreshStories()
            } else {
                note("story_fail")
            }
        }
    }

    fun storyRings(): List<StoryRing> {
        val me = state.meId
        return stories.groupBy { it.userId }.values.map { items ->
            val ordered = items.sortedBy { it.createdAt }
            val mine = ordered.any { it.mine } || ordered.firstOrNull()?.userId == me
            StoryRing(
                userId = ordered.first().userId,
                name = ordered.first().name,
                mine = mine,
                hot = mine || ordered.any { !it.seen },
                items = ordered,
            )
        }.sortedWith(
            compareByDescending<StoryRing> { it.mine }
                .thenByDescending { it.hot }
                .thenByDescending { it.items.lastOrNull()?.createdAt ?: 0 },
        )
    }

    fun storyPlaylist(): List<StoryItem> = storyRings().flatMap { it.items }

    fun watchingStory(): StoryItem? =
        stories.firstOrNull { it.id == storyWatch } ?: storyPlaylist().firstOrNull { it.id == storyWatch }

    fun openStories(userId: String) {
        val ring = storyRings().firstOrNull { it.userId == userId } ?: return
        val start = ring.items.firstOrNull { !it.seen } ?: ring.items.firstOrNull() ?: return
        storyWatch = start.id
        wantStoryPhoto(start.id)
        storyPlaylist().dropWhile { it.id != start.id }.drop(1).firstOrNull()?.let { wantStoryPhoto(it.id) }
        markStorySeen(start.id)
        if (state.screen !is Screen.Story) open(Screen.Story)
    }

    fun storyStep(delta: Int) {
        val ids = storyPlaylist().map { it.id }
        val index = ids.indexOf(storyWatch)
        if (index < 0) {
            back()
            return
        }
        val next = index + delta
        if (next !in ids.indices) {
            if (delta > 0) back()
            return
        }
        storyWatch = ids[next]
        wantStoryPhoto(ids[next])
        if (next + 1 in ids.indices) wantStoryPhoto(ids[next + 1])
        markStorySeen(ids[next])
    }

    fun toggleStoryLike() {
        val id = storyWatch
        if (id.isEmpty()) return
        val token = SecureStore.token(getApplication()) ?: return
        val current = stories.firstOrNull { it.id == id } ?: return
        val was = current.liked
        stories = stories.map {
            if (it.id != id) it else it.copy(liked = !was, likes = maxOf(0, it.likes + if (was) -1 else 1))
        }
        viewModelScope.launch {
            val pack = withContext(Dispatchers.IO) { AuthApi.toggleStoryLike(token, id) } ?: return@launch
            stories = stories.map {
                if (it.id != id) it else it.copy(liked = pack.first, likes = pack.second)
            }
        }
    }

    fun markStorySeen(id: String) {
        if (stories.any { it.id == id && !it.seen }) {
            stories = stories.map { if (it.id == id) it.copy(seen = true) else it }
        }
        val token = SecureStore.token(getApplication()) ?: return
        viewModelScope.launch { withContext(Dispatchers.IO) { AuthApi.viewStory(token, id) } }
    }

    fun storyPhoto(id: String): ByteArray? = storyPhotos[id]

    fun wantStoryPhoto(id: String, attempt: Int = 0) {
        if (id.isEmpty() || id in storyPhotos || id in storyMiss || id in storyWait) return
        val token = SecureStore.token(getApplication()) ?: return
        storyWait.add(id)
        viewModelScope.launch {
            val photo = withContext(Dispatchers.IO) { AuthApi.loadStoryPhoto(token, id) }
            storyWait.remove(id)
            when (photo) {
                is RemotePhoto.Image -> storyPhotos = storyPhotos + (id to photo.bytes)
                RemotePhoto.None -> storyMiss.add(id)
                RemotePhoto.Failed -> if (attempt < 4) {
                    delay(800L * (attempt + 1))
                    wantStoryPhoto(id, attempt + 1)
                }
            }
        }
    }

    fun directory(): List<Person> = nearby()

    fun seen(id: String): Pair<Boolean, String> {
        val minutes = presenceMinutes(id)
        return if (minutes == 0) true to text("seen_now") else false to text("seen_min", mapOf("n" to minutes.toString()))
    }

    private fun presenceMinutes(id: String): Int {
        var hash = 0
        id.forEach { hash = (hash * 31 + it.code) and 0x7fffffff }
        val pos = ((clock / 12_000L).toInt() + hash) % 12
        if (pos < 4) return 0
        return (pos - 3) * (2 + hash % 7)
    }

    fun setLane(lane: FeedLane) = edit(false) { it.copy(lane = lane) }

    fun setMatchGender(filter: GenderFilter) = edit(false) { it.copy(gender = filter) }

    fun openIncoming(id: String) {
        stack.add(state.screen)
        edit(false) {
            it.copy(
                screen = Screen.Incoming,
                callId = id,
                activities = listOf(Activity("visit", id, 0)) + it.activities,
            )
        }
    }

    fun acceptIncoming() {
        if (pendingCall.isEmpty()) {
            back()
            return
        }
        if (!presence.send(JSONObject().put("type", "accept").put("call", pendingCall).toString())) {
            note("auth_offline")
        }
    }

    fun openLiveChat(who: Person) {
        if (state.chats.none { it.personId == who.id }) {
            edit(false) {
                it.copy(chats = listOf(ChatThread(who.id, emptyList(), Stamp.Now, who.name)) + it.chats)
            }
        }
        open(Screen.Thread(who.id))
    }

    fun invite(who: Person) {
        hangingUp = false
        LiveLog.i("invite", "to=${who.id} screen=${state.screen}")
        if (state.screen is Screen.Call || state.screen is Screen.Incoming) return
        if (!state.host && state.coins <= 0) {
            show(Overlay.LiveCoins)
            return
        }
        liveName = who.name
        liveAge = who.age
        liveCity = who.city
        liveCountry = who.country
        if (!presence.send(JSONObject().put("type", "call").put("to", who.id).toString())) {
            presence.open()
            note("auth_offline")
            return
        }
        stack.add(state.screen)
        state = state.copy(screen = Screen.Call, callId = who.id, searching = true, overlay = Overlay.None, toast = null)
        watchRing()
    }

    private fun watchRing() {
        ringJob?.cancel()
        ringJob = viewModelScope.launch {
            delay(35_000)
            if (state.screen is Screen.Call && liveCall == null) {
                note("no_people")
                endCall()
            }
        }
    }

    private fun handleSocket(json: JSONObject, fromPoll: Boolean = false) {
        when (json.optString("type")) {
            "active" -> {
                val next = activePeople(json).orEmpty().filter { it.id !in state.blocked && isLiveId(it.id) }
                if (fromPoll && next.isEmpty() && active.isNotEmpty()) return
                active = next
                countryRanks = countryRanksFrom(json)
                pullFaces(active)
            }
            "inbox" -> applyInbox(json)
            "chat" -> applyChat(json)
            "incoming" -> showIncoming(json)
            "ringing" -> {
                val call = json.optString("call")
                if (hangingUp || state.screen !is Screen.Call) {
                    if (call.isNotEmpty()) {
                        presence.send(JSONObject().put("type", "reject").put("call", call).toString())
                    }
                    pendingCall = ""
                } else {
                    pendingCall = call
                }
            }
            "matched" -> {
                searchJob?.cancel()
                ringJob?.cancel()
                if (hangingUp || (state.screen !is Screen.Call && state.screen !is Screen.Incoming)) {
                    val call = json.optString("call")
                    presence.send(JSONObject().put("type", "reject").put("call", call).toString())
                    viewModelScope.launch(Dispatchers.IO) {
                        val token = SecureStore.token(getApplication()).orEmpty()
                        if (token.isNotEmpty()) AuthApi.liveLeave(token, call)
                    }
                    return
                }
                openMatched(json)
            }
            "rejected" -> {
                pendingCall = ""
                note("live_ended")
                when {
                    state.screen is Screen.Incoming -> {
                        val prev = pop()
                        if (prev != null) state = state.copy(screen = prev)
                    }
                    state.screen is Screen.Call && liveCall == null -> endCall()
                }
            }
            "call_fail" -> {
                note("no_people")
                if (state.screen is Screen.Call && liveCall == null) endCall()
            }
            "call_busy" -> {
                note("call_busy")
                if (state.screen is Screen.Call && liveCall == null) endCall()
            }
            "liked" -> applyLiked(json)
            "visit" -> applyVisit(json)
            "club_messages" -> needClub("club_messages")
            "gift" -> applyGift(json)
            "wallet" -> applyWallet(json)
            "need_coins" -> {
                applyWallet(json)
                note("need_coins")
            }
        }
    }

    private fun applyInbox(json: JSONObject) {
        val rows = json.optJSONArray("threads") ?: return
        val threads = buildList {
            for (index in 0 until rows.length()) {
                val row = rows.optJSONObject(index) ?: continue
                val id = row.optString("id")
                if (id.isEmpty()) continue
                val messages = row.optJSONArray("messages")
                val items = buildList {
                    if (messages != null) {
                        for (cursor in 0 until messages.length()) {
                            val item = messages.optJSONObject(cursor) ?: continue
                            add(incomingMsg(item))
                        }
                    }
                }
                add(ChatThread(id, items, Stamp.Now, row.optString("title")))
            }
        }
        state = state.copy(chats = threads + state.chats.filter { it.personId == "support" })
        threads.forEach { wantFace(it.personId) }
    }

    private fun applyChat(json: JSONObject) {
        val mine = json.optBoolean("mine")
        val peer = if (mine) json.optString("to") else json.optString("from")
        val text = json.optString("text")
        val id = json.optString("id")
        if (peer.isEmpty() || text.isEmpty()) return
        val title = if (mine) {
            state.chats.firstOrNull { it.personId == peer }?.title ?: active.firstOrNull { it.id == peer }?.name.orEmpty()
        } else json.optString("name")
        val chats = state.chats.toMutableList()
        val index = chats.indexOfFirst { it.personId == peer }
        val original = json.optString("original")
        val translation = if (!mine && original.isNotEmpty() && original != text) original else ""
        val gift = json.optString("gift").ifEmpty { parseGiftKind(text).orEmpty() }
        val message = Msg(mine, text, translation, id, gift)
        if (index >= 0) {
            val thread = chats[index]
            if (thread.messages.any { it.id == id && id.isNotEmpty() }) return
            chats[index] = thread.copy(messages = thread.messages + message, stamp = Stamp.Now, title = thread.title.ifEmpty { title })
        } else {
            chats.add(0, ChatThread(peer, listOf(message), Stamp.Now, title))
        }
        if (mine && gift.isEmpty()) messagesUsed += 1
        state = state.copy(chats = chats)
        wantFace(peer)
    }

    private fun incomingMsg(item: JSONObject): Msg {
        val mine = item.optBoolean("mine")
        val text = item.optString("text")
        val original = item.optString("original")
        val translation = if (!mine && original.isNotEmpty() && original != text) original else ""
        val gift = item.optString("gift").ifEmpty { parseGiftKind(text).orEmpty() }
        return Msg(mine, text, translation, item.optString("id"), gift)
    }

    private fun showIncoming(json: JSONObject) {
        if (state.screen is Screen.Call || state.screen is Screen.Incoming || liveCall != null) return
        hangingUp = false
        val peer = json.optJSONObject("peer") ?: return
        pendingCall = json.optString("call")
        liveName = peer.optString("name")
        liveAge = peer.optInt("age")
        liveCity = peer.optString("city")
        liveCountry = peer.optString("country")
        personFrom(peer)?.let { who ->
            peeks = peeks + (who.id to who)
        }
        if (state.screen != Screen.Incoming) stack.add(state.screen)
        state = state.copy(screen = Screen.Incoming, callId = peer.optString("id"), overlay = Overlay.None)
        wantFace(peer.optString("id"))
    }

    private fun openMatched(json: JSONObject) {
        LiveLog.i("openMatched", "call=${json.optString("call")} role=${json.optString("role")}")
        val peer = json.optJSONObject("peer") ?: return
        val token = SecureStore.token(getApplication()).orEmpty()
        if (token.isEmpty()) return
        pendingCall = ""
        val ticket = LiveTicket(
            matched = true,
            callId = json.optString("call"),
            role = json.optString("role"),
            peerId = peer.optString("id"),
            peerName = peer.optString("name"),
            peerAge = peer.optInt("age"),
            peerCity = peer.optString("city"),
            peerCountry = peer.optString("country"),
            ice = json.optJSONArray("ice") ?: org.json.JSONArray(),
        )
        beginLive(ticket, token, false)
    }

    fun offerDaily() {
        if (!stateLoaded) {
            dailyWaiting = true
            return
        }
        settleDaily()
        if (dailyOffered || state.claimedToday || state.streak >= 7) return
        dailyOffered = true
        show(Overlay.Daily)
    }

    fun claimDaily() {
        val token = SecureStore.token(getApplication())
        if (token.isNullOrEmpty()) {
            note("auth_offline")
            return
        }
        if (busy) return
        busy = true
        viewModelScope.launch {
            val wallet = try {
                withContext(Dispatchers.IO) { AuthApi.daily(token) }
            } finally {
                busy = false
            }
            if (wallet == null) {
                note("auth_offline")
                return@launch
            }
            edit {
                it.copy(
                    coins = wallet.optInt("coins", it.coins),
                    streak = wallet.optInt("streak", it.streak),
                    claimedOn = wallet.optString("claimedOn", it.claimedOn),
                    claimedToday = wallet.optBoolean("claimedToday", true),
                    overlay = Overlay.None,
                    transactions = if (wallet.optInt("reward") > 0) {
                        listOf(Tx("pack", wallet.optInt("reward").toString(), wallet.optInt("reward"), "DAILY")) + it.transactions
                    } else it.transactions,
                )
            }
            takeFx(wallet)
            if (wallet.optInt("reward") > 0) note("daily_done")
        }
    }

    private fun settleDaily() {
        val today = dayKey()
        val yesterday = dayKey(java.time.LocalDate.now().minusDays(1))
        var on = state.claimedOn
        if (on.isEmpty() && state.claimedToday) on = today
        var streak = state.streak
        if (on != today && on != yesterday) streak = 0
        val claimed = on == today
        if (on == state.claimedOn && streak == state.streak && claimed == state.claimedToday) return
        edit { it.copy(claimedOn = on, streak = streak, claimedToday = claimed) }
    }

    private fun flushDaily() {
        if (!dailyWaiting) return
        dailyWaiting = false
        offerDaily()
    }

    private fun dayKey(date: java.time.LocalDate = java.time.LocalDate.now()): String = date.toString()

    fun verifyEmail() {
        edit { it.copy(emailOk = true) }
        note("email_done")
    }

    fun placeNearby(country: String) {
        val first = !state.locationOn
        edit(false) { it.copy(locationOn = true, nearbyCountry = country.uppercase()) }
        if (first) note("nearby_on")
    }

    fun buyClub() {
        edit { it.copy(overlay = Overlay.None) }
        note("shop_soon")
    }

    fun completion(): Int {
        var score = 25
        if (mePhoto != null) score += 25
        if (state.meCountry.isNotEmpty()) score += 25
        if (state.meBio.isNotEmpty()) score += 25
        return score
    }

    fun saveProfile(country: String, bio: String, username: String) {
        val token = SecureStore.token(getApplication()) ?: return
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                when (
                    val result = withContext(Dispatchers.IO) {
                        AuthApi.saveProfile(token, country.trim().uppercase(), "", bio.trim().take(280), username.trim().trimStart('@'))
                    }
                ) {
                    is AuthCall.Ok -> {
                        edit(false) {
                            it.copy(
                                meCountry = result.user.country,
                                meCity = result.user.city,
                                meBio = result.user.bio,
                                meUsername = result.user.username,
                            )
                        }
                        note("profile_saved")
                        back()
                    }
                    is AuthCall.Fail -> note(result.key)
                }
            } finally {
                busy = false
            }
        }
    }

    fun buy(pack: Pack) {
        edit { it.copy(overlay = Overlay.None) }
        note("shop_soon")
    }

    fun sendGift(cost: Int) {
        sendGift(giftKindOf(cost), state.callId)
    }

    fun sendGift(kind: String, to: String? = null) {
        val item = giftItem(kind) ?: return
        val peer = to?.takeIf { it.isNotEmpty() } ?: state.callId.orEmpty()
        val name = somebody(peer)?.name ?: liveName
        if (peer.isEmpty()) return
        if (state.coins < item.cost) {
            note("need_coins")
            return
        }
        if (state.screen is Screen.Call) spawnGift(item.kind, true)
        edit(false) {
            it.copy(
                coins = it.coins - item.cost,
                overlay = Overlay.None,
                transactions = listOf(Tx("gift", name.ifEmpty { peer }, -item.cost)) + it.transactions,
            )
        }
        presence.send(JSONObject().put("type", "gift").put("to", peer).put("kind", item.kind).toString())
        presence.send(JSONObject().put("type", "chat").put("to", peer).put("text", giftPayload(item.kind)).toString())
        liveCall?.sendGift(item.kind)
        note("gift_sent", mapOf("name" to name.ifEmpty { peer }))
    }

    fun dropGift(id: String) {
        flyingGifts = flyingGifts.filter { it.id != id }
    }

    private var lastGiftAt = 0L
    private var lastGiftKind = ""

    private fun spawnGift(kind: String, mine: Boolean) {
        val item = FlyingGift(kind = kind, mine = mine)
        flyingGifts = flyingGifts + item
        viewModelScope.launch {
            delay(3_200)
            flyingGifts = flyingGifts.filter { it.id != item.id }
        }
    }

    fun receiveGift(kind: String) {
        if (state.screen !is Screen.Call) return
        val clean = kind.ifBlank { "rose" }
        val now = System.currentTimeMillis()
        if (clean == lastGiftKind && now - lastGiftAt < 1500) return
        lastGiftKind = clean
        lastGiftAt = now
        spawnGift(clean, false)
    }

    private fun applyWallet(json: JSONObject, creditGift: Boolean = false) {
        if (!json.has("coins")) return
        val coins = json.optInt("coins", state.coins).coerceAtLeast(0)
        val earned = json.optInt("hostEarned", state.hostEarned).coerceAtLeast(0)
        val cost = json.optInt("cost")
        val mine = json.optBoolean("mine")
        val fromName = json.optString("name")
        edit {
            it.copy(
                coins = coins,
                hostEarned = earned,
                vip = if (json.has("vip")) json.optBoolean("vip") else it.vip,
                host = if (json.has("host")) json.optBoolean("host") else it.host,
                hostPending = if (json.has("hostPending")) json.optBoolean("hostPending") else it.hostPending,
                transactions = if (creditGift && !mine && cost > 0) {
                    listOf(Tx("gift", fromName, cost)) + it.transactions
                } else it.transactions,
            )
        }
        takeFx(json)
    }

    private fun applyGift(json: JSONObject) {
        applyWallet(json, creditGift = true)
        if (json.optBoolean("mine")) return
        receiveGift(json.optString("kind"))
    }

    fun addFriend() {
        val id = state.callId ?: return
        if (isFriend(id)) {
            note("already_friends")
            return
        }
        val title = somebody(id)?.name ?: liveName
        val thread = ChatThread(id, listOf(Msg(false, text("friend_hello"))), Stamp.Now, title)
        edit { it.copy(chats = listOf(thread) + it.chats) }
        note("friend_added")
    }

    fun openFriendChat() {
        val id = state.callId ?: return
        if (!isFriend(id)) {
            addFriend()
        }
        searchJob?.cancel()
        stopLiveSpend()
        liveCall?.stop()
        liveCall = null
        liveName = ""
        flyingGifts = emptyList()
        state = state.copy(searching = false, screen = Screen.Thread(id), callId = null, overlay = Overlay.None)
    }

    fun prepareReport(id: String) {
        if (id == "support") return
        if (id.isEmpty()) return
        reportTarget = id
        reportAlsoBlock = true
        show(Overlay.Report)
    }

    fun report(reasonKey: String) {
        val id = reportTarget ?: state.callId ?: return
        val alsoBlock = reportAlsoBlock
        reportTarget = null
        reportAlsoBlock = false
        if (id == "support") return
        val name = somebody(id)?.name ?: if (id == state.callId) liveName else state.chats.firstOrNull { it.personId == id }?.title.orEmpty()
        if (name.isEmpty()) return
        edit {
            it.copy(
                reports = listOf(ReportItem(name, reasonKey, System.currentTimeMillis())) + it.reports,
                overlay = Overlay.None,
            )
        }
        val token = SecureStore.token(getApplication()).orEmpty()
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { AuthApi.fileReport(token, id, name, reasonKey) }
            if (alsoBlock) {
                blockPerson(id)
                if (!ok) note("auth_offline")
            } else {
                note(if (ok) "report_sent" else "auth_offline")
                if (state.callId == id) endCall()
            }
        }
    }

    fun blockCurrent() {
        val id = state.callId ?: return
        blockPerson(id)
    }

    fun blockPerson(id: String) {
        if (id == "support" || id.isEmpty()) return
        if (id.isEmpty()) return
        replyJob?.cancel()
        val onCall = state.callId == id
        val onThread = (state.screen as? Screen.Thread)?.personId == id
        state = state.copy(
            blocked = state.blocked + id,
            overlay = Overlay.None,
            screen = if (onThread && !onCall) pop() ?: Screen.Main(Tab.CHATS) else state.screen,
        )
        persist()
        note("blocked_done")
        if (onCall) endCall()
    }

    fun unblock(id: String) = edit { it.copy(blocked = it.blocked - id) }

    fun send(personId: String, raw: String) {
        val clean = raw.trim()
        if (clean.isEmpty()) return
        if (personId == "support") {
            edit {
                it.copy(
                    chats = it.chats.map { thread ->
                        if (thread.personId == personId) thread.copy(messages = thread.messages + Msg(true, clean), stamp = Stamp.Now) else thread
                    },
                )
            }
            return
        }
        if (!state.vip && messagesUsed >= 5) {
            needClub("club_messages")
            return
        }
        if (!presence.send(JSONObject().put("type", "chat").put("to", personId).put("text", clean).toString())) {
            note("auth_offline")
        }
    }

    private fun patchTranslation(personId: String, messageId: String, translation: String) {
        edit {
            it.copy(
                chats = it.chats.map { thread ->
                    if (thread.personId != personId) thread
                    else thread.copy(messages = thread.messages.map { message ->
                        if (message.id == messageId) message.copy(translation = translation) else message
                    })
                },
            )
        }
    }

    private fun spokenLine(code: String, key: String): String {
        val lang = Lang.entries.firstOrNull { it.name.equals(code, ignoreCase = true) } ?: Lang.EN
        return L10n.t(lang, key)
    }

    private fun speechCode(country: String): String = when (country) {
        "TR" -> "tr"
        "DE", "AT" -> "de"
        "US", "GB", "AU", "CA", "IE", "NZ" -> "en"
        "BR", "PT" -> "pt"
        "ES", "MX" -> "es"
        "FR", "BE" -> "fr"
        "IT" -> "it"
        "PL" -> "pl"
        "RU" -> "ru"
        "SE" -> "sv"
        "NL" -> "nl"
        "SA", "AE", "EG", "QA", "KW", "MA" -> "ar"
        "JP" -> "ja"
        "KR" -> "ko"
        "CN" -> "zh"
        "IN" -> "hi"
        "ID" -> "id"
        "NO" -> "no"
        "AR", "CO" -> "es"
        else -> "en"
    }

    fun showsHost(): Boolean = state.host || state.hostPending || state.meGender.equals("women", true)

    fun openHost() {
        if (!showsHost()) return
        open(Screen.Host)
    }

    fun applyHost() {
        if (state.host || state.hostPending || !state.meGender.equals("women", true)) return
        setHost(true)
    }

    fun setHost(on: Boolean) {
        val token = SecureStore.token(getApplication()) ?: return
        viewModelScope.launch {
            val payload = withContext(Dispatchers.IO) { AuthApi.setHost(token, on) }
            if (payload == null) {
                note("auth_offline")
                return@launch
            }
            if (payload.optString("error") == "auth_rate") {
                note("auth_rate")
                return@launch
            }
            val wallet = payload.optJSONObject("wallet")
            edit {
                it.copy(
                    host = payload.optBoolean("host", wallet?.optBoolean("host") ?: it.host),
                    hostPending = payload.optBoolean("hostPending", wallet?.optBoolean("hostPending") ?: it.hostPending),
                    coins = wallet?.optInt("coins", it.coins) ?: it.coins,
                    hostEarned = wallet?.optInt("hostEarned", it.hostEarned) ?: it.hostEarned,
                )
            }
            takeFx(wallet)
            if (on) note("host_toast")
        }
    }

    fun activateVip() {
        setClub(true)
    }

    fun cancelVip() {
        setClub(false)
    }

    private fun setClub(on: Boolean) {
        val token = SecureStore.token(getApplication()) ?: return
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { AuthApi.setClub(token, on) }
            if (!ok) {
                note("auth_offline")
                return@launch
            }
            edit { it.copy(vip = on) }
            note(if (on) "vip_active_toast" else "vip_cancel_toast")
            loadVisits(token)
            loadLikes(token)
        }
    }

    fun markVerified() = edit { it.copy(verified = true) }

    fun deleteAccount() {
        if (busy) return
        busy = true
        viewModelScope.launch {
            val token = SecureStore.token(getApplication())
            if (!token.isNullOrEmpty()) {
                val result = withContext(Dispatchers.IO) { AuthApi.delete(token) }
                if (result is AuthCall.Fail && result.key == "auth_offline") {
                    busy = false
                    note("auth_offline")
                    return@launch
                }
            }
            busy = false
            stateLoaded = false
            pendingState = null
            mePhoto = null
            active = emptyList()
            countryRanks = emptyList()
            faces = emptyMap()
            faceMiss.clear()
            faceWait.clear()
            meLikes = 0
            likedIds = emptySet()
            likers = emptyList()
            clearClub()
            presence.close()
            sessionWatch?.cancel()
            sessionWatch = null
            searchJob?.cancel()
            replyJob?.cancel()
            liveCall?.stop()
            liveCall = null
            stack.clear()
            prefs.edit().clear().apply()
            SecureStore.clear(getApplication())
            state = ViboState(screen = Screen.Welcome, verified = false, coins = 120, chats = emptyList(), transactions = emptyList())
        }
    }

    private suspend fun refreshSession() {
        val token = SecureStore.token(getApplication()) ?: return
        val result = withContext(Dispatchers.IO) { AuthApi.me(token) }
        when (result) {
            is AuthCall.Ok -> {
                enter(result.user, token, fromAuth = false)
                if (!stateLoaded) pullState(state.screen is Screen.Welcome)
            }
            is AuthCall.Fail -> if (result.key == "unauthorized") {
                note("auth_replaced")
                logout()
            }
        }
    }

    private fun watchSession() {
        sessionWatch?.cancel()
        sessionWatch = viewModelScope.launch {
            while (true) {
                refreshSession()
                if (SecureStore.token(getApplication()).isNullOrEmpty()) return@launch
                delay(8000)
            }
        }
    }

    private fun enter(user: RemoteUser, token: String, fromAuth: Boolean, conduct: Boolean = false) {
        SecureStore.save(getApplication(), token)
        if (fromAuth) {
            stateLoaded = false
            mePhoto = null
            faces = emptyMap()
            faceMiss.clear()
            faceWait.clear()
            meLikes = 0
            likedIds = emptySet()
            likers = emptyList()
            clearClub()
            stack.clear()
            watchSession()
        }
        edit(false) {
            it.copy(
                meName = user.name,
                meEmail = user.email,
                meAge = user.age,
                meCity = user.city,
                meId = user.id,
                meUsername = user.username,
                meGender = user.gender,
                meCountry = user.country,
                meBio = user.bio,
                emailOk = true,
                onboarded = if (conduct) false else it.onboarded,
                screen = when {
                    conduct -> Screen.Onboarding
                    fromAuth -> Screen.Main(Tab.FEED)
                    else -> it.screen
                },
                overlay = if (fromAuth) Overlay.None else it.overlay,
            )
        }
        if (fromAuth) {
            viewModelScope.launch { pullState(true) }
        }
        presence.open()
        viewModelScope.launch { pullPresence() }
    }

    private fun cachedUser(): RemoteUser? {
        val raw = prefs.getString("me", null) ?: return null
        return try {
            val item = JSONObject(raw)
            RemoteUser(
                id = item.getString("id"),
                name = item.getString("name"),
                email = item.getString("email"),
                age = item.getInt("age"),
                city = item.optString("city"),
                gender = item.optString("gender"),
                country = item.optString("country"),
                bio = item.optString("bio"),
                username = item.optString("username"),
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun validEmail(email: String): Boolean {
        val parts = email.split("@")
        return email.length <= 120 && parts.size == 2 && parts[0].isNotEmpty() && parts[1].contains(".") && !email.contains(" ")
    }

    private fun strongPassword(password: String): Boolean {
        return password.length in 6..128
    }

    fun stampLabel(stamp: Stamp): String = when (stamp) {
        is Stamp.Clock -> stamp.value
        Stamp.Yesterday -> text("yesterday")
        Stamp.Monday -> text("monday")
        Stamp.Now -> text("now")
    }

    fun txTitle(tx: Tx): String = when (tx.kind) {
        "pack" -> text("tx_pack", mapOf("n" to formatTokens(tx.amount)))
        "gender" -> text("tx_gender", mapOf("name" to genderLabel(tx.detail)))
        "country" -> text("tx_country", mapOf("name" to countryLabel(tx.detail)))
        "gift" -> text("tx_gift", mapOf("name" to tx.detail))
        else -> tx.detail
    }

    fun txSubtitle(tx: Tx): String = when (tx.kind) {
        "pack" -> text("tx_pack_sub", mapOf("ref" to tx.ref))
        else -> text("tx_spend_sub")
    }

    fun genderLabel(code: String): String = when (code) {
        "women" -> text("women")
        "men" -> text("men")
        "other" -> text("other")
        else -> text("all")
    }

    fun countryCodes(): List<String> {
        return Places.load(getApplication()).keys.sortedBy { placeName(it).lowercase() }
    }

    fun placeName(code: String): String {
        if (code.isEmpty()) return ""
        val locale = java.util.Locale.forLanguageTag(state.lang.name.lowercase())
        val name = java.util.Locale.Builder().setRegion(code).build().getDisplayCountry(locale)
        return if (name.isBlank() || name.equals(code, ignoreCase = true)) code else name
    }

    fun countryLabel(code: String): String = when (code) {
        "global" -> text("global")
        "TR" -> text("c_tr")
        "BR" -> text("c_br")
        "DE" -> text("c_de")
        "ES" -> text("c_es")
        "SE" -> text("c_se")
        else -> placeName(code)
    }

    fun spokenLabel(code: String): String = when (code) {
        "all" -> text("all")
        "tr" -> text("spoken_tr")
        "en" -> text("spoken_en")
        "de" -> text("spoken_de")
        "pt" -> text("spoken_pt")
        "es" -> text("spoken_es")
        "sv" -> text("spoken_sv")
        else -> code
    }

    private fun pop(): Screen? = if (stack.isEmpty()) null else stack.removeAt(stack.lastIndex)

    private fun note(key: String, args: Map<String, String> = emptyMap()) {
        val message = L10n.t(state.lang, key, args)
        state = state.copy(toast = message)
        toastJob?.cancel()
        toastJob = viewModelScope.launch {
            delay(2300)
            if (state.toast == message) state = state.copy(toast = null)
        }
    }

    private fun edit(save: Boolean = true, block: (ViboState) -> ViboState) {
        state = block(state)
        if (save) persist()
    }

    private fun load(): ViboState {
        if (!prefs.getBoolean("ready", false)) return demo()
        return try {
            val onboarded = prefs.getBoolean("onboarded", false)
            val token = SecureStore.token(getApplication())
            val account = if (token.isNullOrEmpty()) null else cachedUser()
            val screen = when {
                account != null && onboarded -> Screen.Main(Tab.FEED)
                account != null -> Screen.Onboarding
                else -> Screen.Welcome
            }
            ViboState(
                onboarded = onboarded,
                lang = prefs.getString("lang", null)?.let { saved ->
                    runCatching { Lang.valueOf(saved) }.getOrNull()
                } ?: Lang.device(),
                coins = prefs.getInt("coins", 120),
                vip = prefs.getBoolean("vip", false),
                verified = prefs.getBoolean("verified", true),
                gender = GenderFilter.valueOf(prefs.getString("gender", "ALL")!!),
                country = prefs.getString("country", "global")!!,
                spoken = prefs.getString("spoken", "tr")!!,
                screen = screen,
                meName = account?.name ?: "",
                meEmail = account?.email ?: "",
                meAge = account?.age ?: 0,
                meCity = account?.city ?: "",
                meId = account?.id ?: "",
                meUsername = account?.username ?: "",
                meGender = account?.gender ?: "",
                meCountry = account?.country ?: "",
                meBio = account?.bio ?: "",
                emailOk = account != null,
                chats = decodeChats(prefs.getString("chats", "[]")!!).filter { it.personId !in catalogIds },
                transactions = decodeTx(prefs.getString("txs", "[]")!!),
                reports = decodeReports(prefs.getString("reports", "[]")!!),
                blocked = prefs.getStringSet("blocked", emptySet()) ?: emptySet(),
            )
        } catch (_: Exception) {
            demo()
        }
    }

    private fun demo() = ViboState()

    private suspend fun pullPresence() {
        val token = SecureStore.token(getApplication()) ?: return
        val json = withContext(Dispatchers.IO) { AuthApi.loadPresence(token) } ?: return
        handleSocket(json, fromPoll = true)
    }

    private suspend fun pullState(restoreScreen: Boolean) {
        val token = SecureStore.token(getApplication()) ?: return
        when (val remote = withContext(Dispatchers.IO) { AuthApi.loadState(token) }) {
            is RemoteState.Ready -> {
                applyRemote(remote.state, restoreScreen)
                stateLoaded = true
                settleDaily()
                prefs.edit().clear().apply()
                flushDaily()
            }
            RemoteState.Empty -> {
                if (prefs.getBoolean("ready", false)) {
                    val kept = state
                    val local = load()
                    state = local.copy(
                        screen = if (restoreScreen) {
                            if (local.onboarded) Screen.Main(Tab.FEED) else Screen.Onboarding
                        } else kept.screen,
                        meName = kept.meName.ifEmpty { local.meName },
                        meEmail = kept.meEmail.ifEmpty { local.meEmail },
                        meAge = if (kept.meAge == 0) local.meAge else kept.meAge,
                        meCity = kept.meCity.ifEmpty { local.meCity },
                        meId = kept.meId.ifEmpty { local.meId },
                        meUsername = kept.meUsername.ifEmpty { local.meUsername },
                        meGender = kept.meGender.ifEmpty { local.meGender },
                        meCountry = kept.meCountry.ifEmpty { local.meCountry },
                        meBio = kept.meBio.ifEmpty { local.meBio },
                        emailOk = kept.emailOk || local.emailOk,
                        toast = kept.toast,
                    )
                } else if (restoreScreen) {
                    state = state.copy(
                        screen = if (state.onboarded) Screen.Main(Tab.FEED) else Screen.Onboarding,
                        overlay = Overlay.None,
                    )
                }
                stateLoaded = true
                settleDaily()
                prefs.edit().clear().apply()
                persist()
                flushDaily()
            }
            RemoteState.Failed -> if (restoreScreen && state.screen is Screen.Welcome) {
                state = state.copy(screen = Screen.Main(Tab.FEED))
                note("auth_offline")
            }
        }
        loadPhoto(token)
        loadLikes(token)
        loadVisits(token)
        refreshStories()
        shipLiveLog(token)
    }

    private suspend fun shipLiveLog(token: String) {
        val pending = LiveLog.take() ?: return
        val ok = withContext(Dispatchers.IO) { AuthApi.sendClientLog(token, pending) }
        if (!ok) LiveLog.restore(pending)
    }

    fun savePhoto(bytes: ByteArray) {
        val token = SecureStore.token(getApplication()) ?: return
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { AuthApi.savePhoto(token, bytes) }
            if (ok) mePhoto = bytes else note("auth_offline")
        }
    }

    private suspend fun loadPhoto(token: String) {
        when (val photo = withContext(Dispatchers.IO) { AuthApi.loadPhoto(token) }) {
            is RemotePhoto.Image -> mePhoto = photo.bytes
            RemotePhoto.None -> mePhoto = null
            RemotePhoto.Failed -> Unit
        }
    }

    private fun applyRemote(payload: JSONObject, restoreScreen: Boolean) {
        val raw = payload.optString("lang", "")
        val lang = Lang.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
            ?: if (raw.isEmpty()) Lang.device() else Lang.EN
        val gender = runCatching { GenderFilter.valueOf(payload.optString("gender", "ALL")) }.getOrDefault(GenderFilter.ALL)
        val keepDone = state.onboarded && state.screen is Screen.Main
        val done = payload.optBoolean("onboarded") || keepDone
        state = state.copy(
            onboarded = done,
            lang = lang,
            coins = payload.optInt("coins", 120),
            vip = payload.optBoolean("vip"),
            host = payload.optBoolean("host"),
            hostPending = payload.optBoolean("hostPending"),
            hostEarned = payload.optInt("hostEarned"),
            verified = payload.optBoolean("verified"),
            gender = gender,
            country = payload.optString("country", "global"),
            spoken = payload.optString("spoken", "tr"),
            streak = payload.optInt("streak"),
            claimedToday = payload.optBoolean("claimedToday"),
            claimedOn = payload.optString("claimedOn"),
            blocked = payload.optJSONArray("blocked")?.let { array ->
                List(array.length()) { array.optString(it) }.filter { it.isNotEmpty() }.toSet()
            } ?: emptySet(),
            transactions = decodeTx(payload.optJSONArray("transactions")?.toString() ?: "[]"),
            reports = decodeReports(payload.optJSONArray("reports")?.toString() ?: "[]"),
            chats = state.chats.filter { it.personId !in catalogIds },
            activities = state.activities.filter { it.personId !in catalogIds },
            screen = if (restoreScreen) {
                if (done) Screen.Main(Tab.FEED) else Screen.Onboarding
            } else state.screen,
            overlay = if (restoreScreen && !keepDone) Overlay.None else state.overlay,
        )
        takeFx(payload)
        if (payload.has("profiles_used")) profilesUsed = payload.optInt("profiles_used")
        if (payload.has("messages_used")) messagesUsed = payload.optInt("messages_used")
    }

    private fun snapshot(): JSONObject = JSONObject()
        .put("onboarded", state.onboarded)
        .put("lang", state.lang.name)
        .put("coins", state.coins)
        .put("vip", state.vip)
        .put("host", state.host)
        .put("hostPending", state.hostPending)
        .put("hostEarned", state.hostEarned)
        .put("verified", state.verified)
        .put("gender", state.gender.name)
        .put("country", state.country)
        .put("spoken", state.spoken)
        .put("streak", state.streak)
        .put("claimedToday", state.claimedToday)
        .put("claimedOn", state.claimedOn)
        .put("blocked", JSONArray(state.blocked.toList()))
        .put("chats", JSONArray(encodeChats(state.chats)))
        .put("transactions", JSONArray(encodeTx(state.transactions)))
        .put("reports", JSONArray(encodeReports(state.reports)))

    private fun persist() {
        val token = SecureStore.token(getApplication()) ?: return
        if (!stateLoaded) return
        pendingState = snapshot()
        if (flushing) return
        flushing = true
        viewModelScope.launch { flush(token) }
    }

    private suspend fun flush(token: String) {
        var current = token
        while (pendingState != null) {
            val payload = pendingState
            pendingState = null
            if (payload != null) {
                withContext(Dispatchers.IO) { AuthApi.saveState(current, payload) }
            }
            current = SecureStore.token(getApplication()) ?: break
        }
        flushing = false
        val latest = SecureStore.token(getApplication())
        if (pendingState != null && !latest.isNullOrEmpty()) {
            flushing = true
            flush(latest)
        }
    }

    private fun encodeChats(chats: List<ChatThread>): String = JSONArray().apply {
        chats.forEach { thread ->
            put(JSONObject().apply {
                put("id", thread.personId)
                put("title", thread.title)
                put("stamp", when (val stamp = thread.stamp) {
                    is Stamp.Clock -> "c:${stamp.value}"
                    Stamp.Yesterday -> "yesterday"
                    Stamp.Monday -> "monday"
                    Stamp.Now -> "now"
                })
                put("messages", JSONArray().apply {
                    thread.messages.forEach { msg ->
                        put(JSONObject().put("mine", msg.mine).put("text", msg.text).put("translation", msg.translation).put("id", msg.id).put("giftKind", msg.giftKind))
                    }
                })
            })
        }
    }.toString()

    private fun decodeChats(raw: String): List<ChatThread> = JSONArray(raw).let { array ->
        List(array.length()) { index ->
            val item = array.getJSONObject(index)
            val stampRaw = item.getString("stamp")
            val stamp = when {
                stampRaw.startsWith("c:") -> Stamp.Clock(stampRaw.removePrefix("c:"))
                stampRaw == "yesterday" -> Stamp.Yesterday
                stampRaw == "monday" -> Stamp.Monday
                else -> Stamp.Now
            }
            val messagesJson = item.getJSONArray("messages")
            ChatThread(
                personId = item.getString("id"),
                title = item.optString("title"),
                stamp = stamp,
                messages = List(messagesJson.length()) { messageIndex ->
                    val message = messagesJson.getJSONObject(messageIndex)
                    Msg(
                        message.getBoolean("mine"),
                        message.getString("text"),
                        message.optString("translation"),
                        message.optString("id").ifEmpty { java.util.UUID.randomUUID().toString() },
                        message.optString("giftKind").ifEmpty { parseGiftKind(message.getString("text")).orEmpty() },
                    )
                },
            )
        }
    }

    private fun encodeTx(items: List<Tx>): String = JSONArray().apply {
        items.forEach { tx ->
            put(JSONObject().put("kind", tx.kind).put("detail", tx.detail).put("amount", tx.amount).put("ref", tx.ref))
        }
    }.toString()

    private fun decodeTx(raw: String): List<Tx> = JSONArray(raw).let { array ->
        List(array.length()) { index ->
            val item = array.getJSONObject(index)
            Tx(item.getString("kind"), item.getString("detail"), item.getInt("amount"), item.optString("ref"))
        }
    }

    private fun encodeReports(items: List<ReportItem>): String = JSONArray().apply {
        items.forEach { report ->
            put(JSONObject().put("name", report.name).put("reason", report.reasonKey).put("at", report.at))
        }
    }.toString()

    private fun decodeReports(raw: String): List<ReportItem> = JSONArray(raw).let { array ->
        List(array.length()) { index ->
            val item = array.getJSONObject(index)
            ReportItem(item.getString("name"), item.getString("reason"), item.getLong("at"))
        }
    }
}
