package com.hcwebhook.app

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class SeriesSlicesTest {
    private fun at(seconds: Long): Instant = Instant.ofEpochSecond(seconds)

    private val record = SeriesRecord("a", listOf(at(5), at(15), at(25), at(35)))

    private fun read(matches: (Instant, Instant) -> Boolean): List<Instant> = runBlocking {
        readSeriesInSlices(
            startTime = at(0),
            endTime = at(30),
            sliceSeconds = 10,
            read = { start, end -> if (matches(start, end)) listOf(record) else emptyList() },
            timeOf = { it },
            reduce = { it },
        )
    }

    @Test
    fun keepsAllSamplesWhenOnlyTheStartSliceReturnsTheRecord() {
        assertEquals(record.samples, read { start, end -> at(5) >= start && at(5) < end })
    }

    @Test
    fun doesNotRepeatSamplesWhenEverySliceReturnsTheRecord() {
        assertEquals(record.samples, read { _, _ -> true })
    }
}
