package app.vibo.ui

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.vibo.data.Ads
import app.vibo.data.BannerAd
import app.vibo.data.Lang
import app.vibo.data.Overlay
import app.vibo.data.Screen
import app.vibo.data.Tab
import app.vibo.data.ViboModel
import app.vibo.ui.theme.ViboBackdrop

@Composable
fun ViboRoot(model: ViboModel) {
    val state = model.state
    val direction = if (state.lang == Lang.AR) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        val atRoot = state.screen is Screen.Main || state.screen is Screen.Onboarding || state.screen is Screen.Welcome
        val canGoBack = state.overlay != Overlay.None || !atRoot
        val liveLock = state.screen is Screen.Call || state.screen is Screen.Incoming
        val view = LocalView.current
        DisposableEffect(liveLock) {
            val window = (view.context as? Activity)?.window
            if (liveLock) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            else window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        }
        BackHandler(enabled = canGoBack) { model.back() }
        ViboBackdrop(host = state.host) {
            Box(Modifier.fillMaxSize()) {
                when (val screen = state.screen) {
                    Screen.Welcome -> WelcomeScreen(model)
                    Screen.Register -> AuthScreen(model, login = false)
                    Screen.Login -> AuthScreen(model, login = true)
                    Screen.Onboarding -> OnboardingScreen(model)
                    is Screen.Main -> Box(Modifier.fillMaxSize()) {
                        val banner = screen.tab != Tab.MATCH && Ads.shouldShow(state.vip)
                        Box(Modifier.fillMaxSize().padding(bottom = if (banner) 136.dp else 86.dp)) {
                            when (screen.tab) {
                                Tab.FEED -> FeedScreen(model)
                                Tab.NEARBY -> NearbyScreen(model)
                                Tab.MATCH -> MatchScreen(model)
                                Tab.CHATS -> ChatsScreen(model)
                                Tab.PROFILE -> ProfileScreen(model)
                            }
                        }
                        if (banner) {
                            BannerAd(
                                vip = state.vip,
                                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 86.dp),
                            )
                        }
                        ViboTabBar(
                            selected = screen.tab,
                            feed = model.text("tab_feed"),
                            nearby = model.text("tab_nearby"),
                            match = model.text("tab_match"),
                            chats = model.text("tab_chats"),
                            profile = model.text("tab_profile"),
                            onSelect = model::selectTab,
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                    Screen.Call -> CallScreen(model)
                    Screen.Incoming -> IncomingScreen(model)
                    Screen.Activities -> ActivitiesScreen(model)
                    Screen.Wallet -> WalletScreen(model)
                    is Screen.Thread -> ThreadScreen(model, screen.personId)
                    Screen.Vip -> VipScreen(model)
                    Screen.Safety -> SafetyScreen(model)
                    Screen.Rules -> RulesScreen(model)
                    Screen.Blocked -> BlockedScreen(model)
                    Screen.Reports -> ReportsScreen(model)
                    Screen.Verify -> VerifyScreen(model)
                    Screen.ProfileEdit -> ProfileEditScreen(model)
                    Screen.Likes -> LikesScreen(model)
                    Screen.Visits -> VisitsScreen(model)
                    Screen.Online -> OnlineScreen(model)
                    is Screen.Peek -> PeekScreen(model, screen.personId)
                    Screen.Host -> HostScreen(model)
                    Screen.Story -> StoryScreen(model)
                }
                OverlayHost(model)
                if (model.flyingGifts.isNotEmpty()) {
                    GiftFlyLayer(gifts = model.flyingGifts, onFinished = model::dropGift)
                }
                state.toast?.let { ToastBanner(it) }
            }
        }
    }
}
