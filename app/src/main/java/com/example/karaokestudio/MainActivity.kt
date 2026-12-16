package com.example.karaokestudio

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.karaokestudio.data.seed.DatabaseSeeder
import com.example.karaokestudio.ui.KaraokeAppRoot
import com.example.karaokestudio.ui.components.ErrorView
import com.example.karaokestudio.ui.components.LoadingView
import com.example.karaokestudio.ui.theme.KaraokeTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        val container = (application as KaraokeApp).container
        splash.setKeepOnScreenCondition { container.seeder.state.value is DatabaseSeeder.State.Loading }
        setContent {
            KaraokeTheme {
                val seed by container.seeder.state.collectAsStateWithLifecycle()
                when (val current = seed) {
                    is DatabaseSeeder.State.Ready -> KaraokeAppRoot()
                    is DatabaseSeeder.State.Loading -> LoadingView(text = stringResource(R.string.main_preparing_catalog))
                    is DatabaseSeeder.State.Failed -> ErrorView(
                        message = current.reason ?: stringResource(R.string.err_unknown),
                        onRetry = { lifecycleScope.launch { container.seeder.seedIfEmpty() } },
                        title = stringResource(R.string.main_seed_failed),
                        retryText = stringResource(R.string.main_seed_retry)
                    )
                }
            }
        }
    }
}
