package app.northstar.map

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.view.View
import app.northstar.core.overlay.NightLook
import org.mapsforge.map.android.view.MapView

/**
 * Color filters of the map and the small overview map: night = inverted brightness with hue kept (roads/tracks keep
 * their colors), slightly dimmed; high contrast = stronger contrast and saturation against glare (like DMD2 "High Contrast").
 */
internal fun MapView.applyMapLook(night: Boolean, highContrast: Boolean) {
    if (!night && !highContrast) {
        setLayerType(View.LAYER_TYPE_NONE, null)
        return
    }
    val m = ColorMatrix()
    if (night) {
        m.set(NightLook.matrix())
    } else {
        val c = 1.25f; val t = (1 - c) * 128
        m.set(floatArrayOf(c, 0f, 0f, 0f, t, 0f, c, 0f, 0f, t, 0f, 0f, c, 0f, t, 0f, 0f, 0f, 1f, 0f))
        m.postConcat(ColorMatrix().apply { setSaturation(1.15f) })
    }
    setLayerType(View.LAYER_TYPE_HARDWARE, Paint().apply { colorFilter = ColorMatrixColorFilter(m) })
}
