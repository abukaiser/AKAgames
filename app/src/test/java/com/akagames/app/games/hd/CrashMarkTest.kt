package com.akagames.app.games.hd

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** When a phone stops trying 3D: only after 3D itself closed the app, and only until the next version. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class CrashMarkTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun aStartThatFinishedOrWasGivenUpIsNoCrash() {
        assertFalse(Filament3D.crashedBefore(context, 1))
        Filament3D.starting(context)
        Filament3D.started(context)
        assertFalse(Filament3D.crashedBefore(context, 1))
    }

    @Test fun aCrashTurns3DOffUntilTheAppIsUpdated() {
        Filament3D.starting(context)
        assertTrue(Filament3D.crashedBefore(context, 1))
        assertTrue("and stays off", Filament3D.crashedBefore(context, 1))
        assertFalse("a new version tries again", Filament3D.crashedBefore(context, 2))
    }

    @Test fun phonesMarkedByOlderVersionsGetAnotherChance() {
        context.getSharedPreferences("moto3d", Context.MODE_PRIVATE).edit().putBoolean("broken", true).commit()
        assertFalse(Filament3D.crashedBefore(context, 98))
    }
}
