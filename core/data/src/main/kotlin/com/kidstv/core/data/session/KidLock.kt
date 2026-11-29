package com.kidstv.core.data.session

import android.app.Activity
import android.app.ActivityManager
import com.kidstv.core.data.repository.ParentalRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The child lock: screen pinning (lock task) that only the parents' PIN undoes. Android lets the
 * user unpin with Back + Recents without a PIN, so [reassert] pins again whenever the app is in
 * front. Parents can suspend it briefly (with the PIN) to open the TV picker.
 */
@Singleton
class KidLock @Inject constructor(private val parental: ParentalRepository) {
    private var suspendedAt = 0L
    private var pausedWhileSuspended = false

    suspend fun activate(activity: Activity): Boolean {
        if (!parental.current().hasPinConfigured) return false
        parental.setKidLockActive(true)
        runCatching { activity.startLockTask() }
        return true
    }

    suspend fun deactivate(activity: Activity) {
        parental.setKidLockActive(false)
        runCatching { activity.stopLockTask() }
    }

    /** Unpins for up to two minutes (parents connecting the TV); pinned again on return. */
    fun suspendFor(activity: Activity) {
        suspendedAt = System.currentTimeMillis()
        pausedWhileSuspended = false
        runCatching { activity.stopLockTask() }
    }

    fun cancelSuspension() {
        suspendedAt = 0L
    }

    fun onHostPaused() {
        if (suspendedAt != 0L) pausedWhileSuspended = true
    }

    /** Called on resume and periodically while the app is in front. */
    fun reassert(activity: Activity, fromResume: Boolean = false) {
        if (!parental.settings.value.isKidLockActive) return
        if (suspendedAt != 0L) {
            val expired = System.currentTimeMillis() - suspendedAt > SUSPEND_MS
            if ((fromResume && pausedWhileSuspended) || expired) {
                suspendedAt = 0L
                pausedWhileSuspended = false
            } else {
                return
            }
        }
        val am = activity.getSystemService(ActivityManager::class.java)
        if (am?.lockTaskModeState == ActivityManager.LOCK_TASK_MODE_NONE) runCatching { activity.startLockTask() }
    }

    companion object {
        private const val SUSPEND_MS = 120_000L
    }
}
