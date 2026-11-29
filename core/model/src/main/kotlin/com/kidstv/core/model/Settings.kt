package com.kidstv.core.model

/** Parental settings (DataStore). The PIN itself never leaves the data layer. */
data class ParentalSettings(
    val hasPinConfigured: Boolean = false,
    val isKidLockActive: Boolean = false,
    /** Phone works only as a remote: videos play on the TV (Miracast or paired Android TV). */
    val forceTvListOnlyMode: Boolean = false,
    val storageQuotaMb: Int = DEFAULT_QUOTA_MB,
    val pairedTvBaseUrl: String? = null,
    /** Name of the last TV used for mirroring (for "Reconnect to …"). */
    val lastTvName: String? = null,
    /** Streaming quality limit on mobile data (Wi-Fi uses [StreamQuality.WIFI_MAX_HEIGHT]). */
    val mobileDataMaxHeight: Int = StreamQuality.MOBILE_DEFAULT_HEIGHT,
) {
    companion object {
        const val DEFAULT_QUOTA_MB = 4 * 1024
        const val MIN_QUOTA_MB = 256
        const val MAX_QUOTA_MB = 128 * 1024
    }
}

object StreamQuality {
    const val WIFI_MAX_HEIGHT = 1080
    const val MOBILE_DEFAULT_HEIGHT = 480
    const val DOWNLOAD_MAX_HEIGHT = 720
}

data class StorageSnapshot(
    val totalDeviceBytes: Long,
    val freeDeviceBytes: Long,
    val appVideosBytes: Long,
    val quotaBytes: Long,
    val safetyReserveBytes: Long,
) {
    val maxUsableByQuotaBytes: Long get() = quotaBytes.coerceAtLeast(0L)

    val freeByDeviceSafetyBytes: Long get() = (freeDeviceBytes - safetyReserveBytes).coerceAtLeast(0L)

    val remainingAllowedBytes: Long
        get() = minOf((maxUsableByQuotaBytes - appVideosBytes).coerceAtLeast(0L), freeByDeviceSafetyBytes)

    val usedRatioOfQuota: Float
        get() = if (maxUsableByQuotaBytes <= 0L) 1f else (appVideosBytes.toFloat() / maxUsableByQuotaBytes).coerceIn(0f, 1f)

    companion object {
        val EMPTY = StorageSnapshot(0L, 0L, 0L, 0L, 0L)
    }
}
