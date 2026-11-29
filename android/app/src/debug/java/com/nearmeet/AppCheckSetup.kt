package com.nearmeet

import com.google.firebase.Firebase
import com.google.firebase.appcheck.appCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

/**
 * Debug builds (emulator / Android Studio): the App Check debug provider.
 *
 * On first launch it prints a line to Logcat:
 *   "DebugAppCheckProvider: Enter this debug secret into the allow list in the Firebase Console ..."
 * Add that token in Firebase console > Security > App Check > Apps > ⋮ > Manage debug tokens.
 * Never ship this provider: release builds use Play Integrity (src/release).
 */
object AppCheckSetup {
    fun install() {
        Firebase.appCheck.installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
    }
}
