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

    @Test
    fun parseTypes_missingOrBlank_meansNoFilter() {
        assertEquals(null, SyncTrigger.parseTypes(null))
        assertEquals(null, SyncTrigger.parseTypes("  "))
    }

    @Test
    fun parseTypes_acceptsCaseAndSeparatorVariants() {
        assertEquals(
            listOf(HealthDataType.STEPS, HealthDataType.HEART_RATE),
            SyncTrigger.parseTypes("steps, Heart-Rate,steps"),
        )
    }

    @Test
    fun parseTypes_unknownNamesAreDropped() {
        assertEquals(listOf(HealthDataType.SLEEP), SyncTrigger.parseTypes("sleep,nope"))
        assertEquals(emptyList<HealthDataType>(), SyncTrigger.parseTypes("nope"))
    }

    @Test
    fun adbCommand_listsSortedTypes_andRoundTrips() {
        val cmd = SyncTrigger.adbCommand("com.hcwebhook.app", listOf(HealthDataType.STEPS, HealthDataType.HEART_RATE))
        assertEquals(
            "adb shell am broadcast -a com.hcwebhook.app.ACTION_SYNC -p com.hcwebhook.app --es types heart_rate,steps",
            cmd,
        )
        assertEquals(
            listOf(HealthDataType.HEART_RATE, HealthDataType.STEPS),
            SyncTrigger.parseTypes(SyncTrigger.typesExtra(listOf(HealthDataType.STEPS, HealthDataType.HEART_RATE))),
        )
    }

    @Test
    fun adbCommand_withoutTypes_hasNoExtra() {
        assertEquals(
            "adb shell am broadcast -a com.hcwebhook.app.ACTION_SYNC -p com.hcwebhook.app",
            SyncTrigger.adbCommand("com.hcwebhook.app", emptyList()),
        )
    }

    @Test
    fun taskerBlurb_listsNames_orAllText() {
        assertEquals("Steps, Sleep", TaskerPlugin.blurb(listOf("Steps", "Sleep"), "All"))
        assertEquals("All", TaskerPlugin.blurb(emptyList(), "All"))
    }
}
