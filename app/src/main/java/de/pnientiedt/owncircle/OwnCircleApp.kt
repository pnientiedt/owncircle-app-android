package de.pnientiedt.owncircle

import android.app.Application
import de.pnientiedt.owncircle.push.startStoredFirebase

class OwnCircleApp : Application() {
    override fun onCreate() {
        super.onCreate()
        startStoredFirebase(this)
    }
}
