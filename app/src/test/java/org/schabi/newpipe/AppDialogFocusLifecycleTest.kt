package org.schabi.newpipe

import android.app.Activity
import android.app.Dialog
import android.view.Window
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.eq
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`

class AppDialogFocusLifecycleTest {

    @Test
    fun `registers recursive fragment callbacks for FragmentActivity and attaches dialog observer`() {
        val observedDialogs = mutableListOf<Dialog>()
        val activityCallbacks = App.createDialogFocusActivityLifecycleCallbacks { dialog ->
            observedDialogs.add(dialog)
        }

        val activity = mock(FragmentActivity::class.java)
        val fragmentManager = mock(FragmentManager::class.java)
        `when`(activity.supportFragmentManager).thenReturn(fragmentManager)

        activityCallbacks.onActivityCreated(activity, null)

        val callbackCaptor = ArgumentCaptor.forClass(
            FragmentManager.FragmentLifecycleCallbacks::class.java
        )
        verify(fragmentManager).registerFragmentLifecycleCallbacks(
            callbackCaptor.capture(),
            eq(true)
        )
        val fragmentCallbacks = callbackCaptor.value

        // Non-DialogFragment is ignored
        fragmentCallbacks.onFragmentStarted(fragmentManager, mock(Fragment::class.java))

        // DialogFragment with null dialog is ignored
        val noDialogFragment = mock(DialogFragment::class.java)
        `when`(noDialogFragment.dialog).thenReturn(null)
        fragmentCallbacks.onFragmentStarted(fragmentManager, noDialogFragment)

        // DialogFragment with null window is ignored
        val noWindowDialog = mock(Dialog::class.java)
        `when`(noWindowDialog.window).thenReturn(null)
        val noWindowFragment = mock(DialogFragment::class.java)
        `when`(noWindowFragment.dialog).thenReturn(noWindowDialog)
        fragmentCallbacks.onFragmentStarted(fragmentManager, noWindowFragment)

        // DialogFragment with non-null dialog and window invokes observer
        val validWindow = mock(Window::class.java)
        val validDialog = mock(Dialog::class.java)
        `when`(validDialog.window).thenReturn(validWindow)
        val validDialogFragment = mock(DialogFragment::class.java)
        `when`(validDialogFragment.dialog).thenReturn(validDialog)
        fragmentCallbacks.onFragmentStarted(fragmentManager, validDialogFragment)

        assertEquals(listOf(validDialog), observedDialogs)

        // Unregisters on destroy
        activityCallbacks.onActivityDestroyed(activity)
        verify(fragmentManager).unregisterFragmentLifecycleCallbacks(fragmentCallbacks)
    }

    @Test
    fun `ignores non-FragmentActivity instances`() {
        val activityCallbacks = App.createDialogFocusActivityLifecycleCallbacks {}
        val plainActivity = mock(Activity::class.java)

        activityCallbacks.onActivityCreated(plainActivity, null)
        activityCallbacks.onActivityDestroyed(plainActivity)

        verifyNoInteractions(plainActivity)
    }
}
