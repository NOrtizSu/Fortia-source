package com.enjoyyourtime.globalfitness.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until

/**
 * The app's journeys as a user walks them, shared by the profile generator and the start-up benchmark.
 * Elements are found by the text and content descriptions the app shows in English, the language of a
 * fresh emulator or test device (docs/play-release.md). Nothing here needs an account, a scale, Health
 * Connect data, the camera or any permission: every optional dialog is declined or closed. A screen that
 * is not reached fails the test, so a broken journey never yields a poorer profile silently.
 */
const val PACKAGE_NAME = "com.enjoyyourtime.globalfitness"

private const val TIMEOUT_MS = 10_000L

/**
 * Before any measured or collected start: opens the app once and, on a fresh install, goes through the
 * first run (account choice, profile, permissions page) and the dialogs that follow it (ad consent, Spotify
 * covers), then stops the app. The starts that follow open directly on Hoy, as they do for a user.
 */
fun completeFirstRun() {
    val d = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    d.executeShellCommand("am start -W -n $PACKAGE_NAME/.MainActivity")
    val skip = By.text("Continue without an account")
    d.wait(Until.hasObject(By.pkg(PACKAGE_NAME).depth(0)), TIMEOUT_MS)
    // Either the first run's welcome page or, on a device where it is done, the sections.
    val either = By.text(java.util.regex.Pattern.compile("Continue without an account|Profile"))
    for (attempt in 1..10) {
        d.dismissInterruptions()
        if (d.wait(Until.hasObject(either), 2_000)) break
    }
    if (d.hasObject(skip)) d.passFirstRunPages()
    d.dismissInterruptions(waitMs = 5_000)
    check(d.waitForSectionBar()) { "First run: the sections never appeared" }
    d.executeShellCommand("am force-stop $PACKAGE_NAME")
}

/** Cold start to Hoy (the first run is already done: [completeFirstRun]). */
fun MacrobenchmarkScope.startToToday() {
    pressHome()
    startActivityAndWait()
    check(!device.hasObject(By.text("Continue without an account"))) { "The first run was not completed before the start" }
    check(device.waitForSectionBar()) { "Start: the bottom bar never appeared" }
}

/** The welcome page's "Continue without an account", a profile, the permission page (nothing granted), "Get started". */
private fun UiDevice.passFirstRunPages() {
    waitFor(By.text("Continue without an account")).click()
    waitFor(By.text("Choose date")).click()
    waitFor(By.text("OK")).click()
    check(wait(Until.gone(By.text("OK")), TIMEOUT_MS)) { "First run: the date picker did not close" }
    // The units follow the device's region; metric so that one height field is enough.
    waitFor(By.desc("Kilograms and centimetres")).click()
    waitFor(By.text("Height"))
    val fields = findObjects(By.clazz("android.widget.EditText")).sortedBy { it.visibleBounds.top }
    check(fields.size >= 2) { "First run: the profile form has ${fields.size} text fields" }
    fields[0].text = "Test"
    fields[1].text = "175"
    waitFor(By.text("Continue")).click()
    waitFor(By.text("Permissions"))
    waitFor(By.text("Continue")).click()
    waitFor(By.text("Get started")).click()
    waitForIdle()
}

/** Hoy, Comida, Entreno, Progreso and Perfil with their main pages, from Hoy. */
fun MacrobenchmarkScope.mainJourneys() {
    val d = device
    d.scrollMainList("Today")

    d.openSection("Food")
    d.scrollMainList("Food")
    d.addFoodSearchAndOpenOne()

    d.openSection("Training")
    d.scrollMainList("Training")
    d.openAndLeave(By.desc("Exercises and machines"), By.text("Exercises and machines"))
    // A fresh install has no workouts: the history shows its empty card, with nothing to scroll.
    d.openAndLeave(By.desc("History"), By.text("No workouts yet"), scroll = false)

    d.openSection("Today")
    d.openSection("Progress")
    // A fresh install has no workouts: Progreso opens on the muscles' empty card, with nothing to scroll.
    d.waitFor(By.text("Your muscles' progress shows here"))
    d.openSection("Profile")
    d.scrollMainList("Profile")
}

/** The add-food sheet (Comida's floating button, "Add food"), a short search, and the first food's page (not saved). */
private fun UiDevice.addFoodSearchAndOpenOne() {
    waitFor(By.desc("Add food")).click()
    waitFor(By.text("Search for a food")).click()
    waitFor(By.clazz("android.widget.EditText")).text = "chicken"
    waitFor(By.textContains("kcal per 100 g"))
    waitForIdle()
    checkNotNull(findObjects(By.textContains("kcal per 100 g")).minByOrNull { it.visibleBounds.top }) {
        "Food search: no results for \"chicken\""
    }.click()
    waitFor(By.text("Confirm"))
    scrollMainList("the food page")
    backToSections()
}

private fun UiDevice.waitFor(selector: BySelector): UiObject2 =
    checkNotNull(wait(Until.findObject(selector), TIMEOUT_MS)) { "Not found: $selector" }

/** The bottom bar's label (lowest on screen: the page title may say the same). */
private fun UiDevice.sectionTab(label: String): UiObject2? =
    findObjects(By.text(label)).maxByOrNull { it.visibleBounds.top }

/**
 * The bottom bar's [label], once what covers it is closed. Back is pressed only while the bar is missing
 * (a full-screen ad still counting down, a page left open), never on a section, where it would leave the app.
 */
private fun UiDevice.waitForSectionTab(label: String): UiObject2 {
    repeat(8) {
        dismissInterruptions()
        sectionTab(label)?.let { return it }
        if (!wait(Until.hasObject(By.text(label)), 2_000)) {
            if (currentPackageName != PACKAGE_NAME) {
                // Left the app (an ad's link): bring it back where it was.
                executeShellCommand("am start -n $PACKAGE_NAME/.MainActivity")
                wait(Until.hasObject(By.pkg(PACKAGE_NAME).depth(0)), TIMEOUT_MS)
            } else {
                pressBack()
            }
            waitForIdle()
        }
    }
    // What covered the bar, in the test's log.
    dumpWindowHierarchy(System.out)
    error("No section $label")
}

private fun UiDevice.waitForSectionBar(): Boolean {
    repeat(10) {
        dismissInterruptions()
        if (wait(Until.hasObject(By.text("Profile")), 2_000) && sectionTab("Training") != null) return true
    }
    return false
}

private fun UiDevice.openSection(label: String) {
    for (attempt in 1..3) {
        try {
            waitForSectionTab(label).click()
            break
        } catch (e: StaleObjectException) {
            if (attempt == 3) throw e
        }
    }
    waitForIdle()
    // An interstitial ad may follow a change of section.
    dismissInterruptions(waitMs = 2_000)
}

/** Opens a page with [button], checks it is there ([page]), scrolls it if asked and comes back to the sections. */
private fun UiDevice.openAndLeave(button: BySelector, page: BySelector, scroll: Boolean = true) {
    waitFor(button).click()
    waitFor(page)
    waitForIdle()
    if (scroll) scrollMainList(page.toString())
    backToSections()
}

/** Back (closing the keyboard first if it is open) until the bottom bar is there again. */
private fun UiDevice.backToSections() {
    repeat(4) {
        dismissInterruptions()
        if (sectionTab("Training") != null && sectionTab("Profile") != null) return
        pressBack()
        waitForIdle()
    }
    dumpWindowHierarchy(System.out)
    error("Back did not lead to the sections")
}

/** Flings the page's largest scrollable list down and back up (found again if the page redraws it meanwhile). */
private fun UiDevice.scrollMainList(screen: String) {
    for (direction in listOf(Direction.DOWN, Direction.UP)) {
        waitForIdle()
        for (attempt in 1..3) {
            try {
                val list = checkNotNull(findObjects(By.scrollable(true)).maxByOrNull { it.visibleBounds.height() * it.visibleBounds.width() }) {
                    "No scrollable list on $screen"
                }
                list.setGestureMargin(displayWidth / 5)
                list.fling(direction)
                break
            } catch (e: StaleObjectException) {
                if (attempt == 3) throw e
                waitForIdle()
            }
        }
    }
    waitForIdle()
}

/**
 * Closes what may cover the app on a test device: the ad consent form (declined), the Spotify covers
 * question ("Not now"), an interstitial test ad, the system's full-screen hint ("Got it") and permission
 * dialogs (denied).
 */
private fun UiDevice.dismissInterruptions(waitMs: Long = 0) {
    if (waitMs > 0) wait(Until.hasObject(INTERRUPTIONS), waitMs)
    repeat(6) {
        val target = findObject(By.text("Do not consent"))
            ?: findObject(By.text("Not now"))
            ?: findObject(By.text("Got it"))
            ?: findObject(By.res("com.android.systemui:id/ok"))
            ?: findObject(By.res("com.android.permissioncontroller:id/permission_deny_button"))
            ?: findObject(By.clazz("android.widget.Button").text("Close"))
            ?: findObject(By.desc("Interstitial close button"))
            ?: return
        try {
            target.click()
        } catch (_: StaleObjectException) {
            // Gone by itself meanwhile: look again.
        }
        waitForIdle()
        wait(Until.hasObject(INTERRUPTIONS), 1_000)
    }
}

private val INTERRUPTIONS: BySelector = By.text(java.util.regex.Pattern.compile("Do not consent|Not now|Close|Got it"))
