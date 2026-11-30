package com.nearmeet

import android.app.Application
import com.google.firebase.Firebase
import com.google.firebase.initialize
import com.nearmeet.notifications.NotificationHelper

class NearMeetApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Firebase.initialize(context = this)
        // Firebase AI Logic rejects requests without an App Check token (enforced since Nov 2026).
        AppCheckSetup.install()
        NotificationHelper.createChannels(this)
    }
}
