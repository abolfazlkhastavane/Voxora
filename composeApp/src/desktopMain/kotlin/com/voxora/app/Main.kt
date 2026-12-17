package com.voxora.app

import androidx.compose.runtime.remember
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

fun main() = application {
    val platform = remember { DesktopPlatform() }
    Window(
        onCloseRequest = {
            platform.release()
            exitApplication()
        },
        title = "Voxora · Offline Speech-to-Text",
    ) {
        App(platform)
    }
}
