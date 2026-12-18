package com.lastwave.app.data.addon

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Test

class SharedCallsTest {
    private val calls = SharedCalls<String>(ttlMs = 60_000)
    private var fetches = 0

    @Test fun aSecondCallerJoinsTheRequestInFlight() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val first = async { calls.get("k") { fetches++; gate.await(); Result.success("a") } }
        yield()
        val second = async { calls.get("k") { fetches++; Result.success("b") } }
        yield()
        gate.complete(Unit)
        assertThat(first.await().getOrThrow()).isEqualTo("a")
        assertThat(second.await().getOrThrow()).isEqualTo("a")
        assertThat(fetches).isEqualTo(1)
    }

    @Test fun aWaiterAsksItselfWhenTheFirstCallerIsCancelled() = runBlocking {
        val first = async { calls.get("k") { fetches++; awaitCancellation() } }
        yield()
        val second = async { calls.get("k") { fetches++; Result.success("b") } }
        yield()
        first.cancel()
        assertThat(second.await().getOrThrow()).isEqualTo("b")
        assertThat(fetches).isEqualTo(2)
    }

    @Test fun cancellingAWaiterLeavesTheRequestRunning() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val first = async { calls.get("k") { fetches++; gate.await(); Result.success("a") } }
        yield()
        val second = async { calls.get("k") { fetches++; Result.success("b") } }
        yield()
        second.cancel()
        gate.complete(Unit)
        assertThat(first.await().getOrThrow()).isEqualTo("a")
        assertThat(fetches).isEqualTo(1)
    }

    @Test fun aFailureIsNotKept() = runBlocking {
        calls.get("k") { fetches++; Result.failure(Exception("HTTP 500")) }
        assertThat(calls.get("k") { fetches++; Result.success("b") }.getOrThrow()).isEqualTo("b")
        assertThat(fetches).isEqualTo(2)
    }
}
