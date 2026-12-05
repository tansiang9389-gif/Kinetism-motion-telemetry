package com.kinetism.app

import org.robolectric.annotation.Config

/** The same demo walkthrough on a dark phone: Match phone shows Black (screenshots end in `-black`). */
@Config(sdk = [36], qualifiers = "w411dp-h891dp-night-xxhdpi")
class DemoWalkthroughBlackTest : DemoWalkthroughTest() {
    override val suffix = "-black"
}
