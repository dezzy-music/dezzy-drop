package com.mochyy.mochymusic.connect.link

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopLinkTimeoutTest {
    @Test
    fun timeoutConstantsAreSeparatedAsSpecified() {
        assertEquals(40_000L, DesktopLink.OFFER_TIMEOUT_MS)
        assertEquals(120_000L, DesktopLink.CONSENT_TIMEOUT_MS)
        assertEquals(40_000L, DesktopLink.ACK_TIMEOUT_MS)
    }

    @Test
    fun offerTimeoutStopsWithoutWaitingForConsentOrAck() = runBlocking {
        var consentCalled = false
        var sendCalled = false
        val result = DesktopLink.runExchangePhases<String, Boolean, Boolean>(
            offerTimeoutMs = 50,
            consentTimeoutMs = 500,
            ackTimeoutMs = 500,
            awaitOffer = {
                delay(300)
                "offer"
            },
            needsConsent = { true },
            awaitConsent = {
                consentCalled = true
                true
            },
            sendSessions = { _, _ -> sendCalled = true },
            awaitAck = { true },
            onAck = { _, _ -> DesktopLink.LinkState.Done("PC") },
            onNoOffer = { DesktopLink.LinkState.Failed("no-offer") },
            onConsentTimeout = { DesktopLink.LinkState.Failed("consent-timeout") },
            onNoAck = { DesktopLink.LinkState.Failed("no-ack") },
        )
        assertEquals(DesktopLink.LinkState.Failed("no-offer"), result)
        assertFalse(consentCalled)
        assertFalse(sendCalled)
    }

    @Test
    fun consentAndAckGetIndependentBudgets() = runBlocking {
        var ackStarted = false
        val result = DesktopLink.runExchangePhases<String, Boolean, Boolean>(
            offerTimeoutMs = 150,
            consentTimeoutMs = 150,
            ackTimeoutMs = 150,
            awaitOffer = {
                delay(90)
                "desktop-offer"
            },
            needsConsent = { true },
            awaitConsent = {
                delay(90)
                true
            },
            sendSessions = { _, _ -> },
            awaitAck = {
                ackStarted = true
                delay(90)
                true
            },
            onAck = { _, _ -> DesktopLink.LinkState.Done("PC", listOf("connect")) },
            onNoOffer = { DesktopLink.LinkState.Failed("no-offer") },
            onConsentTimeout = { DesktopLink.LinkState.Failed("consent-timeout") },
            onNoAck = { DesktopLink.LinkState.Failed("no-ack") },
        )
        assertTrue(ackStarted)
        // Total elapsed is ~270ms (> any single 150ms budget), yet each phase succeeded within 150ms.
        assertEquals(DesktopLink.LinkState.Done("PC", listOf("connect")), result)
    }

    @Test
    fun ackTimeoutReturnsNoAckAfterSlowConsent() = runBlocking {
        val result = DesktopLink.runExchangePhases<String, Boolean, Boolean>(
            offerTimeoutMs = 120,
            consentTimeoutMs = 200,
            ackTimeoutMs = 60,
            awaitOffer = { "offer" },
            needsConsent = { true },
            awaitConsent = {
                delay(120)
                true
            },
            sendSessions = { _, _ -> },
            awaitAck = {
                delay(200)
                true
            },
            onAck = { _, _ -> DesktopLink.LinkState.Done("PC") },
            onNoOffer = { DesktopLink.LinkState.Failed("no-offer") },
            onConsentTimeout = { DesktopLink.LinkState.Failed("consent-timeout") },
            onNoAck = { DesktopLink.LinkState.Failed("no-ack") },
        )
        assertEquals(DesktopLink.LinkState.Failed("no-ack"), result)
    }
}
