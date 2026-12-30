package app.northstar.screen

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.northstar.R

/**
 * The picture of the start screen (values/themes.xml) at the same place, as long as there is no map screen yet: the
 * screen would be empty for that moment otherwise. [text] tells what a longer wait is for.
 */
@Composable
internal fun StartPicture(text: String?) = Box(Modifier.fillMaxSize()) {
    Image(painterResource(R.drawable.splash_icon), null, Modifier.align(Alignment.Center))
    if (text != null) Text(text, Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp), fontSize = 20.sp)
}
