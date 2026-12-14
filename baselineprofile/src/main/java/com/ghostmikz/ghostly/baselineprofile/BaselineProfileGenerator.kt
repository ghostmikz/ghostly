package com.ghostmikz.ghostly.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

const val PACKAGE = "com.ghostmikz.ghostly"

@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() = rule.collect(packageName = PACKAGE, includeInStartupProfile = true) {
        grantPermissions(device)
        pressHome()
        startActivityAndWait()
        device.waitForIdle()
        everyday(device)
    }
}

fun grantPermissions(device: UiDevice) {
    device.executeShellCommand("pm grant $PACKAGE android.permission.READ_MEDIA_AUDIO")
    device.executeShellCommand("pm grant $PACKAGE android.permission.POST_NOTIFICATIONS")
}

/** What people do most: look at Home, scroll the library tabs, open Search, go back Home. */
fun everyday(device: UiDevice) {
    scroll(device)
    if (tab(device, "Library")) {
        for (name in listOf("Songs", "Albums", "Artists", "Songs")) {
            device.findObject(By.text(name))?.click()
            device.waitForIdle()
            scroll(device)
        }
    }
    tab(device, "Search")
    tab(device, "Home")
}

private fun tab(device: UiDevice, label: String): Boolean {
    val item = device.wait(Until.findObject(By.desc(label)), 3_000) ?: return false
    item.click()
    device.waitForIdle()
    return true
}

private fun scroll(device: UiDevice) {
    val x = device.displayWidth / 2
    val top = device.displayHeight * 3 / 10
    val bottom = device.displayHeight * 7 / 10
    device.swipe(x, bottom, x, top, 10)
    device.waitForIdle()
    device.swipe(x, top, x, bottom, 10)
    device.waitForIdle()
}
