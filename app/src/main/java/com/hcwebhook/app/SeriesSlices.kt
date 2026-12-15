package com.hcwebhook.app

import java.time.Instant

/** A series record: its id and all its samples. */
internal data class SeriesRecord<T>(val id: String, val samples: List<T>)

/**
 * Reads [startTime, endTime) in slices with edges on multiples of [sliceSeconds] and reduces
 * the samples of one slice before the next read.
 *
 * Health Connect matches a series record by its start time, so only the first slice returns a
 * record that crosses an edge. Its later samples wait for their own slice. The last slice
 * also gets the samples after [endTime].
 */
internal suspend fun <T, R> readSeriesInSlices(
    startTime: Instant,
    endTime: Instant,
    sliceSeconds: Long,
    read: suspend (Instant, Instant) -> List<SeriesRecord<T>>,
    timeOf: (T) -> Instant,
    reduce: (List<T>) -> List<R>,
): List<R> {
    val result = mutableListOf<R>()
    val seenIds = HashSet<String>()
    var pending = emptyList<T>()
    var sliceStart = startTime
    while (sliceStart.isBefore(endTime)) {
        val nextEdge = Instant.ofEpochSecond((sliceStart.epochSecond / sliceSeconds + 1) * sliceSeconds)
        val sliceEnd = minOf(nextEdge, endTime)
        // A version of Health Connect that matches by overlap returns a record again.
        val samples = pending + read(sliceStart, sliceEnd)
            .filter { seenIds.add(it.id) }
            .flatMap { record -> record.samples.filter { !timeOf(it).isBefore(startTime) } }
        val isLast = sliceEnd == endTime
        val (ready, later) = samples.partition { isLast || timeOf(it).isBefore(sliceEnd) }
        result += reduce(ready)
        pending = later
        sliceStart = sliceEnd
    }
    return result
}
