package app.vibo.data

import android.os.Handler
import android.os.Looper
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class PresenceClient(
    private val token: () -> String?,
    private val onEvent: (JSONObject) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val running = AtomicBoolean(false)
    private val reconnecting = AtomicBoolean(false)
    private val client = OkHttpClient.Builder()
        .pingInterval(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(0, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(false)
        .build()
    private var socket: WebSocket? = null
    private var generation = 0
    private var tokenUsed = ""
    private val ready = AtomicBoolean(false)

    fun open() {
        val current = token()?.takeIf { it.isNotEmpty() } ?: run {
            close()
            return
        }
        if (running.get() && ready.get() && socket != null && tokenUsed == current) return
        running.set(true)
        tokenUsed = current
        connect(current, ++generation)
    }

    fun close() {
        running.set(false)
        ready.set(false)
        tokenUsed = ""
        generation += 1
        reconnecting.set(false)
        socket?.close(1000, null)
        socket = null
    }

    fun send(text: String): Boolean {
        val current = socket ?: return false
        return current.send(text)
    }

    private fun connect(current: String, gen: Int) {
        if (!running.get() || gen != generation) return
        val previous = socket
        socket = null
        previous?.cancel()
        val request = Request.Builder()
            .url(app.vibo.AppConfig.WS_URL)
            .header("Authorization", "Bearer $current")
            .build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (gen == generation && running.get()) ready.set(true)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (gen != generation || !running.get()) return
                val json = runCatching { JSONObject(text) }.getOrNull() ?: return
                main.post {
                    if (gen == generation && running.get()) onEvent(json)
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (socket === webSocket) {
                    socket = null
                    ready.set(false)
                }
                schedule(gen)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (socket === webSocket) {
                    socket = null
                    ready.set(false)
                }
                schedule(gen)
            }
        })
    }

    private fun schedule(gen: Int) {
        if (!running.get() || gen != generation) return
        if (!reconnecting.compareAndSet(false, true)) return
        main.postDelayed({
            reconnecting.set(false)
            val next = token()?.takeIf { it.isNotEmpty() } ?: return@postDelayed
            if (running.get() && gen == generation) connect(next, gen)
        }, 2000)
    }
}

internal fun personFrom(row: JSONObject): Person? {
    val id = row.optString("id")
    val name = row.optString("name")
    if (id.isEmpty() || name.isEmpty()) return null
    val country = row.optString("country")
    val gender = when (row.optString("gender")) {
        "women" -> GenderFilter.WOMEN
        "men" -> GenderFilter.MEN
        else -> GenderFilter.ALL
    }
    return Person(
        id = id,
        name = name,
        age = row.optInt("age"),
        country = country,
        flag = flagOf(country),
        city = row.optString("city"),
        gender = gender,
        languages = emptySet(),
        interests = emptyList(),
        fresh = row.optBoolean("fresh"),
        hasPhoto = row.optBoolean("photo"),
        bio = row.optString("bio"),
        username = row.optString("username"),
    )
}

internal fun countryRanksFrom(json: JSONObject): List<String> {
    val rows = json.optJSONArray("countries") ?: return emptyList()
    return buildList {
        for (index in 0 until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            val code = row.optString("code").trim().uppercase()
            if (code.length == 2 && code.all { it.isLetter() }) add(code)
        }
    }
}

internal fun activePeople(json: JSONObject): List<Person>? {
    if (json.optString("type") != "active") return null
    val rows = json.optJSONArray("people") ?: return emptyList()
    return buildList {
        for (index in 0 until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            personFrom(row)?.let { add(it) }
        }
    }
}
