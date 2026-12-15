package com.bitdesal.tabala

import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toPainter
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.bitdesal.tabala.di.initTabalaKoin
import javax.imageio.ImageIO

fun main() {
    initTabalaKoin()
    val windowIcon = loadWindowIcon()

    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "Tabala",
            icon = windowIcon,
        ) {
            App()
        }
    }
}

/** Icon for the window and its taskbar entry on Windows and Linux; macOS uses the app bundle icon. */
private fun loadWindowIcon(): Painter? =
    object {}.javaClass.getResource("/window-icon.png")?.let { ImageIO.read(it).toPainter() }
