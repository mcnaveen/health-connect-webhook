package com.hcwebhook.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.time.Instant

class PayloadChunksTest {

    private val t0 = Instant.parse("2026-10-22T00:00:00Z")

    private fun heartRate(n: Int) = List(n) { HeartRateData(bpm = 60L + it, time = t0.plusSeconds(it * 60L)) }
    private fun steps(n: Int) = List(n) { StepsData(count = it.toLong(), startTime = t0, endTime = t0.plusSeconds(60)) }
    private fun deleted(n: Int) = List(n) { DeletedRecord(HealthDataType.HEART_RATE, "gone-$it") }

    @Test
    fun dataThatFits_staysOnePayload() {
        val data = emptyHealthData().copy(steps = steps(3), deleted = deleted(2))

        val chunks = data.chunked(5)

        assertEquals(1, chunks.size)
        assertSame(data, chunks.single())
    }

    @Test
    fun largeData_splitsIntoFullPartsWithNothingLostOrRepeated() {
        val data = emptyHealthData().copy(steps = steps(4), heartRate = heartRate(7), deleted = deleted(5))

        val chunks = data.chunked(5)

        assertEquals(listOf(5, 5, 5, 1), chunks.map { it.itemCount() })
        assertEquals(data.steps, chunks.flatMap { it.steps })
        assertEquals(data.heartRate, chunks.flatMap { it.heartRate })
        assertEquals(data.deleted, chunks.flatMap { it.deleted })
    }

    @Test
    fun halving_alwaysGivesTwoPartsUntilOneItem() {
        for (n in 2..9) {
            val data = emptyHealthData().copy(heartRate = heartRate(n))
            val parts = data.chunked((n + 1) / 2)
            assertEquals(2, parts.size)
            assertEquals(n, parts.sumOf { it.itemCount() })
        }
    }

    @Test
    fun itemCount_includesDeletions() {
        assertEquals(6, emptyHealthData().copy(steps = steps(2), heartRate = heartRate(1), deleted = deleted(3)).itemCount())
    }

    @Test
    fun deletionOfARecordInThePayload_isDropped() {
        val meta = RecordMetadata(dataOrigin = "com.fitbit.FitbitMobile", recordingMethod = "automatic", id = "rewritten")
        val data = emptyHealthData().copy(
            heartRate = listOf(HeartRateData(bpm = 70, time = t0, metadata = meta)),
            deleted = listOf(DeletedRecord(HealthDataType.HEART_RATE, "rewritten"), DeletedRecord(HealthDataType.HEART_RATE, "gone")),
        )

        assertEquals(listOf("gone"), data.withoutDeletionsOfPresentRecords().deleted.map { it.id })
    }

    @Test
    fun tooLargeReceiver_getsSmallerPartsUntilAllFit() = kotlinx.coroutines.runBlocking {
        val data = emptyHealthData().copy(heartRate = heartRate(100))
        val sizes = mutableListOf<Int>()
        val out = deliverSplittingOnTooLarge(listOf(data)) { part ->
            sizes += part.itemCount()
            if (part.itemCount() > 10) Result.failure(HttpResponseException(413, "HTTP 413: Too Large")) else Result.success(Unit)
        }

        assertEquals(true, out.result.isSuccess)
        assertEquals(emptyList<HealthData>(), out.unsent)
        assertEquals(100, sizes.filter { it <= 10 }.sum())
    }

    @Test
    fun otherFailure_keepsFailedAndLaterPartsUnsent() = kotlinx.coroutines.runBlocking {
        val parts = emptyHealthData().copy(heartRate = heartRate(9)).chunked(3)
        var calls = 0
        val out = deliverSplittingOnTooLarge(parts) {
            calls++
            if (calls == 2) Result.failure(HttpResponseException(500, "HTTP 500")) else Result.success(Unit)
        }

        assertEquals(true, out.result.isFailure)
        assertEquals(listOf(3, 3), out.unsent.map { it.itemCount() })
    }

    @Test
    fun singleItemTooLarge_fails() = kotlinx.coroutines.runBlocking {
        val one = emptyHealthData().copy(heartRate = heartRate(1))
        val out = deliverSplittingOnTooLarge(listOf(one)) { Result.failure(HttpResponseException(413, "HTTP 413")) }

        assertEquals(true, out.result.isFailure)
        assertEquals(1, out.unsent.size)
    }

    private fun emptyHealthData() = HealthData(
        steps = emptyList(),
        sleep = emptyList(),
        heartRate = emptyList(),
        heartRateVariability = emptyList(),
        distance = emptyList(),
        activeCalories = emptyList(),
        totalCalories = emptyList(),
        weight = emptyList(),
        height = emptyList(),
        bloodPressure = emptyList(),
        bloodGlucose = emptyList(),
        oxygenSaturation = emptyList(),
        bodyTemperature = emptyList(),
        skinTemperature = emptyList(),
        respiratoryRate = emptyList(),
        restingHeartRate = emptyList(),
        exercise = emptyList(),
        hydration = emptyList(),
        nutrition = emptyList(),
        basalMetabolicRate = emptyList(),
        bodyFat = emptyList(),
        leanBodyMass = emptyList(),
        bodyWaterMass = emptyList(),
        vo2Max = emptyList(),
        boneMass = emptyList(),
        menstruationFlow = emptyList(),
        menstruationPeriod = emptyList(),
        intermenstrualBleeding = emptyList(),
        ovulationTest = emptyList(),
        cervicalMucus = emptyList(),
        sexualActivity = emptyList(),
        basalBodyTemperature = emptyList()
    )
}
