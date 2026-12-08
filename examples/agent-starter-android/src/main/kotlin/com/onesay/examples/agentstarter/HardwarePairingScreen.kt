package com.onesay.examples.agentstarter

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.onesay.sdk.control.OneSayAuthConfig
import com.onesay.sdk.control.OneSayControlClient
import com.onesay.sdk.control.OneSayControlConfig
import com.onesay.sdk.control.OneSayException
import com.onesay.sdk.control.OneSayHardwarePairing
import com.onesay.sdk.control.generated.DevicePairingClaimResource
import com.onesay.sdk.control.generated.DevicePairingConfirmRequest
import com.onesay.sdk.control.generated.DevicePairingLookupResource
import com.onesay.sdk.control.generated.MyDeviceSummary
import com.onesay.sdk.control.generated.OneSayEnvironment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * RFC 8628 hardware companion pairing screen supporting QR URL parsing and 6-character
 * Crockford Base32 short-code lookup, claiming, and listing canonical paired devices.
 */
@Composable
fun HardwarePairingScreen(
    environment: OneSayEnvironment,
) {
    val scope = rememberCoroutineScope()
    var bearerToken by remember { mutableStateOf("") }
    var codeOrQrInput by remember { mutableStateOf("") }
    var deviceName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var lookupResult by remember { mutableStateOf<DevicePairingLookupResource?>(null) }
    var claimResult by remember { mutableStateOf<DevicePairingClaimResource?>(null) }
    var myDevices by remember { mutableStateOf<List<MyDeviceSummary>>(emptyList()) }

    fun resolvePairingCode(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true)
        ) {
            OneSayHardwarePairing.parsePairingQrUrl(trimmed).userCode
        } else {
            OneSayHardwarePairing.requireValidUserCode(trimmed)
        }
    }

    fun buildClient(): OneSayControlClient = OneSayControlClient(
        config = OneSayControlConfig(
            environment = environment,
            auth = OneSayAuthConfig.StaticBearer(bearerToken.trim()),
        ),
    )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = bearerToken,
            onValueChange = { bearerToken = it },
            label = { Text("Short-Lived User Bearer Token") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = codeOrQrInput,
            onValueChange = { codeOrQrInput = it },
            label = { Text("6-Char Pairing Code or QR URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = deviceName,
            onValueChange = { deviceName = it },
            label = { Text("Optional Device Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Button(
            enabled = !busy && bearerToken.isNotBlank() && codeOrQrInput.isNotBlank(),
            onClick = {
                busy = true
                errorMessage = null
                claimResult = null
                scope.launch {
                    try {
                        val userCode = resolvePairingCode(codeOrQrInput)
                        val response = buildClient().lookupDevicePairing(userCode)
                        lookupResult = response.data
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: OneSayException) {
                        errorMessage = e.message
                    } catch (t: Throwable) {
                        errorMessage = t.message ?: "Pairing lookup failed."
                    } finally {
                        busy = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (busy) "Looking up..." else "Lookup Device Code")
        }

        val lookup = lookupResult
        if (lookup != null) {
            Text(
                text = "Found ${lookup.model} (${lookup.boardFamily} #${lookup.hardwareShortId}) - ${lookup.ownershipState}",
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(
                enabled = !busy && lookup.status == "pending" && lookup.ownershipState != "owned_by_other",
                onClick = {
                    busy = true
                    errorMessage = null
                    scope.launch {
                        try {
                            val userCode = resolvePairingCode(codeOrQrInput)
                            val response = buildClient().claimDevicePairing(
                                DevicePairingConfirmRequest(
                                    userCode = userCode,
                                    workspaceMode = "personal_default",
                                    deviceName = deviceName.trim().ifEmpty { null },
                                ),
                            )
                            claimResult = response.data
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: OneSayException) {
                            errorMessage = e.message
                        } catch (t: Throwable) {
                            errorMessage = t.message ?: "Device claim failed."
                        } finally {
                            busy = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Claim to Personal Default Workspace")
            }
        }

        val claimed = claimResult
        if (claimed != null) {
            Text(
                text = "Paired canonical device ${claimed.device.id} (${claimed.device.name})",
                style = MaterialTheme.typography.titleSmall,
            )
        }

        OutlinedButton(
            enabled = !busy && bearerToken.isNotBlank(),
            onClick = {
                busy = true
                errorMessage = null
                scope.launch {
                    try {
                        myDevices = buildClient().listMyDevices().data
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: OneSayException) {
                        errorMessage = e.message
                    } catch (t: Throwable) {
                        errorMessage = t.message ?: "Unable to list devices."
                    } finally {
                        busy = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Refresh My Devices (${myDevices.size})")
        }

        for (item in myDevices) {
            Text(
                text = "${item.device.name} (${item.device.id}) — ${item.projectName}",
                style = MaterialTheme.typography.bodySmall,
            )
        }

        if (errorMessage != null) {
            Text(
                text = errorMessage!!,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
