package com.onesay.examples.agentstarter

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.onesay.sdk.control.generated.OneSayEnvironment

/**
 * Jetpack Compose starter modeled directly on `livekit-examples/agent-starter-android`.
 *
 * Uses stock LiveKit `RoomScope`, `rememberVoiceAssistant()`, `VoiceAssistantBarVisualizer`,
 * and `OneSayTokenSource`. LiveKit's stock `AudioSwitchHandler` owns Android audio routing and
 * audio focus. Echo cancellation is WebRTC's, as LiveKit sets it up: below Android 10 LiveKit
 * leaves the device's hardware echo canceller off and WebRTC's software one runs.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    OneSayStarterApp()
                }
            }
        }
    }
}

@Composable
fun OneSayStarterApp() {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var customBaseUrl by remember { mutableStateOf(OneSayEnvironment.Production.baseUrl) }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasMicPermission = granted
    }

    // The notification permission exists from Android 13. Its answer changes nothing in the call: when it is
    // refused, Android still runs the microphone foreground service and only keeps its notice out of the
    // notification drawer.
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    val environment: OneSayEnvironment = remember(customBaseUrl) {
        val trimmed = customBaseUrl.trim()
        if (trimmed.isEmpty() || trimmed == OneSayEnvironment.Production.baseUrl) {
            OneSayEnvironment.Production
        } else {
            OneSayEnvironment.Custom(trimmed)
        }
    }

    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "OneSay Android Starter",
                style = MaterialTheme.typography.headlineSmall,
            )

            OutlinedTextField(
                value = customBaseUrl,
                onValueChange = { customBaseUrl = it },
                label = { Text("Control API Base URL") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            if (!hasMicPermission) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Microphone permission is required for live voice calls.",
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }) {
                        Text("Grant Mic")
                    }
                }
            }

            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Voice Call") },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Hardware Pairing") },
                )
            }

            when (selectedTab) {
                0 -> VoiceCallScreen(
                    environment = environment,
                    hasMicPermission = hasMicPermission,
                    onRequestMicPermission = {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                            PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                )
                else -> HardwarePairingScreen(
                    environment = environment,
                )
            }
        }
    }
}
