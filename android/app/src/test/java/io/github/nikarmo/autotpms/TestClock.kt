package io.github.nikarmo.autotpms

import android.os.Looper
import android.os.SystemClock
import io.github.nikarmo.autotpms.data.Repo
import org.robolectric.Shadows.shadowOf
import java.time.Duration

/** Ties the app's clock to Robolectric's, so that simulated minutes pass instantly. */
object TestClock {
    private const val EPOCH = 1_766_650_000_000L

    fun install() {
        Repo.clock = { EPOCH + SystemClock.uptimeMillis() }
    }

    fun advance(seconds: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))
}
