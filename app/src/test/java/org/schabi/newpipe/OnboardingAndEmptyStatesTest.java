package org.schabi.newpipe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.schabi.newpipe.settings.tabs.Tab;
import org.schabi.newpipe.settings.tabs.TabsJsonHelper;

import java.util.List;

public class OnboardingAndEmptyStatesTest {

    @Test
    public void welcomeDialogShowsOnlyOnFirstRunBeforeDismissal() {
        assertTrue(MainActivity.shouldShowWelcomeDialog(true, false));
        assertFalse(MainActivity.shouldShowWelcomeDialog(true, true));
        assertFalse(MainActivity.shouldShowWelcomeDialog(false, false));
        assertFalse(MainActivity.shouldShowWelcomeDialog(false, true));
    }

    @Test
    public void defaultTabsRemainOfflineFirstWithoutRemoteKiosk() {
        final List<Tab> defaultTabs = TabsJsonHelper.getDefaultTabs();
        assertEquals(4, defaultTabs.size());
        assertEquals(Tab.Type.FEED.getTab(), defaultTabs.get(0));
        assertEquals(Tab.Type.SUBSCRIPTIONS.getTab(), defaultTabs.get(1));
        assertEquals(Tab.Type.BOOKMARKS.getTab(), defaultTabs.get(2));
        assertEquals(Tab.Type.HISTORY.getTab(), defaultTabs.get(3));
    }
}
