package app.vibo

import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import app.vibo.data.ViboModel
import app.vibo.ui.ViboRoot
import app.vibo.ui.theme.ViboTheme

class MainActivity : ComponentActivity() {
    private val model: ViboModel by viewModels {
        object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return ViboModel(application) as T
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            Log.e("App", "uncaught ${thread.name} | ${error.javaClass.name}: ${error.message}", error)
            app.vibo.data.LiveLog.bind(applicationContext)
            app.vibo.data.LiveLog.e("uncaught", "${thread.name} ${error.javaClass.name}: ${error.message}", error)
            previous?.uncaughtException(thread, error)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        app.vibo.data.Ads.start(this)
        setContent {
            ViboTheme {
                ViboRoot(model)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        app.vibo.data.Ads.attach(this)
    }
}
