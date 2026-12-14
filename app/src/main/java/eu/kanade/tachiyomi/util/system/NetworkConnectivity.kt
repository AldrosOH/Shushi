package eu.kanade.tachiyomi.util.system

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

fun isInternetAvailable(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
    val network = cm.activeNetwork ?: return false
    val capabilities = cm.getNetworkCapabilities(network) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

fun isLikelyNoInternetError(context: Context, errorMessage: String?, throwable: Throwable? = null): Boolean {
    if (!isInternetAvailable(context)) return true
    if (throwable is UnknownHostException ||
        throwable is ConnectException ||
        throwable is NoRouteToHostException ||
        throwable is SocketTimeoutException ||
        throwable is IOException
    ) {
        return true
    }
    val msg = errorMessage?.lowercase().orEmpty()
    return msg.contains("unable to resolve host") ||
        msg.contains("failed to connect") ||
        msg.contains("network is unreachable") ||
        msg.contains("no address associated") ||
        msg.contains("timeout") ||
        msg.contains("offline")
}
