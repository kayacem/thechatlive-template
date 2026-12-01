package app.vibo.data

import android.content.Context
import android.graphics.SurfaceTexture
import android.util.AttributeSet
import android.view.TextureView
import org.webrtc.EglBase
import org.webrtc.EglRenderer
import org.webrtc.GlRectDrawer
import org.webrtc.VideoFrame
import org.webrtc.VideoSink

class LiveTextureView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : TextureView(context, attrs), VideoSink, TextureView.SurfaceTextureListener {
    private val eglRenderer = EglRenderer("thechat-tex")
    private val lock = Any()
    private var started = false
    private var surfaceReady = false

    init {
        surfaceTextureListener = this
        isOpaque = true
    }

    fun init(shared: EglBase.Context) {
        synchronized(lock) {
            if (started) return
            eglRenderer.init(shared, EglBase.CONFIG_PLAIN, GlRectDrawer())
            started = true
            if (isAvailable) attachLocked()
        }
    }

    fun setMirror(mirror: Boolean) {
        eglRenderer.setMirror(mirror)
    }

    fun release() {
        synchronized(lock) {
            if (!started) return
            detachLocked()
            runCatching { eglRenderer.release() }
            started = false
        }
    }

    override fun onFrame(frame: VideoFrame) {
        eglRenderer.onFrame(frame)
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        synchronized(lock) {
            if (started) attachLocked()
        }
        if (height > 0) eglRenderer.setLayoutAspectRatio(width / height.toFloat())
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        if (height > 0) eglRenderer.setLayoutAspectRatio(width / height.toFloat())
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        synchronized(lock) { detachLocked() }
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}

    private fun attachLocked() {
        if (!started || surfaceReady) return
        val texture = surfaceTexture ?: return
        eglRenderer.createEglSurface(texture)
        surfaceReady = true
    }

    private fun detachLocked() {
        if (!surfaceReady) return
        surfaceReady = false
        val done = java.util.concurrent.CountDownLatch(1)
        eglRenderer.releaseEglSurface { done.countDown() }
        runCatching { done.await(700, java.util.concurrent.TimeUnit.MILLISECONDS) }
    }
}
