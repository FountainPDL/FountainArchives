package com.fountainpdl.archives.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import com.fountainpdl.archives.resources.Res
import com.fountainpdl.archives.resources.fountain_logo
import org.jetbrains.compose.resources.painterResource

@Composable
fun brandPainter(): Painter = painterResource(Res.drawable.fountain_logo)
