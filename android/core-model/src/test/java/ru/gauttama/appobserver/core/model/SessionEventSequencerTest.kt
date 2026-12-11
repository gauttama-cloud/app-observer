package ru.gauttama.appobserver.core.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.ConcurrentHashMap

class SessionEventSequencerTest {

    @Test
    fun `next starts at one and increments`() {
        val seq = SessionEventSequencer()
        assertEquals(0L, seq.current())
        assertEquals(1L, seq.next())
        assertEquals(2L, seq.next())
        assertEquals(3L, seq.next())
        assertEquals(3L, seq.current())
    }

    @Test
    fun `reset returns to zero`() {
        val seq = SessionEventSequencer()
        seq.next()
        seq.next()
        seq.reset()
        assertEquals(0L, seq.current())
        assertEquals(1L, seq.next())
    }

    @Test
    fun `concurrent next yields unique values`() {
        val seq = SessionEventSequencer()
        val threads = 8
        val perThread = 250
        val seen = ConcurrentHashMap.newKeySet<Long>()
        val pool = Executors.newFixedThreadPool(threads)
        val start = CountDownLatch(1)
        val done = CountDownLatch(threads)
        repeat(threads) {
            pool.execute {
                start.await()
                repeat(perThread) { seen.add(seq.next()) }
                done.countDown()
            }
        }
        start.countDown()
        assertEquals(true, done.await(10, TimeUnit.SECONDS))
        pool.shutdown()
        assertEquals(threads * perThread, seen.size)
        assertEquals((threads * perThread).toLong(), seq.current())
    }
}
