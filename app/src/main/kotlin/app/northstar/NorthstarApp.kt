package app.northstar

import android.app.Application
import app.northstar.settings.applyUnits
import org.mapsforge.map.android.graphics.AndroidGraphicFactory

class NorthstarApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AndroidGraphicFactory.createInstance(this)
        // Kilometers or miles, °C or °F – before anything shows or announces a distance
        app.northstar.settings.Settings(this).applyUnits()
        // Switch on the feature modules that were on (e.g. a recording continues)
        app.northstar.modules.Modules.init(this)
        // Kilometers since the last fill-up for the dashboard's fuel estimate
        app.northstar.fuel.FuelTrip.init(this)
        // Trip 1 / Trip 2 on the dashboard
        app.northstar.fuel.TripMeters.init(this)
        app.northstar.search.Destination.init(this)
        // Navigation to the destination (routes from the routing modules)
        app.northstar.routing.RouteNavigator.init(this)
        // Load the geoid grid (GPS height → sea level) before the first fix needs it
        kotlin.concurrent.thread(name = "geoid") { app.northstar.core.Geoid.heightM(0.0, 0.0) }
    }
}
