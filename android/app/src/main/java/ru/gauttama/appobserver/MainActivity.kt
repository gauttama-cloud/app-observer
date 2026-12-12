package ru.gauttama.appobserver

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import ru.gauttama.appobserver.ui.ConsentScreen
import ru.gauttama.appobserver.ui.SessionScreen
import ru.gauttama.appobserver.ui.SessionViewModel
import ru.gauttama.appobserver.ui.theme.AppObserverTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppObserverTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    val viewModel: SessionViewModel = hiltViewModel()
                    val state by viewModel.state.collectAsStateWithLifecycle()
                    val lifecycleOwner = LocalLifecycleOwner.current
                    DisposableEffect(lifecycleOwner) {
                        val observer = LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_RESUME) {
                                viewModel.refreshServiceStatuses()
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                    }
                    // После согласия сразу главный экран со списком приложений
                    // (без промежуточного полноэкранного диалога выбора).
                    if (state.showConsent) {
                        ConsentScreen(
                            selectedAppsSummary = state.selectedAppsSummary,
                            aiAnalysisOptIn = state.aiAnalysisOptIn,
                            onAiAnalysisOptInChange = viewModel::setAiAnalysisOptIn,
                            onAccept = viewModel::grantConsentForSkeleton,
                            onDecline = { finish() },
                        )
                    } else {
                        SessionScreen(viewModel = viewModel)
                    }
                }
            }
        }
    }
}
