package app.northstar.ui

import java.util.Locale

fun coords(lat: Double, lon: Double) = String.format(Locale.US, "%.5f, %.5f", lat, lon)
