package app.northstar.ui

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Material's icon button with Northstar's yellow frame for the handlebar remote (Material's own shows no frame). */
@Composable
fun IconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable () -> Unit) =
    androidx.compose.material3.IconButton(onClick = onClick, modifier = modifier.framedOnFocus(CircleShape), enabled = enabled, content = content)
