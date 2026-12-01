package app.vibo.data

import android.app.Activity
import android.util.Log
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.vibo.BuildConfig
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

/**
 * AdMob wrapper. Everything is controlled from template.properties:
 * ads.enabled, admob.*, ads.interstitialEveryNCalls, ads.hideForVip.
 *
 * Consent (GDPR / US states) is gathered with Google's UMP SDK before
 * the Mobile Ads SDK starts, as AdMob requires.
 */
object Ads {
    private const val TAG = "Ads"
    private val started = AtomicBoolean(false)
    private var activity = WeakReference<Activity>(null)
    private var interstitial: InterstitialAd? = null
    private var loading = false
    private var finishedCalls = 0

    var ready by mutableStateOf(false)
        private set

    fun shouldShow(vip: Boolean): Boolean =
        BuildConfig.ADS_ENABLED && ready && !(vip && BuildConfig.ADS_HIDE_FOR_VIP)

    /** Call from Activity.onCreate. Asks for consent once, then starts the SDK. */
    fun start(host: Activity) {
        activity = WeakReference(host)
        if (!BuildConfig.ADS_ENABLED || !started.compareAndSet(false, true)) return
        val consent = UserMessagingPlatform.getConsentInformation(host)
        consent.requestConsentInfoUpdate(
            host,
            ConsentRequestParameters.Builder().build(),
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(host) { error ->
                    if (error != null) Log.w(TAG, "consent form: ${error.message}")
                    if (consent.canRequestAds()) initialize(host)
                }
            },
            { error ->
                Log.w(TAG, "consent update: ${error.message}")
                if (consent.canRequestAds()) initialize(host)
            },
        )
        if (consent.canRequestAds()) initialize(host)
    }

    fun attach(host: Activity) {
        activity = WeakReference(host)
    }

    private val initOnce = AtomicBoolean(false)

    private fun initialize(host: Activity) {
        if (!initOnce.compareAndSet(false, true)) return
        MobileAds.initialize(host.applicationContext) {
            ready = true
            preloadInterstitial()
        }
    }

    private fun preloadInterstitial() {
        val host = activity.get() ?: return
        if (!ready || loading || interstitial != null || BuildConfig.ADS_INTERSTITIAL_EVERY_N_CALLS <= 0) return
        loading = true
        InterstitialAd.load(
            host,
            BuildConfig.ADMOB_INTERSTITIAL_ID,
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    loading = false
                    interstitial = ad
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    loading = false
                    Log.w(TAG, "interstitial: ${error.message}")
                }
            },
        )
    }

    /** Call when a video call ends. Shows an interstitial every N calls. */
    fun onCallFinished(vip: Boolean) {
        val every = BuildConfig.ADS_INTERSTITIAL_EVERY_N_CALLS
        if (!shouldShow(vip) || every <= 0) return
        finishedCalls += 1
        if (finishedCalls % every != 0) return
        val host = activity.get() ?: return
        val ad = interstitial ?: run { preloadInterstitial(); return }
        interstitial = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() = preloadInterstitial()
            override fun onAdFailedToShowFullScreenContent(error: com.google.android.gms.ads.AdError) = preloadInterstitial()
        }
        ad.show(host)
    }
}

/** A standard 320x50 banner. Renders nothing when ads are off or not ready. */
@Composable
fun BannerAd(vip: Boolean, modifier: Modifier = Modifier) {
    if (!Ads.shouldShow(vip)) return
    AndroidView(
        modifier = modifier.fillMaxWidth().height(50.dp),
        factory = { context ->
            AdView(context).apply {
                setAdSize(AdSize.BANNER)
                adUnitId = BuildConfig.ADMOB_BANNER_ID
                adListener = object : AdListener() {
                    override fun onAdFailedToLoad(error: LoadAdError) {
                        Log.w("Ads", "banner: ${error.message}")
                    }
                }
                loadAd(AdRequest.Builder().build())
            }
        },
        onRelease = { it.destroy() },
    )
}
