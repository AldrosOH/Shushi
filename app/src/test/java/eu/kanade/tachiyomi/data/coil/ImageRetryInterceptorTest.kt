package eu.kanade.tachiyomi.data.coil

import eu.kanade.tachiyomi.network.HttpException
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException
import java.net.SocketTimeoutException

class ImageRetryInterceptorTest {

    @Test
    fun retriesTransientNetworkAndRateLimitFailuresOnly() {
        assertTrue(isTransientImageFailure(SocketTimeoutException("timeout")))
        assertTrue(isTransientImageFailure(IOException("connection reset")))
        assertTrue(isTransientImageFailure(HttpException(429)))
        assertTrue(isTransientImageFailure(HttpException(503)))
        assertTrue(isTransientImageFailure(HttpException(408)))

        assertFalse(isTransientImageFailure(HttpException(404)))
        assertFalse(isTransientImageFailure(HttpException(403)))
        assertFalse(isTransientImageFailure(HttpException(400)))
        assertFalse(isTransientImageFailure(IllegalStateException("bad url")))
    }
}
