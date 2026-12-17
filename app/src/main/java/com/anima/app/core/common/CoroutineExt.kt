package com.anima.app.core.common

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException

/**
 * Executes [block] returning a [Result], rethrowing structured-concurrency [CancellationException]
 * while still capturing [TimeoutCancellationException] as a failure result.
 */
inline fun <T> suspendRunCatching(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (ce: CancellationException) {
    if (ce is TimeoutCancellationException) Result.failure(ce) else throw ce
} catch (t: Throwable) {
    Result.failure(t)
}
