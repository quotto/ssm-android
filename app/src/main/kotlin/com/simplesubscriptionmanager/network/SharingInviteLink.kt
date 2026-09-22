package com.simplesubscriptionmanager.network

import java.net.URI

object SharingInviteLink {
    private val tokenPattern = Regex("[A-Za-z0-9_-]{43,128}")

    fun tokenFrom(rawUrl: String?, expectedHost: String): String? {
        if (rawUrl == null) return null
        val uri = try { URI(rawUrl) } catch (_: Exception) { return null }
        if (uri.scheme != "https" || !uri.host.equals(expectedHost, ignoreCase = true) ||
            uri.userInfo != null || uri.port != -1 || uri.rawQuery != null || uri.rawFragment != null
        ) return null
        val path = uri.rawPath ?: return null
        if (!path.startsWith("/invite/")) return null
        val token = path.removePrefix("/invite/")
        return token.takeIf { it.matches(tokenPattern) }
    }
}
