package ru.gauttama.appobserver

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import ru.gauttama.appobserver.device.DevicePowerHints
import ru.gauttama.appobserver.ui.ConsentScreen
import ru.gauttama.appobserver.ui.DeviceHintsScreen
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
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            viewModel.refreshBatteryStatus()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }
                when {
                    state.showConsent -> ConsentScreen(
                        selectedAppsSummary = state.selectedAppsSummary,
                        onAccept = viewModel::grantConsentForSkeleton,
                        onDecline = { finish() },
                    )
                    state.showDeviceHints -> DeviceHintsScreen(
                        batteryOptimizationsIgnored = state.batteryOptimizationsIgnored,
                        onOpenAppDetails = { DevicePowerHints.openAppDetails(this) },
                        onOpenBatterySettings = {
                            DevicePowerHints.openBatteryOptimizationSettings(this)
                        },
                        onOpenAccessibility = { DevicePowerHints.openAccessibilitySettings(this) },
                        onRefresh = viewModel::refreshBatteryStatus,
                        onContinue = viewModel::dismissDeviceHints,
                    )
                    else -> SessionScreen(viewModel = viewModel)
                }
            }
        }
    }
}
