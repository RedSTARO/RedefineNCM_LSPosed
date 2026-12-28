package com.redstar.redefinencm

import android.os.Bundle
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.redstar.settings.request
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Opt-in device QA. Use the same settings provider as the app, never edit the host sandbox.
 * Requires a running, idle host. Tests only settings delivery, not the feature's UI effect. */
class FeatureRoundTripTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext
    private val args = InstrumentationRegistry.getArguments()
    private val snapshot = SettingsSnapshot(app)

    private fun current() = request(app, app.packageName).rows.associateBy { it.key }

    private fun change(key: String, value: String) {
        val rows = request(app, app.packageName, key, value).rows
        assertEquals(value, rows.single { it.key == key }.value)
        val revision = snapshot.revision
        val end = SystemClock.elapsedRealtime() + 4_000
        while (snapshot.received != revision && SystemClock.elapsedRealtime() < end) SystemClock.sleep(50)
        runner.sendStatus(0, Bundle().apply {
            putString("stream", "QA $key=$value revision=$revision ack=${snapshot.received}\n")
        })
        assertEquals("No host acknowledgement for $key", revision, snapshot.received)
    }

    @Test fun individualSwitchesAndHostAcknowledgements() {
        assumeTrue(args.getString("verifySwitches") == "yes")
        assumeTrue("Show all switches before running this test", !snapshot.disabledOnly)
        val initial = current()
        val choices = slimChoices.map { it.id }
        val details = initial.keys.filter { it.matches(Regex("(home|mine|drawer|web|promo|player|search)\\.[a-zA-Z0-9_.-]+")) }
        val keys = choices + Options().values().keys + details
        assertEquals(60, choices.size)
        for (key in keys) {
            val row = initial.getValue(key)
            if (!row.enabled) {
                runner.sendStatus(0, Bundle().apply { putString("stream", "QA $key disabled by dependency\n") })
                continue
            }
            assertEquals("toggle", row.type)
            val value = row.value.toBooleanStrict()
            try {
                change(key, (!value).toString())
            } finally {
                change(key, row.value)
            }
        }
        val final = current()
        for (key in keys) assertEquals(key, initial.getValue(key).value, final.getValue(key).value)
        // Drain the last acknowledgement before the instrumentation process exits.
        check(app.getSharedPreferences("ncm.sync", 0).edit().commit())
    }
}
