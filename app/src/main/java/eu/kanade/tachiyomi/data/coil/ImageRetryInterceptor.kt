package eu.kanade.tachiyomi.data.coil

import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageResult
import coil3.request.SuccessResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.IOException
import coil3.network.HttpException as CoilHttpException
import eu.kanade.tachiyomi.network.HttpException as AppHttpException

/**
 * Deduplicates concurrent network URL requests at the same size and retries transient failures
 * (timeouts, connection resets, HTTP 429/5xx) so scrolling poster grids don't leave blank cards.
 */
class ImageRetryInterceptor : Interceptor {

    private val concurrentUrlRequests = DeDupeConcurrentRequests<ImageResult> { it is SuccessResult }

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val data = chain.request.data
        return if (data is String && data.isNotBlank()) {
            concurrentUrlRequests.apply(data to chain.size) {
                proceedWithRetries(chain)
            }
        } else {
            proceedWithRetries(chain)
        }
    }

    private suspend fun proceedWithRetries(chain: Interceptor.Chain): ImageResult {
        var attempt = 0
        while (true) {
            val result = chain.proceed()
            if (result !is ErrorResult) return result
            val throwable = result.throwable
            if (throwable is CancellationException) throw throwable
            if (!isTransientFailure(throwable) || attempt >= MAX_RETRIES) {
                return result
            }
            attempt++
            delay(INITIAL_BACKOFF_MS shl (attempt - 1))
        }
    }

    private companion object {
        const val MAX_RETRIES = 2
        const val INITIAL_BACKOFF_MS = 250L
    }
}

internal fun isTransientImageFailure(throwable: Throwable): Boolean {
    return isTransientFailure(throwable)
}

private fun isTransientFailure(throwable: Throwable): Boolean {
    val httpCode = when (throwable) {
        is CoilHttpException -> throwable.response.code
        is AppHttpException -> throwable.code
        else -> null
    }
    if (httpCode != null) {
        return httpCode == 408 || httpCode == 425 || httpCode == 429 || httpCode >= 500
    }
    return throwable is IOException ||
        throwable.cause is IOException ||
        throwable.message?.contains("timeout", ignoreCase = true) == true
}
