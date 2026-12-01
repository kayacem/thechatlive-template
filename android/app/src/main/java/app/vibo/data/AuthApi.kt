package app.vibo.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

object SecureStore {
    private fun prefs(context: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            "vibo.secure",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    fun token(context: Context): String? {
        return try {
            val secure = prefs(context)
            val current = secure.getString("token", null)
            if (!current.isNullOrEmpty()) return current
            val plain = context.getSharedPreferences("vibo", Context.MODE_PRIVATE)
            val legacy = plain.getString("token", null)
            if (!legacy.isNullOrEmpty()) {
                secure.edit().putString("token", legacy).apply()
                plain.edit().remove("token").apply()
                legacy
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun save(context: Context, token: String) {
        prefs(context).edit().putString("token", token).commit()
    }

    fun clear(context: Context) {
        runCatching { prefs(context).edit().remove("token").apply() }
    }
}

data class RemoteUser(
    val id: String,
    val name: String,
    val email: String,
    val age: Int,
    val city: String,
    val country: String = "",
    val gender: String = "",
    val bio: String = "",
    val username: String = "",
)

sealed interface RemoteState {
    data class Ready(val state: JSONObject) : RemoteState
    data object Empty : RemoteState
    data object Failed : RemoteState
}

sealed interface RemotePhoto {
    data class Image(val bytes: ByteArray) : RemotePhoto
    data object None : RemotePhoto
    data object Failed : RemotePhoto
}

sealed class AuthCall {
    data class Ok(val token: String, val user: RemoteUser) : AuthCall()
    data class Fail(val key: String) : AuthCall()
}

data class LikesPack(
    val received: Int,
    val liked: Set<String>,
    val people: List<Person>,
)

data class VisitsPack(
    val received: Int,
    val visited: Set<String>,
    val people: List<Person>,
    val profilesUsed: Int,
    val messagesUsed: Int,
)

sealed interface VisitCall {
    data class Ok(val who: Person, val used: Int) : VisitCall
    data object Club : VisitCall
    data object Failed : VisitCall
}

object AuthApi {
    private const val BASE = app.vibo.AppConfig.BASE_URL
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    fun register(name: String, email: String, password: String, age: Int, country: String, city: String, gender: String, bio: String = ""): AuthCall {
        val body = JSONObject()
            .put("name", name)
            .put("email", email)
            .put("password", password)
            .put("age", age)
            .put("country", country)
            .put("city", city)
            .put("gender", gender)
            .put("bio", bio)
        return send("POST", "/v1/auth/register", body, null)
    }

    fun login(email: String, password: String): AuthCall {
        val body = JSONObject().put("email", email).put("password", password)
        return send("POST", "/v1/auth/login", body, null)
    }

    fun me(token: String): AuthCall = send("GET", "/v1/me", null, token)

    fun delete(token: String): AuthCall = send("DELETE", "/v1/me", null, token)

    fun logout(token: String): AuthCall = send("POST", "/v1/auth/logout", null, token)

    fun loadState(token: String): RemoteState {
        return try {
            val conn = (URL(BASE + "/v1/state").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12000
                readTimeout = 12000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
            }
            if (conn.responseCode !in 200..299) return RemoteState.Failed
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            if (json.isNull("state")) RemoteState.Empty else RemoteState.Ready(json.getJSONObject("state"))
        } catch (_: Exception) {
            RemoteState.Failed
        }
    }

    fun fetchUsdTry(): Double? {
        val urls = listOf(
            "https://open.er-api.com/v6/latest/USD",
            "https://cdn.jsdelivr.net/npm/@fawazahmed0/currency-api@latest/v1/currencies/usd.min.json",
        )
        for (url in urls) {
            val rate = runCatching {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 6000
                    readTimeout = 6000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "${app.vibo.AppConfig.APP_NAME}/1.0")
                }
                if (conn.responseCode !in 200..299) return@runCatching null
                val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                when {
                    json.has("rates") -> json.optJSONObject("rates")?.optDouble("TRY")
                    else -> json.optJSONObject("usd")?.optDouble("try")
                }
            }.getOrNull()
            if (rate != null && rate.isFinite() && rate > 25 && rate < 200) return rate
        }
        return null
    }

    fun loadPresence(token: String): JSONObject? {
        return try {
            val conn = (URL(BASE + "/v1/presence").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
            }
            if (conn.responseCode !in 200..299) return null
            JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } catch (_: Exception) {
            null
        }
    }

    fun saveState(token: String, state: JSONObject): Boolean {
        return try {
            val conn = (URL(BASE + "/v1/state").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12000
                readTimeout = 12000
                doOutput = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
            }
            conn.outputStream.use { it.write(JSONObject().put("state", state).toString().toByteArray()) }
            conn.responseCode in 200..299
        } catch (_: Exception) {
            false
        }
    }

    fun translate(token: String, text: String, target: String): Pair<String, String>? {
        return try {
            val conn = (URL(BASE + "/v1/translate").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12000
                readTimeout = 12000
                doOutput = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
            }
            conn.outputStream.use {
                it.write(JSONObject().put("text", text).put("target", target).toString().toByteArray())
            }
            if (conn.responseCode !in 200..299) return null
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val translated = json.optString("text")
            if (translated.isEmpty()) null else translated to json.optString("source")
        } catch (_: Exception) {
            null
        }
    }

    fun loadPeoplePhoto(token: String, id: String): RemotePhoto {
        if (id.isEmpty() || id.any { !it.isLetterOrDigit() && it != '_' && it != '-' }) return RemotePhoto.Failed
        return pullPhoto("$BASE/v1/people/$id/photo", token)
    }

    fun loadPhoto(token: String): RemotePhoto = pullPhoto("$BASE/v1/me/photo", token)

    private fun pullPhoto(url: String, token: String): RemotePhoto {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .header("Accept", "image/jpeg,image/*")
                .header("Accept-Encoding", "identity")
                .build()
            http.newCall(request).execute().use { response ->
                when (response.code) {
                    404 -> RemotePhoto.None
                    200 -> {
                        val bytes = response.body?.bytes()
                        if (bytes != null && bytes.size >= 32) {
                            RemotePhoto.Image(bytes)
                        } else {
                            Log.e("TheChatLive", "photo empty $url")
                            RemotePhoto.Failed
                        }
                    }
                    else -> {
                        Log.e("TheChatLive", "photo ${response.code} $url")
                        RemotePhoto.Failed
                    }
                }
            }
        } catch (error: Exception) {
            Log.e("TheChatLive", "photo fail $url", error)
            RemotePhoto.Failed
        }
    }

    fun loadLikes(token: String): LikesPack? {
        return try {
            val conn = (URL(BASE + "/v1/likes").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12000
                readTimeout = 12000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
            }
            if (conn.responseCode !in 200..299) return null
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val liked = buildSet {
                val rows = json.optJSONArray("liked") ?: JSONArray()
                for (index in 0 until rows.length()) add(rows.optString(index))
            }
            val people = buildList {
                val rows = json.optJSONArray("people") ?: JSONArray()
                for (index in 0 until rows.length()) {
                    val row = rows.optJSONObject(index) ?: continue
                    personFrom(row)?.let { add(it) }
                }
            }
            LikesPack(json.optInt("received"), liked.filter { it.isNotEmpty() }.toSet(), people)
        } catch (_: Exception) {
            null
        }
    }

    fun loadVisits(token: String): VisitsPack? {
        return try {
            val conn = (URL(BASE + "/v1/visits").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12000
                readTimeout = 12000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
            }
            if (conn.responseCode !in 200..299) return null
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val visited = buildSet {
                val rows = json.optJSONArray("visited") ?: JSONArray()
                for (index in 0 until rows.length()) add(rows.optString(index))
            }
            val people = buildList {
                val rows = json.optJSONArray("people") ?: JSONArray()
                for (index in 0 until rows.length()) {
                    val row = rows.optJSONObject(index) ?: continue
                    personFrom(row)?.let { add(it) }
                }
            }
            VisitsPack(
                json.optInt("received"),
                visited.filter { it.isNotEmpty() }.toSet(),
                people,
                json.optInt("profiles_used"),
                json.optInt("messages_used"),
            )
        } catch (_: Exception) {
            null
        }
    }

    fun openVisit(token: String, to: String): VisitCall {
        return try {
            val conn = (URL(BASE + "/v1/visits").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12000
                readTimeout = 12000
                doOutput = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
            }
            conn.outputStream.use { it.write(JSONObject().put("to", to).toString().toByteArray()) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val json = runCatching { JSONObject(stream?.bufferedReader()?.use { it.readText() }.orEmpty()) }.getOrNull()
            when {
                code == 403 && json?.optString("error") == "club_profiles" -> VisitCall.Club
                code in 200..299 && json != null -> {
                    val row = json.optJSONObject("profile") ?: return VisitCall.Failed
                    val who = personFrom(row) ?: return VisitCall.Failed
                    VisitCall.Ok(who, json.optInt("used"))
                }
                else -> VisitCall.Failed
            }
        } catch (_: Exception) {
            VisitCall.Failed
        }
    }

    fun setClub(token: String, on: Boolean): Boolean {
        return try {
            val conn = (URL(BASE + "/v1/club").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12000
                readTimeout = 12000
                doOutput = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
            }
            conn.outputStream.use { it.write(JSONObject().put("on", on).toString().toByteArray()) }
            conn.responseCode in 200..299
        } catch (_: Exception) {
            false
        }
    }

    fun setHost(token: String, on: Boolean): JSONObject? {
        return try {
            val conn = (URL(BASE + "/v1/host").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12000
                readTimeout = 12000
                doOutput = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
            }
            conn.outputStream.use { it.write(JSONObject().put("on", on).toString().toByteArray()) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val json = runCatching { JSONObject(stream?.bufferedReader()?.use { it.readText() }.orEmpty()) }.getOrNull()
            if (code in 200..299) return json
            if (code == 429) return JSONObject().put("error", "auth_rate")
            null
        } catch (_: Exception) {
            null
        }
    }

    fun toggleLike(token: String, to: String): Boolean? {
        return try {
            val conn = (URL(BASE + "/v1/likes").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12000
                readTimeout = 12000
                doOutput = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
            }
            conn.outputStream.use { it.write(JSONObject().put("to", to).toString().toByteArray()) }
            if (conn.responseCode !in 200..299) return null
            JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).optBoolean("liked")
        } catch (_: Exception) {
            null
        }
    }

    fun fileReport(token: String, target: String, name: String, reason: String): Boolean {
        if (token.isEmpty()) return false
        return try {
            val conn = (URL(BASE + "/v1/reports").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12000
                readTimeout = 12000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
            }
            conn.outputStream.use {
                it.write(JSONObject().put("target", target).put("name", name).put("reason", reason).toString().toByteArray())
            }
            conn.responseCode == 200
        } catch (_: Exception) {
            false
        }
    }

    fun saveProfile(token: String, country: String, city: String, bio: String, username: String): AuthCall {
        val body = JSONObject()
            .put("country", country)
            .put("city", city)
            .put("bio", bio)
            .put("username", username)
        return send("PUT", "/v1/me", body, token)
    }

    fun savePhoto(token: String, bytes: ByteArray): Boolean {
        if (bytes.size !in 32..350_000) return false
        return try {
            val conn = (URL(BASE + "/v1/me/photo").openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                connectTimeout = 20000
                readTimeout = 20000
                doOutput = true
                setRequestProperty("Content-Type", "image/jpeg")
                setRequestProperty("Authorization", "Bearer $token")
            }
            conn.outputStream.use { it.write(bytes) }
            conn.responseCode == 200
        } catch (_: Exception) {
            false
        }
    }

    fun loadStories(token: String): List<StoryItem>? {
        return try {
            val conn = (URL("$BASE/v1/stories").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12000
                readTimeout = 12000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
            }
            if (conn.responseCode !in 200..299) return null
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val rows = json.optJSONArray("stories") ?: JSONArray()
            buildList {
                for (index in 0 until rows.length()) {
                    val row = rows.optJSONObject(index) ?: continue
                    val id = row.optString("id")
                    val userId = row.optString("userId")
                    if (id.isEmpty() || userId.isEmpty()) continue
                    add(
                        StoryItem(
                            id = id,
                            userId = userId,
                            name = row.optString("name"),
                            createdAt = row.optInt("createdAt"),
                            likes = row.optInt("likes"),
                            liked = row.optBoolean("liked"),
                            seen = row.optBoolean("seen"),
                            mine = row.optBoolean("mine"),
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun postStory(token: String, bytes: ByteArray): Boolean {
        if (bytes.size !in 32..350_000) return false
        return try {
            val conn = (URL("$BASE/v1/stories").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20000
                readTimeout = 20000
                doOutput = true
                setRequestProperty("Content-Type", "image/jpeg")
                setRequestProperty("Authorization", "Bearer $token")
            }
            conn.outputStream.use { it.write(bytes) }
            conn.responseCode == 200
        } catch (_: Exception) {
            false
        }
    }

    fun loadStoryPhoto(token: String, id: String): RemotePhoto {
        val encoded = java.net.URLEncoder.encode(id, "UTF-8").replace("+", "%20")
        return pullPhoto("$BASE/v1/stories/$encoded/photo", token)
    }

    fun toggleStoryLike(token: String, id: String): Pair<Boolean, Int>? {
        val encoded = java.net.URLEncoder.encode(id, "UTF-8").replace("+", "%20")
        return try {
            val conn = (URL("$BASE/v1/stories/$encoded/like").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12000
                readTimeout = 12000
                doOutput = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
            }
            conn.outputStream.use { it.write("{}".toByteArray()) }
            if (conn.responseCode !in 200..299) return null
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            json.optBoolean("liked") to json.optInt("likes")
        } catch (_: Exception) {
            null
        }
    }

    fun viewStory(token: String, id: String) {
        val encoded = java.net.URLEncoder.encode(id, "UTF-8").replace("+", "%20")
        try {
            val conn = (URL("$BASE/v1/stories/$encoded/view").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12000
                readTimeout = 12000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
            }
            conn.outputStream.use { it.write("{}".toByteArray()) }
            conn.responseCode
        } catch (_: Exception) {
        }
    }

    private fun send(method: String, path: String, body: JSONObject?, token: String?): AuthCall {
        return try {
            val conn = (URL(BASE + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 12000
                readTimeout = 12000
                setRequestProperty("Accept", "application/json")
                if (token != null) setRequestProperty("Authorization", "Bearer $token")
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }
            }
            if (body != null) {
                conn.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code = conn.responseCode
            if (code == 429) {
                val early = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val earlyJson = runCatching { JSONObject(early) }.getOrNull()
                val earlyKey = earlyJson?.optString("error").orEmpty()
                return AuthCall.Fail(if (earlyKey == "auth_locked") "auth_locked" else "auth_rate")
            }
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(text) }.getOrNull()
            if (code in 200..299 && json != null && json.has("user")) {
                val user = json.getJSONObject("user")
                AuthCall.Ok(
                    token = json.optString("token", token.orEmpty()),
                    user = user.asRemoteUser(),
                )
            } else if (code in 200..299) {
                AuthCall.Ok(token.orEmpty(), RemoteUser("", "", "", 0, ""))
            } else {
                val key = json?.optString("error").orEmpty()
                AuthCall.Fail(if (key.startsWith("auth_") || key == "unauthorized") key else "auth_offline")
            }
        } catch (_: Exception) {
            AuthCall.Fail("auth_offline")
        }
    }

    fun daily(token: String): JSONObject? {
        return try {
            val conn = (URL("$BASE/v1/daily").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12000
                readTimeout = 12000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
            }
            conn.outputStream.use { it.write("{}".toByteArray()) }
            if (conn.responseCode != 200) return null
            JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } catch (_: Exception) {
            null
        }
    }

    fun liveJoin(token: String, body: JSONObject): LiveTicket {
        val json = livePost(token, "/v1/live/join", body) ?: return LiveTicket(failed = true)
        if (json.optString("status") != "matched") return LiveTicket()
        val peer = json.optJSONObject("peer") ?: JSONObject()
        return LiveTicket(
            matched = true,
            callId = json.optString("callId"),
            role = json.optString("role"),
            peerId = peer.optString("id"),
            peerName = peer.optString("name"),
            peerAge = peer.optInt("age"),
            peerCity = peer.optString("city"),
            peerCountry = peer.optString("country"),
            ice = json.optJSONArray("ice") ?: JSONArray(),
        )
    }

    fun liveSignals(token: String, call: String, after: Int): JSONObject? {
        return try {
            val conn = (URL("$BASE/v1/live/signals?call=$call&after=$after&wait=8").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12000
                readTimeout = 12000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
            }
            if (conn.responseCode !in 200..299) return null
            JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } catch (_: Exception) {
            null
        }
    }

    fun liveSignal(token: String, call: String, kind: String, payload: String): Boolean {
        return livePost(token, "/v1/live/signal", JSONObject().put("call", call).put("kind", kind).put("payload", payload)) != null
    }

    fun sendClientLog(token: String, log: String): Boolean =
        livePost(token, "/v1/clientlog", JSONObject().put("platform", "android").put("log", log)) != null

    fun liveLeave(token: String, call: String) {
        livePost(token, "/v1/live/leave", JSONObject().put("call", call))
    }

    fun liveTick(token: String): JSONObject? {
        return livePost(token, "/v1/live/tick", JSONObject())
    }

    private fun livePost(token: String, path: String, body: JSONObject): JSONObject? {
        return try {
            val conn = (URL(BASE + path).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12000
                readTimeout = 12000
                doOutput = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
            }
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            if (conn.responseCode !in 200..299) return null
            JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } catch (_: Exception) {
            null
        }
    }
}

private fun JSONObject.asRemoteUser() = RemoteUser(
    id = optString("id"),
    name = optString("name"),
    email = optString("email"),
    age = optInt("age"),
    city = optString("city"),
    country = optString("country"),
    gender = optString("gender"),
    bio = optString("bio"),
    username = optString("username"),
)
