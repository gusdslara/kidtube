package com.kidstv.feature.remote

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * `kidtube://tv-sync?tv=http://192.168.1.50:8787`: the TV's QR page, opened on the child's phone,
 * hands the TV's address to the app, which opens "Copy library to the TV" with it filled in.
 */
object TvSyncLink {
    const val SCHEME = "kidtube"
    const val HOST = "tv-sync"

    private val _pending = MutableStateFlow<String?>(null)
    val pending: StateFlow<String?> = _pending.asStateFlow()

    /** Returns true if [scheme]/[host] is the sync link and its TV address is on the home network. */
    fun offer(scheme: String?, host: String?, tvParam: String?): Boolean {
        if (scheme != SCHEME || host != HOST) return false
        val url = tvParam?.let(TvSyncViewModel::normalizeTvUrl) ?: return false
        _pending.value = url
        return true
    }

    fun consume() {
        _pending.value = null
    }
}
