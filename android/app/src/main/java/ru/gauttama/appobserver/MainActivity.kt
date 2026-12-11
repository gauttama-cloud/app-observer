package ru.gauttama.appobserver

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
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
                val viewModel: SessionViewModel = hiltViewModel()
                val state by viewModel.state.collectAsStateWithLifecycle()
                if (state.showConsent) {
                    ConsentScreen(
                        selectedAppsSummary = state.selectedAppsSummary,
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
