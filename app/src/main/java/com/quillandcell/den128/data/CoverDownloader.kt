package com.quillandcell.den128.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * The only code in 128-Bit Den that uses the network: it fetches one cover picture by its name.
 * Nothing about the player, the phone or the files is sent, no cookies are kept, and redirects
 * to other addresses are not followed.
 */
class CoverDownloader(context: Context) {
    private val net = context.applicationContext.getSystemService(ConnectivityManager::class.java)

    enum class Link { NONE, METERED, WIFI }

    fun link(): Link {
        val c = runCatching { net?.getNetworkCapabilities(net.activeNetwork) }.getOrNull() ?: return Link.NONE
        return when {
            !c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> Link.NONE
            c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) -> Link.WIFI
            else -> Link.METERED
        }
    }

    /** The picture's bytes, or null if there is no such picture. Throws IOException when offline or busy. */
    fun fetch(name: String): ByteArray? {
        val c = URL(BASE + Uri.encode(name) + ".png").openConnection() as HttpsURLConnection
        try {
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = 20_000
            c.useCaches = false
            c.setRequestProperty("User-Agent", "128BitDen")   // Android's default would name the phone model
            c.setRequestProperty("Accept", "image/*")
            when (c.responseCode) {
                200 -> Unit
                404, 410 -> return null
                else -> throw IOException("server said ${c.responseCode}")
            }
            c.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(32 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_BYTES) return null
                }
                return out.toByteArray().takeIf { it.size > 100 }
            }
        } finally { c.disconnect() }
    }

    private companion object {
        const val BASE = "https://raw.githubusercontent.com/libretro-thumbnails/Sega_-_Dreamcast/master/Named_Boxarts/"
        const val MAX_BYTES = 8 * 1024 * 1024
    }
}
