package com.kidstv.core.data.session

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.kidstv.core.common.di.ApplicationScope
import com.kidstv.core.data.repository.ParentalRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Result of a PIN check; [LockedOut] after too many wrong PINs in a row. */
sealed interface PinCheck {
    data object Ok : PinCheck
    data object Wrong : PinCheck
    data class LockedOut(val secondsLeft: Int) : PinCheck
}

/**
 * The parents' area session: opened with the PIN, closed after 10 minutes without a parent
 * action or as soon as the screen turns off. Five wrong PINs lock attempts for 30 s, so a
 * child cannot brute-force a 4-digit PIN.
 */
@Singleton
class ParentSession @Inject constructor(
    @ApplicationContext context: Context,
    private val parental: ParentalRepository,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()

    private var timeout: Job? = null
    private var failures = 0
    private var lockedUntilMs = 0L

    init {
        val screenOff = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = lock()
        }
        ContextCompat.registerReceiver(context, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    /** Checks the PIN (with the wrong-PIN throttle) without opening the parents' area. */
    suspend fun checkPin(pin: String, now: () -> Long = System::currentTimeMillis): PinCheck {
        val wait = lockedUntilMs - now()
        if (wait > 0) return PinCheck.LockedOut(((wait + 999) / 1000).toInt())
        return if (parental.verifyPin(pin)) {
            failures = 0
            PinCheck.Ok
        } else {
            if (++failures >= MAX_FAILURES) {
                failures = 0
                lockedUntilMs = now() + LOCKOUT_MS
                PinCheck.LockedOut((LOCKOUT_MS / 1000).toInt())
            } else {
                PinCheck.Wrong
            }
        }
    }

    suspend fun unlock(pin: String): PinCheck = checkPin(pin).also { if (it == PinCheck.Ok) open() }

    /** Right after the parent creates the PIN they are already in. */
    fun open() {
        _unlocked.value = true
        touch()
    }

    fun lock() {
        timeout?.cancel()
        _unlocked.value = false
    }

    /** Every parent action renews the 10-minute window. */
    fun touch() {
        if (!_unlocked.value) return
        timeout?.cancel()
        timeout = scope.launch {
            delay(TIMEOUT_MS)
            _unlocked.value = false
        }
    }

    companion object {
        const val TIMEOUT_MS = 10 * 60 * 1000L
        const val MAX_FAILURES = 5
        const val LOCKOUT_MS = 30_000L
    }
}
