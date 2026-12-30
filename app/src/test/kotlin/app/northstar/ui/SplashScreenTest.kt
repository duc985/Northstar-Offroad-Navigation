package app.northstar.ui

import androidx.compose.ui.graphics.toArgb
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** Resources can't read [NorthstarColors]: another night color there must reach the start screen too. */
class SplashScreenTest {
    private val night = "%06X".format(NorthstarColors.Night.toArgb() and 0xFFFFFF)

    @Test
    fun `the start screen has the background of the app`() {
        val color = Regex("""<color name="splash_background">#FF(\w{6})</color>""").find(File("src/main/res/values/colors.xml").readText())
        assertEquals(night, color?.groupValues?.get(1))
    }

    @Test
    fun `the contour lines fade out into that background`() {
        val stops = Regex("""<item android:offset="[\d.]+" android:color="#\w{2}(\w{6})"""").findAll(File("src/main/res/drawable/splash_icon.xml").readText())
            .map { it.groupValues[1] }.toList()
        assertTrue(stops.isNotEmpty())
        assertEquals(setOf(night), stops.toSet())
    }
}
