package com.jang.adshield

import android.app.Application
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ListView
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class AppExclusionsActivityTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Before fun prepare() {
        AppExclusions.set(context, emptySet())
        ShieldState.active = false
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        for ((pkg, label) in listOf("example.alpha" to "Alpha Game", "example.beta" to "Beta Game", context.packageName to "AdShield")) {
            val info = ResolveInfo().apply {
                nonLocalizedLabel = label
                activityInfo = ActivityInfo().apply {
                    packageName = pkg; name = "$pkg.MainActivity"; enabled = true; exported = true
                    applicationInfo = ApplicationInfo().apply { packageName = pkg; enabled = true }
                }
            }
            shadowOf(context.packageManager).addResolveInfoForIntent(launcher, info)
        }
    }

    private fun open(): AppExclusionsActivity {
        val activity = Robolectric.buildActivity(AppExclusionsActivity::class.java).setup().visible().get()
        val deadline = System.nanoTime() + 5_000_000_000L
        while (!activity.findViewById<Button>(R.id.exclusions_apply).isEnabled && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue("Launcher app loading must finish", activity.findViewById<Button>(R.id.exclusions_apply).isEnabled)
        return activity
    }

    private fun row(activity: AppExclusionsActivity, position: Int): View {
        val list = activity.findViewById<ListView>(R.id.exclusions_list)
        return list.adapter.getView(position, null, list)
    }

    @Test fun rowAndCheckboxBothToggleSelectionAndApplySaves() {
        val activity = open()
        assertEquals(2, activity.findViewById<ListView>(R.id.exclusions_list).adapter.count)
        val row = row(activity, 0)
        val check = row.findViewById<CheckBox>(R.id.exclusions_row_check)
        row.performClick()
        assertTrue(check.isChecked)
        check.performClick()
        assertFalse(check.isChecked)
        check.performClick()
        assertTrue(AppExclusions.get(context).isEmpty())
        activity.findViewById<Button>(R.id.exclusions_apply).performClick()
        assertEquals(setOf("example.alpha"), AppExclusions.get(context))
    }

    @Test fun searchAndSelectedFilterPreserveHiddenSelections() {
        val activity = open()
        row(activity, 0).performClick()
        val search = activity.findViewById<EditText>(R.id.exclusions_search)
        search.setText("example.beta")
        assertEquals(1, activity.findViewById<ListView>(R.id.exclusions_list).adapter.count)
        row(activity, 0).performClick()
        search.setText("")
        activity.findViewById<CheckBox>(R.id.exclusions_selected_only).performClick()
        assertEquals(2, activity.findViewById<ListView>(R.id.exclusions_list).adapter.count)
        row(activity, 0).findViewById<CheckBox>(R.id.exclusions_row_check).performClick()
        assertEquals(1, activity.findViewById<ListView>(R.id.exclusions_list).adapter.count)
        activity.findViewById<Button>(R.id.exclusions_apply).performClick()
        assertEquals(setOf("example.beta"), AppExclusions.get(context))
    }

    @Test fun cancelDiscardsEditsAndMissingSavedAppCanBeRemoved() {
        AppExclusions.set(context, setOf("missing.game"))
        val activity = open()
        activity.findViewById<EditText>(R.id.exclusions_search).setText("missing.game")
        assertEquals(1, activity.findViewById<ListView>(R.id.exclusions_list).adapter.count)
        val check = row(activity, 0).findViewById<CheckBox>(R.id.exclusions_row_check)
        assertTrue(check.isChecked)
        check.performClick()
        activity.findViewById<Button>(R.id.exclusions_cancel).performClick()
        assertEquals(setOf("missing.game"), AppExclusions.get(context))
        val next = open()
        next.findViewById<Button>(R.id.exclusions_clear).performClick()
        next.findViewById<Button>(R.id.exclusions_apply).performClick()
        assertTrue(AppExclusions.get(context).isEmpty())
    }

    @Test fun smallScreenLeavesVisibleSpaceForAppRows() {
        val activity = open()
        val root = activity.findViewById<View>(R.id.exclusions_root)
        val density = activity.resources.displayMetrics.density
        root.measure(View.MeasureSpec.makeMeasureSpec((360 * density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((450 * density).toInt(), View.MeasureSpec.EXACTLY))
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        assertTrue("App list must remain visible on a short viewport", activity.findViewById<ListView>(R.id.exclusions_list).height > 60 * density)
        assertFalse(activity.findViewById<EditText>(R.id.exclusions_search).hasFocus())
        val list = activity.findViewById<ListView>(R.id.exclusions_list)
        val first = list.getChildAt(0)
        assertNotNull("At least one app row must be laid out", first)
        val x = 20 * density
        val y = (first.top + first.bottom) / 2f
        val now = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(now, now + action * 20L, action, x, y, 0)
            list.dispatchTouchEvent(event)
            event.recycle()
        }
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200))
        assertTrue("Touching the app name must select its checkbox", first.findViewById<CheckBox>(R.id.exclusions_row_check).isChecked)
        activity.findViewById<Button>(R.id.exclusions_apply).performClick()
        assertEquals(setOf("example.alpha"), AppExclusions.get(context))
    }
}
