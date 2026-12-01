package app.vibo.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.Logging
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SoftwareVideoDecoderFactory
import org.webrtc.SoftwareVideoEncoderFactory
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoDecoderFactory
import org.webrtc.VideoEncoderFactory
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

internal object LiveLog {
    private const val TAG = "TheChatLive"
    private val lock = Any()
    @Volatile private var sink: File? = null
    @Volatile private var shipped = false

    fun bind(context: Context) {
        if (sink != null) return
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        sink = File(dir, "live.log")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, err ->
            runCatching {
                write("CRASH thread=${thread.name} ${err.javaClass.name}: ${err.message}")
                write(err.stackTraceToString())
            }
            previous?.uncaughtException(thread, err)
        }
    }

    /** Önceki oturumdan kalan logu al (başarılı gönderimden sonra dosya temizlenir). */
    fun take(): String? {
        if (shipped) return null
        shipped = true
        val file = sink ?: return null
        return synchronized(lock) {
            runCatching {
                if (!file.exists() || file.length() < 8) return@runCatching null
                val text = file.readText().takeLast(60_000)
                file.writeText("")
                text
            }.getOrNull()
        }
    }

    fun restore(text: String) {
        val file = sink ?: return
        synchronized(lock) { runCatching { file.writeText(text + file.readText()) } }
    }

    fun i(where: String, msg: String) {
        Log.i(TAG, "$where | $msg")
        write("I $where | $msg")
    }

    fun e(where: String, msg: String, err: Throwable? = null) {
        val extra = err?.let { " :: ${it.javaClass.simpleName}: ${it.message}" } ?: ""
        Log.e(TAG, "$where | $msg$extra", err)
        write("E $where | $msg$extra")
        err?.stackTraceToString()?.let { write(it) }
    }

    private fun write(line: String) {
        val file = sink ?: return
        synchronized(lock) {
            runCatching {
                if (file.length() > 250_000) file.writeText("")
                file.appendText("${System.currentTimeMillis()} $line\n")
            }
        }
    }
}

data class LiveTicket(
    val failed: Boolean = false,
    val matched: Boolean = false,
    val callId: String = "",
    val role: String = "",
    val peerId: String = "",
    val peerName: String = "",
    val peerAge: Int = 0,
    val peerCity: String = "",
    val peerCountry: String = "",
    val ice: JSONArray = JSONArray(),
)

class LiveCall(private val context: Context) : PeerConnection.Observer {
    init { LiveLog.bind(context) }
    var onRemoteGone: (() -> Unit)? = null
    var onGift: ((String) -> Unit)? = null
    private val main = Handler(Looper.getMainLooper())
    private val poller = Executors.newSingleThreadExecutor()
    private val sender = Executors.newSingleThreadExecutor()
    private var pendingStart: Triple<String, JSONArray, Unit>? = null
    private var egl: EglBase? = null
    private var factory: PeerConnectionFactory? = null
    private var connection: PeerConnection? = null
    private var capturer: CameraVideoCapturer? = null
    private var helper: SurfaceTextureHelper? = null
    private var videoSource: VideoSource? = null
    private var audioSource: AudioSource? = null
    private var localVideo: VideoTrack? = null
    private var localAudio: AudioTrack? = null
    private var remoteVideo: VideoTrack? = null
    private var remoteView: LiveTextureView? = null
    private var localView: LiveTextureView? = null
    private var token = ""
    private var callId = ""
    @Volatile private var cursor = 0
    @Volatile private var closed = false
    private var remoteReady = false
    private var localReady = false
    private val remoteIce = mutableListOf<IceCandidate>()
    private val localIce = mutableListOf<IceCandidate>()
    private val pusher = Executors.newFixedThreadPool(4)
    private var front = true

    fun prepare() {
        onMain {
            if (closed || egl != null) return@onMain
            egl = EglBase.create()
            LiveLog.i("prepare", "egl ready")
        }
    }

    fun start(token: String, callId: String, role: String, ice: JSONArray) {
        this.token = token
        this.callId = callId
        LiveLog.i("start", "call=$callId role=$role ice=${ice.length()} closed=$closed")
        if (closed) {
            LiveLog.e("start", "already closed")
            return
        }
        pendingStart = Triple(role, ice, Unit)
        if (hasPermissions()) resume()
    }

    fun hasPermissions(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun resume() {
        onMain {
            val pending = pendingStart ?: return@onMain
            pendingStart = null
            if (closed) return@onMain
            dropCameraX { if (!closed) startRtc(pending.first, pending.second) }
        }
    }

    private fun startRtc(role: String, ice: JSONArray) {
        if (closed) return
        runCatching {
            if (!started) {
                LiveLog.i("start", "PeerConnectionFactory.initialize")
                PeerConnectionFactory.initialize(
                    PeerConnectionFactory.InitializationOptions.builder(context)
                        .setFieldTrials("WebRTC-IntelVP8/Disabled/")
                        .createInitializationOptions(),
                )
                started = true
            }
            val base = egl ?: EglBase.create().also { egl = it }
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION") // setCommunicationDevice needs API 31; minSdk is 26
            run { audioManager.isSpeakerphoneOn = true }
            runCatching { Logging.enableLogToDebugOutput(Logging.Severity.LS_INFO) }
            // iOS yalnızca H264 teklif eder; donanım H264 + yazılım VP8/VP9 birlikte desteklenir.
            val encoder: VideoEncoderFactory = DefaultVideoEncoderFactory(base.eglBaseContext, false, false)
            val decoder: VideoDecoderFactory = DefaultVideoDecoderFactory(base.eglBaseContext)
            factory = PeerConnectionFactory.builder()
                .setVideoEncoderFactory(encoder)
                .setVideoDecoderFactory(decoder)
                .createPeerConnectionFactory()
            val servers = mutableListOf<PeerConnection.IceServer>()
            for (index in 0 until ice.length()) {
                val item = ice.optJSONObject(index) ?: continue
                val urls = item.optJSONArray("urls") ?: continue
                val list = List(urls.length()) { urls.optString(it) }.filter { it.isNotEmpty() }
                if (list.isEmpty()) continue
                val builder = PeerConnection.IceServer.builder(list)
                val username = item.optString("username")
                val credential = item.optString("credential")
                if (username.isNotEmpty()) builder.setUsername(username)
                if (credential.isNotEmpty()) builder.setPassword(credential)
                servers.add(builder.createIceServer())
            }
            LiveLog.i("start", "iceServers=${servers.size}")
            val config = PeerConnection.RTCConfiguration(servers).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
                continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
                bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
                iceCandidatePoolSize = 2
            }
            connection = factory?.createPeerConnection(config, this)
            if (connection == null) {
                LiveLog.e("start", "createPeerConnection returned null")
                return@runCatching
            }
            val constraints = MediaConstraints()
            audioSource = factory?.createAudioSource(constraints)
            localAudio = factory?.createAudioTrack("audio0", audioSource)
            localAudio?.let { connection?.addTrack(it, listOf("call")) }
            openCamera()
            localVideo?.let { connection?.addTrack(it, listOf("call")) }
            attachViews()
            if (role == "offer") makeOffer()
            poller.execute { poll() }
            LiveLog.i("start", "ready localVideo=${localVideo != null} localAudio=${localAudio != null}")
        }.onFailure { err ->
            LiveLog.e("start", "failed", err)
        }
    }

    fun bindRemote(view: LiveTextureView) {
        LiveLog.i("bindRemote", "call=$callId closed=$closed egl=${egl != null}")
        onMain {
            if (closed) {
                LiveLog.e("bindRemote", "skip closed")
                return@onMain
            }
            if (remoteView !== view) {
                dropSink(remoteVideo, remoteView)
                remoteView = view
            }
            attachOne(view, mirror = false, track = remoteVideo)
        }
    }

    fun bindLocal(view: LiveTextureView) {
        LiveLog.i("bindLocal", "call=$callId closed=$closed egl=${egl != null}")
        onMain {
            if (closed) {
                LiveLog.e("bindLocal", "skip closed")
                return@onMain
            }
            if (localView !== view) {
                dropSink(localVideo, localView)
                localView = view
            }
            attachOne(view, mirror = front, track = localVideo)
        }
    }

    fun unbind(view: LiveTextureView) {
        LiveLog.i("unbind", "call=$callId closed=$closed")
        onMain {
            if (view.tag == INIT_TAG) {
                dropSink(remoteVideo, view)
                dropSink(localVideo, view)
            }
            if (remoteView === view) remoteView = null
            if (localView === view) localView = null
            releaseView(view)
        }
    }

    fun sendGift(kind: String) {
        if (closed || kind.isEmpty()) return
        main.post { enqueue("gift", kind) }
    }

    fun setMuted(muted: Boolean) {
        LiveLog.i("setMuted", "muted=$muted")
        localAudio?.setEnabled(!muted)
    }

    fun setFront(front: Boolean) {
        this.front = true
        LiveLog.i("setFront", "locked front capturer=${capturer != null}")
        localView?.setMirror(true)
    }

    fun stop() {
        if (closed) return
        closed = true
        LiveLog.i("stop", "call=$callId thread=${Thread.currentThread().name}")
        onRemoteGone = null
        onGift = null
        val token = token
        val call = callId
        pendingStart = null
        runCatching {
            sender.execute { AuthApi.liveLeave(token, call) }
            sender.shutdown()
            pusher.shutdown()
        }
        poller.shutdownNow()
        val cleanup = Runnable {
            dropSink(remoteVideo, remoteView)
            dropSink(localVideo, localView)
            releaseView(remoteView)
            releaseView(localView)
            remoteView = null
            localView = null
            val pc = connection
            connection = null
            runCatching { pc?.close() }.onFailure { LiveLog.e("stop", "connection.close", it) }
            runCatching { pc?.dispose() }.onFailure { LiveLog.e("stop", "connection.dispose", it) }
            runCatching { audioSource?.dispose() }.onFailure { LiveLog.e("stop", "audioSource", it) }
            audioSource = null
            runCatching { capturer?.stopCapture() }.onFailure { LiveLog.e("stop", "stopCapture", it) }
            runCatching { capturer?.dispose() }.onFailure { LiveLog.e("stop", "capturer.dispose", it) }
            capturer = null
            runCatching { videoSource?.dispose() }.onFailure { LiveLog.e("stop", "videoSource", it) }
            videoSource = null
            runCatching { helper?.dispose() }.onFailure { LiveLog.e("stop", "helper.dispose", it) }
            helper = null
            localVideo = null
            localAudio = null
            remoteVideo = null
            runCatching { factory?.dispose() }.onFailure { LiveLog.e("stop", "factory.dispose", it) }
            factory = null
            runCatching { egl?.release() }.onFailure { LiveLog.e("stop", "egl.release", it) }
            egl = null
            runCatching {
                val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                audioManager.mode = AudioManager.MODE_NORMAL
                @Suppress("DEPRECATION")
                run { audioManager.isSpeakerphoneOn = false }
            }
            LiveLog.i("stop", "cleaned")
        }
        if (Looper.myLooper() == Looper.getMainLooper()) cleanup.run() else main.post(cleanup)
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    /** CameraX önizlemesini ana iş parçacığında bırakır, sonra [next] çalışır. */
    private fun dropCameraX(next: () -> Unit) {
        val done = java.util.concurrent.atomic.AtomicBoolean(false)
        fun proceed() {
            if (done.compareAndSet(false, true)) next()
        }
        runCatching {
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                runCatching { future.get().unbindAll() }.onFailure { LiveLog.e("dropCameraX", "unbind", it) }
                proceed()
            }, ContextCompat.getMainExecutor(context))
            main.postDelayed({ proceed() }, 1500)
        }.onFailure {
            LiveLog.e("dropCameraX", "provider", it)
            proceed()
        }
    }

    private fun dropSink(track: VideoTrack?, view: LiveTextureView?) {
        if (track == null || view == null) return
        runCatching { track.removeSink(view) }.onFailure { LiveLog.e("dropSink", "removeSink", it) }
    }

    private fun attachViews() {
        remoteView?.let { attachOne(it, mirror = false, track = remoteVideo) }
        localView?.let { attachOne(it, mirror = front, track = localVideo) }
    }

    private fun attachOne(view: LiveTextureView, mirror: Boolean, track: VideoTrack?) {
        if (!initView(view, mirror)) return
        track?.let { runCatching { it.addSink(view) }.onFailure { err -> LiveLog.e("attachOne", "addSink", err) } }
    }

    private fun initView(view: LiveTextureView, mirror: Boolean): Boolean {
        val base = egl
        if (base == null) {
            LiveLog.i("initView", "egl not ready, wait")
            return false
        }
        if (closed) return false
        if (view.tag == INIT_TAG) {
            view.setMirror(mirror)
            return true
        }
        return runCatching {
            view.init(base.eglBaseContext)
            view.tag = INIT_TAG
            view.setMirror(mirror)
            LiveLog.i("initView", "ok mirror=$mirror")
            true
        }.onFailure { LiveLog.e("initView", "init failed", it) }.getOrDefault(false)
    }

    private fun releaseView(view: LiveTextureView?) {
        if (view == null || view.tag != INIT_TAG) return
        runCatching {
            view.release()
            view.tag = null
            LiveLog.i("releaseView", "released")
        }.onFailure { LiveLog.e("releaseView", "release failed", it) }
    }

    private fun openCamera() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            LiveLog.e("openCamera", "no camera permission")
            return
        }
        val made = factory ?: run {
            LiveLog.e("openCamera", "factory null")
            return
        }
        val base = egl ?: run {
            LiveLog.e("openCamera", "egl null")
            return
        }
        val camera = capturerOf() ?: return
        capturer = camera
        helper = SurfaceTextureHelper.create("thechat-cam", base.eglBaseContext)
        videoSource = made.createVideoSource(false)
        val source = videoSource ?: run {
            LiveLog.e("openCamera", "videoSource null")
            return
        }
        val helperOk = helper
        if (helperOk == null) {
            LiveLog.e("openCamera", "helper null")
            return
        }
        val started = runCatching {
            camera.initialize(helperOk, context, source.capturerObserver)
            camera.startCapture(480, 360, 20)
            true
        }.onFailure { err ->
            LiveLog.e("openCamera", "startCapture failed, audio only", err)
        }.getOrDefault(false)
        if (!started) {
            runCatching { camera.stopCapture() }
            capturer = null
            return
        }
        localVideo = made.createVideoTrack("video0", source)
        LiveLog.i("openCamera", "track=${localVideo != null}")
    }

    private fun capturerOf(): CameraVideoCapturer? {
        val enumerator = Camera2Enumerator(context)
        val names = enumerator.deviceNames.toList()
        LiveLog.i("openCamera", "devices=$names via=Camera2")
        val name = names.firstOrNull { enumerator.isFrontFacing(it) } ?: return null
        return runCatching { enumerator.createCapturer(name, null) as? CameraVideoCapturer }
            .onFailure { LiveLog.e("openCamera", "createCapturer $name", it) }
            .getOrNull()
    }

    private fun poll() {
        LiveLog.i("poll", "begin call=$callId")
        while (!closed) {
            val started = System.currentTimeMillis()
            val batch = runCatching { AuthApi.liveSignals(token, callId, cursor) }
                .onFailure { LiveLog.e("poll", "signals", it) }
                .getOrNull()
            val rows = batch?.optJSONArray("signals")
            if (rows != null) {
                for (index in 0 until rows.length()) {
                    cursor = maxOf(cursor, rows.optJSONObject(index)?.optInt("id") ?: 0)
                }
            }
            main.post { apply(batch) }
            // Sunucu uzun yoklama yapar (yeni sinyalde anında döner). Hızlı hata/boş dönüşte yavaşla.
            val quick = System.currentTimeMillis() - started < 300
            val idle = batch == null || (rows != null && rows.length() == 0 && !batch.optBoolean("ended"))
            try {
                if (quick && idle) Thread.sleep(400) else Thread.sleep(10)
            } catch (_: InterruptedException) {
                LiveLog.i("poll", "interrupted")
                return
            }
        }
        LiveLog.i("poll", "end")
    }

    private fun apply(batch: JSONObject?) {
        if (closed || batch == null) return
        if (batch.optBoolean("ended")) {
            LiveLog.i("apply", "ended")
            finishRemote()
            return
        }
        val signals = batch.optJSONArray("signals") ?: return
        for (index in 0 until signals.length()) {
            val signal = signals.optJSONObject(index) ?: continue
            cursor = maxOf(cursor, signal.optInt("id"))
            when (signal.optString("kind")) {
                "hangup" -> {
                    LiveLog.i("apply", "hangup")
                    finishRemote()
                    return
                }
                "offer", "answer" -> {
                    val kind = signal.optString("kind")
                    LiveLog.i("apply", "sdp $kind len=${signal.optString("payload").length}")
                    val type = if (kind == "offer") SessionDescription.Type.OFFER else SessionDescription.Type.ANSWER
                    val pc = connection ?: return
                    pc.setRemoteDescription(object : SdpAdapter() {
                        override fun onSetSuccess() {
                            main.post {
                                remoteReady = true
                                LiveLog.i("sdp", "remote $kind set, ice=${remoteIce.size}")
                                if (closed) return@post
                                remoteIce.forEach { connection?.addIceCandidate(it) }
                                remoteIce.clear()
                                if (kind == "offer") makeAnswer()
                            }
                        }
                        override fun onSetFailure(error: String?) {
                            LiveLog.e("sdp", "remote $kind failed: $error")
                        }
                    }, SessionDescription(type, signal.optString("payload")))
                }
                "ice" -> addRemoteIce(signal.optString("payload"))
                "gift" -> {
                    val gift = signal.optString("payload").ifBlank { "rose" }
                    LiveLog.i("apply", "gift $gift")
                    onGift?.invoke(gift)
                }
            }
        }
    }

    private fun makeOffer() = makeDescription(true)
    private fun makeAnswer() = makeDescription(false)

    private fun makeDescription(offer: Boolean) {
        if (closed || connection == null) return
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
        }
        val kind = if (offer) "offer" else "answer"
        LiveLog.i("makeDescription", kind)
        val observer = object : SdpAdapter() {
            override fun onCreateSuccess(description: SessionDescription?) {
                if (description == null) {
                    LiveLog.e("makeDescription", "$kind created null")
                    return
                }
                val pc = connection ?: return
                pc.setLocalDescription(object : SdpAdapter() {
                    override fun onSetSuccess() {
                        main.post { localDescriptionReady(kind, description.description) }
                    }
                    override fun onSetFailure(error: String?) {
                        LiveLog.e("makeDescription", "setLocal $kind failed: $error")
                    }
                }, description)
            }
            override fun onCreateFailure(error: String?) {
                LiveLog.e("makeDescription", "create $kind failed: $error")
            }
        }
        if (offer) connection?.createOffer(observer, constraints) else connection?.createAnswer(observer, constraints)
    }

    private fun localDescriptionReady(kind: String, sdp: String) {
        localReady = true
        enqueue(kind, sdp)
        localIce.forEach { enqueue("ice", icePayload(it)) }
        localIce.clear()
    }

    private fun addRemoteIce(payload: String) {
        val item = runCatching { JSONObject(payload) }.getOrNull() ?: return
        val candidate = IceCandidate(item.optString("sdpMid"), item.optInt("sdpMLineIndex"), item.optString("sdp"))
        if (remoteReady) connection?.addIceCandidate(candidate) else remoteIce.add(candidate)
    }

    private fun icePayload(candidate: IceCandidate): String = JSONObject()
        .put("sdp", candidate.sdp)
        .put("sdpMid", candidate.sdpMid)
        .put("sdpMLineIndex", candidate.sdpMLineIndex)
        .toString()

    private fun enqueue(kind: String, payload: String) {
        if (payload.isEmpty() && kind != "hangup") return
        if (closed && kind != "hangup") return
        val token = token
        val call = callId
        // Sinyaller paralel gider; alıcı ICE'ı uzak açıklama gelene dek tamponlar, sıra önemli değil.
        runCatching {
            pusher.execute {
                var ok = runCatching { AuthApi.liveSignal(token, call, kind, payload) }
                    .onFailure { LiveLog.e("send", "signal $kind", it) }
                    .getOrDefault(false)
                if (!ok && !closed) {
                    ok = runCatching { AuthApi.liveSignal(token, call, kind, payload) }.getOrDefault(false)
                }
                if (!ok) LiveLog.e("send", "signal $kind failed")
            }
        }.onFailure { LiveLog.e("send", "rejected $kind", it) }
    }

    private fun finishRemote() {
        if (closed) return
        LiveLog.i("finishRemote", "call=$callId")
        val callback = onRemoteGone
        stop()
        callback?.invoke()
    }

    override fun onSignalingChange(state: PeerConnection.SignalingState?) {}
    override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
        LiveLog.i("ice", "connection=$state")
    }
    override fun onIceConnectionReceivingChange(receiving: Boolean) {}
    override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) {}
    override fun onIceCandidate(candidate: IceCandidate?) {
        if (candidate == null) return
        main.post {
            if (closed) return@post
            if (localReady) enqueue("ice", icePayload(candidate)) else localIce.add(candidate)
        }
    }
    override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
    override fun onAddStream(stream: MediaStream?) {
        val track = stream?.videoTracks?.firstOrNull() ?: return
        LiveLog.i("onAddStream", "remote video")
        main.post {
            remoteVideo = track
            remoteView?.let { attachOne(it, mirror = false, track = track) }
        }
    }
    override fun onRemoveStream(stream: MediaStream?) {}
    override fun onDataChannel(channel: DataChannel?) {}
    override fun onRenegotiationNeeded() {}
    override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
        val track = receiver?.track() as? VideoTrack ?: return
        LiveLog.i("onAddTrack", "remote video")
        main.post {
            remoteVideo = track
            remoteView?.let { attachOne(it, mirror = false, track = track) }
        }
    }
    override fun onTrack(transceiver: RtpTransceiver?) {
        val track = transceiver?.receiver?.track() as? VideoTrack ?: return
        LiveLog.i("onTrack", "remote video")
        main.post {
            remoteVideo = track
            remoteView?.let { attachOne(it, mirror = false, track = track) }
        }
    }

    companion object {
        private const val INIT_TAG = "thechat-rtc"
        private var started = false
    }
}

private open class SdpAdapter : SdpObserver {
    override fun onCreateSuccess(description: SessionDescription?) {}
    override fun onSetSuccess() {}
    override fun onCreateFailure(error: String?) {}
    override fun onSetFailure(error: String?) {}
}

fun flagOf(code: String): String {
    val upper = code.uppercase()
    if (upper.length != 2 || upper.any { it !in 'A'..'Z' }) return ""
    return upper.map { String(Character.toChars(127397 + it.code)) }.joinToString("")
}
