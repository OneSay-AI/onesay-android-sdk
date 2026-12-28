package com.onesay.examples.agentstarter

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.onesay.sdk.control.OneSayException
import com.onesay.sdk.control.generated.OneSayEnvironment
import com.onesay.sdk.control.generated.VisitorContentConsentDecisionInput
import com.onesay.sdk.control.generated.VisitorContentConsentState
import com.onesay.sdk.rtc.android.OneSayConsentObserver
import com.onesay.sdk.rtc.android.OneSayTokenSource
import com.onesay.sdk.rtc.core.OneSayConsentStateMachine
import com.onesay.sdk.rtc.core.OneSayTokenSourceConfig
import io.livekit.android.compose.local.RoomLocal
import io.livekit.android.compose.local.RoomScope
import io.livekit.android.compose.state.rememberVoiceAssistant
import io.livekit.android.compose.ui.audio.VoiceAssistantBarVisualizer
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.token.TokenSourceResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private data class ActiveVoiceCall(
    val tokenSource: OneSayTokenSource,
    val consentObserver: OneSayConsentObserver,
    val credentials: TokenSourceResponse,
)

/**
 * Live voice call screen composed directly on stock LiveKit `RoomScope`, `rememberVoiceAssistant()`,
 * and `VoiceAssistantBarVisualizer` with [OneSayTokenSource].
 *
 * Recreates [OneSayTokenSource] and [OneSayConsentStateMachine] cleanly for every new call after
 * hangup (`clearSecrets()`), and leaves all WebRTC connection timeouts and audio routing to stock
 * LiveKit.
 *
 * From the Start click to the end of the call it keeps [VoiceCallForegroundService] running, so that the
 * microphone stays available when the app leaves the foreground or the screen turns off.
 */
@Composable
fun VoiceCallScreen(
    environment: OneSayEnvironment,
    hasMicPermission: Boolean,
    onRequestMicPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val appContext = LocalContext.current.applicationContext
    var joinSecret by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("Android Guest") }
    var grantInitialConsent by remember { mutableStateOf(false) }
    var connecting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var activeCall by remember { mutableStateOf<ActiveVoiceCall?>(null) }
    var intentionalHangup by remember { mutableStateOf(false) }
    var microphoneServiceRunning by remember { mutableStateOf(false) }
    var serviceNotice by remember { mutableStateOf<String?>(null) }

    // The microphone foreground service is started in the Start click, while this screen is visible, and
    // stopped when the join fails or is cancelled and when the call ends. LiveKit's own sample starts its
    // service when its call screen opens and stops it when the call is over (livekit/client-sdk-android
    // v2.31.0, sample-app-common `CallViewModel`: start in `init`, stop in `onCleared`).
    fun startMicrophoneService() {
        if (microphoneServiceRunning) return
        val refusal = startVoiceCallForegroundService(appContext)
        if (refusal == null) {
            microphoneServiceRunning = true
        } else {
            serviceNotice = refusal
        }
    }

    fun stopMicrophoneService() {
        if (!microphoneServiceRunning) return
        microphoneServiceRunning = false
        stopVoiceCallForegroundService(appContext)
    }

    fun endCall(intentional: Boolean = true) {
        intentionalHangup = intentional
        val current = activeCall
        activeCall = null
        current?.tokenSource?.clearSecrets()
        stopMicrophoneService()
    }

    DisposableEffect(Unit) {
        onDispose { endCall(intentional = true) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val call = activeCall
        if (call == null) {
            OutlinedTextField(
                value = joinSecret,
                onValueChange = { joinSecret = it },
                label = { Text("Agent Call Join Secret") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it },
                label = { Text("Display Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Switch(
                    checked = grantInitialConsent,
                    onCheckedChange = { grantInitialConsent = it },
                )
                Text("Allow transcript / content delivery on join")
            }

            Button(
                enabled = !connecting && joinSecret.isNotBlank() && displayName.isNotBlank(),
                onClick = {
                    if (!hasMicPermission) {
                        onRequestMicPermission()
                        return@Button
                    }
                    // Ask for the notification permission (Android 13 and later). The call does not wait for
                    // the answer: without it Android still runs the foreground service and only keeps its
                    // notice out of the notification drawer.
                    onRequestNotificationPermission()
                    // Start the microphone service now, while this screen is visible. Android refuses a
                    // microphone foreground service that is started from the background, and the join's answer
                    // may come after the user has left the app or locked the screen.
                    serviceNotice = null
                    startMicrophoneService()
                    connecting = true
                    intentionalHangup = false
                    errorMessage = null
                    scope.launch {
                        var freshSource: OneSayTokenSource? = null
                        try {
                            val consentMachine = OneSayConsentStateMachine()
                            val config = OneSayTokenSourceConfig.Guest(
                                environment = environment,
                                joinSecret = joinSecret.trim(),
                                displayName = displayName.trim(),
                                visitorContentConsent = VisitorContentConsentDecisionInput(
                                    decision = if (grantInitialConsent) "granted" else "denied",
                                ),
                            )
                            freshSource = OneSayTokenSource(
                                config = config,
                                consentStateMachine = consentMachine,
                            )
                            val tokenResult = freshSource.fetchTokenResponse()
                            val credentials = tokenResult.getOrThrow()
                            activeCall = ActiveVoiceCall(
                                tokenSource = freshSource,
                                consentObserver = OneSayConsentObserver(consentMachine),
                                credentials = credentials,
                            )
                        } catch (e: CancellationException) {
                            freshSource?.clearSecrets()
                            throw e
                        } catch (e: OneSayException) {
                            freshSource?.clearSecrets()
                            errorMessage = buildString {
                                append(e.message)
                                if (!e.requestId.isNullOrBlank()) {
                                    append(" (requestId=")
                                    append(e.requestId)
                                    append(')')
                                }
                            }
                        } catch (t: Throwable) {
                            freshSource?.clearSecrets()
                            errorMessage = t.message ?: "Unable to join voice call."
                        } finally {
                            connecting = false
                            if (activeCall == null) stopMicrophoneService()
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (connecting) "Connecting..." else "Start Voice Call")
            }
        } else {
            val consentSnapshot by call.consentObserver.state.collectAsState()
            var consentBusy by remember { mutableStateOf(false) }

            RoomScope(
                url = call.credentials.serverUrl,
                token = call.credentials.participantToken,
                audio = true,
                video = false,
                connect = true,
                onError = { _, err ->
                    val wasIntentional = intentionalHangup
                    endCall(intentional = false)
                    if (!wasIntentional) {
                        val isCancelled = err is OneSayException && err.errorType == "sdk.cancelled"
                        if (!isCancelled) {
                            errorMessage = err?.message ?: "LiveKit room connection failed."
                        }
                    }
                },
            ) {
                val room = RoomLocal.current
                LaunchedEffect(room, call.consentObserver) {
                    call.consentObserver.observe(room, this)
                }
                LaunchedEffect(room, call) {
                    room.events.collect { event ->
                        if (event is RoomEvent.Disconnected) {
                            val wasIntentional = intentionalHangup
                            endCall(intentional = false)
                            if (!wasIntentional) {
                                errorMessage = event.error?.message
                                    ?: "Voice call disconnected (${event.reason})."
                            }
                        }
                    }
                }

                val voiceAssistant = rememberVoiceAssistant()

                Text(
                    text = "Agent state: ${voiceAssistant.state}",
                    style = MaterialTheme.typography.titleMedium,
                )

                VoiceAssistantBarVisualizer(
                    voiceAssistant = voiceAssistant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(84.dp),
                    barCount = 15,
                    brush = SolidColor(MaterialTheme.colorScheme.primary),
                )

                Text(
                    text = "Content consent: ${consentSnapshot.state.wireValue} (epoch ${consentSnapshot.epoch})",
                    style = MaterialTheme.typography.bodyMedium,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        enabled = !consentBusy,
                        onClick = {
                            consentBusy = true
                            errorMessage = null
                            scope.launch {
                                try {
                                    if (consentSnapshot.state == VisitorContentConsentState.GRANTED) {
                                        call.tokenSource.withdrawVisitorContentConsent()
                                    } else {
                                        call.tokenSource.grantVisitorContentConsent()
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: OneSayException) {
                                    if (!(intentionalHangup && e.errorType == "sdk.cancelled")) {
                                        errorMessage = e.message
                                    }
                                } catch (t: Throwable) {
                                    errorMessage = t.message ?: "Consent update failed."
                                } finally {
                                    consentBusy = false
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            if (consentSnapshot.state == VisitorContentConsentState.GRANTED) {
                                "Withdraw Consent"
                            } else {
                                "Grant Consent"
                            },
                        )
                    }

                    Button(
                        onClick = { endCall(intentional = true) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Hang Up")
                    }
                }
            }
        }

        if (errorMessage != null) {
            Text(
                text = errorMessage!!,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        if (serviceNotice != null) {
            Text(
                text = serviceNotice!!,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

private const val MICROPHONE_SERVICE_REFUSED: String =
    "Android did not let the microphone service start. The call goes on, but the microphone may stop " +
        "when this app is not on screen. Keep the app open during the call."

private fun voiceCallForegroundServiceIntent(context: Context): Intent =
    Intent(context, VoiceCallForegroundService::class.java)

/**
 * Starts [VoiceCallForegroundService] the way LiveKit's sample starts its service: `startForegroundService`
 * from Android 8 and `startService` below, which is what [ContextCompat.startForegroundService] does.
 *
 * Call it while the call screen is visible and after the microphone permission was granted: Android asks
 * for both before a service may use the microphone, and refuses a start from the background. A refusal does
 * not end the app. It comes back as a sentence for the user; `null` means that Android took the start.
 */
private fun startVoiceCallForegroundService(context: Context): String? {
    return try {
        ContextCompat.startForegroundService(context, voiceCallForegroundServiceIntent(context))
        null
    } catch (_: IllegalStateException) {
        // Android 12 and later: ForegroundServiceStartNotAllowedException, when the app is not visible.
        MICROPHONE_SERVICE_REFUSED
    } catch (_: SecurityException) {
        MICROPHONE_SERVICE_REFUSED
    }
}

/**
 * Stops the service by asking it to stop itself. Android ends an app whose service was started with
 * `startForegroundService` and is stopped before it entered the foreground, and a join that fails at once
 * would do that with `stopService`. The stop command is delivered after the start, so the service has
 * entered the foreground when it stops. `stopService` is the fallback when Android does not take the command.
 */
private fun stopVoiceCallForegroundService(context: Context) {
    val intent = voiceCallForegroundServiceIntent(context)
    try {
        context.startService(Intent(intent).setAction(VoiceCallForegroundService.ACTION_STOP))
    } catch (_: IllegalStateException) {
        context.stopService(intent)
    }
}
