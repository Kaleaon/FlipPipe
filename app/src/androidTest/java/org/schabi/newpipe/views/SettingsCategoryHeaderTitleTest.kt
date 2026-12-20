package org.schabi.newpipe.views

import android.content.Context
import android.view.LayoutInflater
import android.widget.TextView
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.internal.runner.junit4.statement.UiThreadStatement
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.R

@SmallTest
@RunWith(AndroidJUnit4::class)
class SettingsCategoryHeaderTitleTest {

    @Test
    fun inflatedCategoryHeaderTitleExposesHeadingSemanticsAndRemainsNonFocusable() {
        UiThreadStatement.runOnUiThread {
            val base = ApplicationProvider.getApplicationContext<Context>()
            val themedContext = ContextThemeWrapper(base, R.style.LightTheme)
            val titleView = LayoutInflater.from(themedContext)
                .inflate(R.layout.settings_category_header_title, null) as TextView

            assertTrue("Expected HeadingTextView", titleView is HeadingTextView)
            assertFalse("Category header should remain non-focusable for D-pad navigation", titleView.isFocusable)
            assertTrue(
                "ViewCompat.isAccessibilityHeading should be true",
                ViewCompat.isAccessibilityHeading(titleView)
            )

            val nodeInfo = AccessibilityNodeInfoCompat.wrap(titleView.createAccessibilityNodeInfo())
            assertTrue(
                "AccessibilityNodeInfoCompat.isHeading should be true",
                nodeInfo.isHeading
            )
        }
    }
}
