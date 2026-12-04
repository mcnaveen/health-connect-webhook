package com.hcwebhook.app

import org.junit.Assert.assertEquals
import androidx.work.WorkInfo
import androidx.work.ExistingWorkPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncTriggerTest {

    @Test
    fun firstTrigger_isAllowed() {
        assertTrue(SyncTrigger.allows(null, 1_000))
    }

    @Test
    fun secondTriggerWithinAMinute_isRefused() {
        assertFalse(SyncTrigger.allows(1_000, 1_000 + SyncTrigger.MIN_INTERVAL_MS - 1))
        assertTrue(SyncTrigger.allows(1_000, 1_000 + SyncTrigger.MIN_INTERVAL_MS))
    }

    @Test
    fun clockGoingBackwards_doesNotBlock() {
        assertTrue(SyncTrigger.allows(100_000, 50_000))
    }

    @Test
    fun onlyARunningSyncIsKept() {
        assertEquals(ExistingWorkPolicy.KEEP, SyncTrigger.policyFor(listOf(WorkInfo.State.RUNNING)))
        assertEquals(ExistingWorkPolicy.REPLACE, SyncTrigger.policyFor(listOf(WorkInfo.State.ENQUEUED)))
        assertEquals(ExistingWorkPolicy.REPLACE, SyncTrigger.policyFor(emptyList()))
    }

    @Test
    fun waitsOnlyWithoutNetworkForARemoteWebhook() {
        assertTrue(SyncTrigger.needsNetworkWait(false, listOf("https://example.com/hook")))
        assertFalse(SyncTrigger.needsNetworkWait(true, listOf("http://192.168.1.10:8123")))
        assertFalse(SyncTrigger.needsNetworkWait(false, listOf("http://localhost:8787", "127.0.0.1:50051")))
        assertFalse(SyncTrigger.needsNetworkWait(false, emptyList()))
    }

    @Test
    fun retriesEnd() {
        assertTrue(SyncWorker.mayRetry(0))
        assertTrue(SyncWorker.mayRetry(3))
        assertFalse(SyncWorker.mayRetry(4))
    }
}
