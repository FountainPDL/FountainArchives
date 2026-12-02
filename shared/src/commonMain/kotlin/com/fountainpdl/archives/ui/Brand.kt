package com.fountainpdl.archives.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import com.fountainpdl.archives.resources.Res
import com.fountainpdl.archives.resources.fountain_icon
import com.fountainpdl.archives.resources.fountain_logo
import org.jetbrains.compose.resources.painterResource

/** The logo without a background, for use inside the app. */
@Composable
fun brandPainter(): Painter = painterResource(Res.drawable.fountain_logo)

/** The app icon artwork with its background, for window and taskbar icons. */
@Composable
fun appIconPainter(): Painter = painterResource(Res.drawable.fountain_icon)
