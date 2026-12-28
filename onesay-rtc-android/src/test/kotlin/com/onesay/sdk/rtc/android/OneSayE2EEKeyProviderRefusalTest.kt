package com.onesay.sdk.rtc.android

import com.onesay.sdk.control.OneSayAuthConfig
import com.onesay.sdk.control.OneSayControlClient
import com.onesay.sdk.control.OneSayControlConfig
import com.onesay.sdk.control.OneSayException
import com.onesay.sdk.control.OneSayHttpRequest
import com.onesay.sdk.control.OneSayHttpTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class OneSayE2EEKeyProviderRefusalTest {
    @Test
    fun `the key provider cannot be built in this release and fails with the gate error before LiveKit is touched`() {
        val requests = mutableListOf<OneSayHttpRequest>()
        val control = OneSayControlClient(
            config = OneSayControlConfig(auth = OneSayAuthConfig.StaticBearer("user-short-lived-token")),
            transport = OneSayHttpTransport { req ->
                requests.add(req)
                throw IllegalStateException("no request is expected")
            },
        )

        // No LiveKit.create and no LiveKit.init ran in this JVM: the default key provider would call native code
        // and fail with another error if the gate did not come first.
        val error = assertThrows(OneSayException::class.java) {
            OneSayE2EEKeyProvider(
                controlClient = control,
                connectionId = "conn_00000000000000000000000000",
                roomId = "room_00000000000000000000000000",
                connectionGeneration = 1L,
                scope = CoroutineScope(Dispatchers.Unconfined),
            )
        }
        assertEquals("sdk.rtc_encryption", error.errorType)
        assertEquals(false, error.isRetryable)
        assertEquals(0, requests.size, "no key is read")
    }
}
