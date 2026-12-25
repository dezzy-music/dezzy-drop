package com.mochyy.mochymusic.cast

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.Executors

class FilmReloadTest {
    @Test fun reloadAndItsFailureCallbackRunOnThePlayerThread() = runBlocking(Dispatchers.Default) {
        val failure = IllegalStateException("player could not start the load")
        Executors.newSingleThreadExecutor { worker -> Thread(worker, "cast-player-test") }.asCoroutineDispatcher().use { player ->
            val playerThread = withContext(player) { Thread.currentThread() }
            fun assertPlayerThread() = assertSame(playerThread, Thread.currentThread())
            reloadFilmOn(player, start = { assertPlayerThread(); true }) { fail("Started load reported a failure") }
            reloadFilmOn(player, start = { assertPlayerThread(); false }) { error ->
                assertPlayerThread()
                assertEquals(null, error)
            }
            reloadFilmOn(player, start = { assertPlayerThread(); throw failure }) { error ->
                assertPlayerThread()
                assertSame(failure, error)
            }
        }
    }
}
