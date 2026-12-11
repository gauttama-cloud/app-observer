package ru.gauttama.appobserver.upload

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

enum class NetworkKind {
    WIFI,
    MOBILE,
    OTHER,
    NONE,
}

fun Context.currentNetworkKind(): NetworkKind {
    val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val network = cm.activeNetwork ?: return NetworkKind.NONE
    val caps = cm.getNetworkCapabilities(network) ?: return NetworkKind.NONE
    return when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkKind.WIFI
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkKind.MOBILE
        else -> NetworkKind.OTHER
    }
}
