package com.github.handewo.neon

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Owns coroutines that must outlive an activity, such as persisting the last
 * editor state when the editor is being destroyed.
 */
class NeonApplication : Application() {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}
