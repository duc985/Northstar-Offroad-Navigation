package app.northstar

import android.app.Application
import androidx.test.runner.AndroidJUnitRunner
import app.northstar.settings.SettingsSync

/** The tests start with a fresh app: without this its first question (sync folder) would lie over the screen in every one of them. */
class NorthstarTestRunner : AndroidJUnitRunner() {
    override fun callApplicationOnCreate(app: Application) {
        SettingsSync.setFolderAsked(app)
        super.callApplicationOnCreate(app)
    }
}
