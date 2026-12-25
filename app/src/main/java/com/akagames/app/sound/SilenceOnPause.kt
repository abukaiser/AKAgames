package com.akagames.app.sound

import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/**
 * Lets go of a running engine sound the moment the app stops being in front. The sound plays on a
 * thread of its own, and when the screen is turned off the app may never draw the frame that would
 * have told it to stop, so it can't wait for one.
 */
@Composable
fun SilenceOnPause(silence: () -> Unit) = LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { silence() }
