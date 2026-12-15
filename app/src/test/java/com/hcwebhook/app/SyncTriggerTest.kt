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
    fun aRunningSyncStaysAndTheNextOneWaits() {
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, SyncTrigger.policyFor(listOf(WorkInfo.State.RUNNING)))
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

    private val zone = java.time.ZoneOffset.UTC
    private val now = java.time.Instant.parse("2026-12-15T12:00:00Z")

    private fun window(days: String? = null, start: String? = null, end: String? = null) =
        SyncTrigger.parseWindow(days, start, end, zone, now)

    @Test
    fun window_noExtras_isNone() {
        assertEquals(WindowResult.None, window())
        assertEquals(WindowResult.None, window(days = " "))
    }

    @Test
    fun window_days_parsesWithinLimit() {
        assertEquals(WindowResult.Valid(SyncWindow(days = 7)), window(days = "7"))
        assertEquals(WindowResult.Valid(SyncWindow(days = 365)), window(days = "365"))
        assertTrue(window(days = "0") is WindowResult.Invalid)
        assertTrue(window(days = "366") is WindowResult.Invalid)
        assertTrue(window(days = "abc") is WindowResult.Invalid)
    }

    @Test
    fun window_startAlone_endsNow() {
        val result = window(start = "2026-12-01") as WindowResult.Valid
        assertEquals(java.time.Instant.parse("2026-12-01T00:00:00Z"), result.window.start)
        assertEquals(now, result.window.end)
    }

    @Test
    fun window_endDate_isInclusive() {
        val result = window(start = "2026-12-01", end = "2026-12-03") as WindowResult.Valid
        assertEquals(java.time.Instant.parse("2026-12-04T00:00:00Z"), result.window.end)
    }

    @Test
    fun window_startWinsOverDays() {
        val result = window(days = "7", start = "2026-12-01") as WindowResult.Valid
        assertEquals(null, result.window.days)
        assertEquals(java.time.Instant.parse("2026-12-01T00:00:00Z"), result.window.start)
    }

    @Test
    fun window_badDates_areInvalid() {
        assertTrue(window(start = "yesterday") is WindowResult.Invalid)
        assertTrue(window(end = "2026-12-03") is WindowResult.Invalid)
        assertTrue(window(start = "2026-12-05", end = "2026-12-01") is WindowResult.Invalid)
    }

    @Test
    fun adbCommand_addsWindowExtras() {
        assertEquals(
            "adb shell am broadcast -a com.hcwebhook.app.ACTION_SYNC -p com.hcwebhook.app --es days 7",
            SyncTrigger.adbCommand("com.hcwebhook.app", emptyList(), SyncTrigger.windowExtras(7, null, null)),
        )
    }

    @Test
    fun webhooks_parseAndMatchByNameOrUrl() {
        val a = WebhookConfig(url = "https://a.test", name = "Home Assistant")
        val b = WebhookConfig(url = "https://b.test")
        val off = WebhookConfig(url = "https://c.test", name = "Off", isEnabled = false)
        val all = listOf(a, b, off)
        assertEquals(null, SyncTrigger.parseWebhooks(null))
        assertEquals(null, SyncTrigger.parseWebhooks(" "))
        assertEquals(listOf("Home Assistant", "https://b.test"), SyncTrigger.parseWebhooks("Home Assistant, https://b.test,"))
        assertEquals(listOf(a), SyncTrigger.resolveWebhooks(listOf("home assistant"), all))
        assertEquals(listOf(b), SyncTrigger.resolveWebhooks(listOf("https://b.test"), all))
        assertEquals(emptyList<WebhookConfig>(), SyncTrigger.resolveWebhooks(listOf("Off", "nope"), all))
        assertEquals("Home Assistant", SyncTrigger.webhookKey(a))
        assertEquals("b.test", SyncTrigger.webhookKey(b))
        assertEquals(listOf(b), SyncTrigger.resolveWebhooks(listOf("B.TEST"), all))
    }

    @Test
    fun targetId_separatesTargets() {
        val heart = listOf(HealthDataType.HEART_RATE)
        val sleep = listOf(HealthDataType.SLEEP)
        assertEquals("", SyncTrigger.targetId(null, null, null))
        assertEquals(SyncTrigger.targetId(heart, null, listOf("A")), SyncTrigger.targetId(heart, null, listOf("a")))
        assertFalse(SyncTrigger.targetId(heart, null, listOf("A")) == SyncTrigger.targetId(sleep, null, listOf("B")))
        assertFalse(SyncTrigger.targetId(heart, null, null) == SyncTrigger.targetId(heart, SyncWindow(days = 3), null))
    }

    @Test
    fun globalCap_limitsAllTargetsTogether() {
        val now = 100_000L
        assertTrue(SyncTrigger.withinGlobalCap(emptyList(), now))
        assertTrue(SyncTrigger.withinGlobalCap(List(SyncTrigger.MAX_TRIGGERS_PER_MINUTE - 1) { now - 1 }, now))
        assertFalse(SyncTrigger.withinGlobalCap(List(SyncTrigger.MAX_TRIGGERS_PER_MINUTE) { now - 1 }, now))
        // Older than a minute does not count.
        assertTrue(SyncTrigger.withinGlobalCap(List(50) { now - 61_000 }, now))
    }

    @Test
    fun automation_findsByNameAnyCase_andBuildsWindow() {
        val a = Automation(name = "Heart to A", types = setOf("HEART_RATE"), webhooks = setOf("a.test"), mode = "DAYS", days = 3)
        val b = Automation(name = "Plain")
        val all = listOf(a, b)
        assertEquals(a, Automation.find(" heart TO a ", all))
        assertEquals(null, Automation.find("nope", all))
        assertEquals(listOf(HealthDataType.HEART_RATE), a.typeList())
        assertEquals(WindowResult.Valid(SyncWindow(days = 3)), a.window())
        assertEquals(WindowResult.None, b.window())
        assertTrue(Automation(name = "x", mode = "CUSTOM").window() is WindowResult.Invalid)
        assertTrue(Automation(name = "x", mode = "DAYS", days = 0).window() is WindowResult.Invalid)
    }

    @Test
    fun adbCommand_automationIsNameOnly() {
        assertEquals(
            "adb shell am broadcast -a com.hcwebhook.app.ACTION_SYNC -p p --es automation 'Heart to A'",
            SyncTrigger.adbCommand("p", listOf(HealthDataType.SLEEP), emptyMap(), listOf("x"), "Heart to A"),
        )
    }

    @Test
    fun adbCommand_quotesWebhookNames() {
        assertEquals(
            "adb shell am broadcast -a com.hcwebhook.app.ACTION_SYNC -p p --es webhooks 'Home Assistant'",
            SyncTrigger.adbCommand("p", emptyList(), emptyMap(), listOf("Home Assistant")),
        )
        assertEquals("abc", SyncTrigger.shellQuote("abc"))
    }

    @Test
    fun rangePreset_todayAndYesterday_followTheClock() {
        val zone = java.time.ZoneId.of("UTC")
        val now = java.time.Instant.parse("2026-12-15T10:30:00Z")
        val todayStart = java.time.Instant.parse("2026-12-15T00:00:00Z")
        val yesterdayStart = java.time.Instant.parse("2026-12-14T00:00:00Z")
        assertEquals(WindowResult.Valid(SyncWindow(start = todayStart)), SyncTrigger.parseWindow(null, null, null, zone, now, "Today"))
        assertEquals(WindowResult.Valid(SyncWindow(start = yesterdayStart, end = todayStart)), SyncTrigger.parseWindow(null, null, null, zone, now, "yesterday"))
        assertTrue(SyncTrigger.parseWindow(null, null, null, zone, now, "tomorrow") is WindowResult.Invalid)
        // Days win over a name, so an older automation keeps its meaning.
        assertEquals(WindowResult.Valid(SyncWindow(days = 3)), SyncTrigger.parseWindow("3", null, null, zone, now, "today"))
        val saved = Automation(name = "x", mode = "YESTERDAY").window()
        assertTrue(saved is WindowResult.Valid && saved.window.start != null && saved.window.end != null)
        assertEquals(mapOf(SyncTrigger.EXTRA_RANGE to "today"), Automation(name = "x", mode = "TODAY").windowExtras())
    }

    @Test
    fun syncEvents_statusAndItems() {
        val ok = Result.success<SyncResult>(SyncResult.Success(mapOf(HealthDataType.STEPS to 3, HealthDataType.SLEEP to 2)))
        assertEquals("success", SyncEvents.statusOf(ok))
        assertEquals(5, SyncEvents.itemsOf(ok))
        assertEquals("no_data", SyncEvents.statusOf(Result.success(SyncResult.NoData)))
        assertEquals("no_data", SyncEvents.statusOf(Result.success(SyncResult.NoMatchingData)))
        val failed = Result.failure<SyncResult>(java.io.IOException("https://x.test/hook?token=secret"))
        assertEquals("failed", SyncEvents.statusOf(failed))
        assertEquals(0, SyncEvents.itemsOf(failed))
    }

    @Test
    fun automationLog_keepsNewestFirst_andCaps() {
        fun e(id: String) = LogEntry(id, 1L, "intent", outcome = "started")
        var list = emptyList<LogEntry>()
        listOf("a", "b", "c").forEach { list = AutomationLog.append(list, e(it), max = 2) }
        assertEquals(listOf("c", "b"), list.map { it.id })
        val done = AutomationLog.finish(list, "b", "success", 4, null)
        assertEquals("success", done.first { it.id == "b" }.result)
        assertEquals(4, done.first { it.id == "b" }.items)
        assertEquals(null, done.first { it.id == "c" }.result)
    }

    @Test
    fun via_mapsSources() {
        assertEquals("tasker", SyncTrigger.via("tasker"))
        assertEquals("app", SyncTrigger.via("anything else"))
    }
}
