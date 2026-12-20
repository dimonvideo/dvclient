package com.dimonvideo.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.widget.Toolbar;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.dimonvideo.client.ui.main.MainFragment;
import com.dimonvideo.client.ui.main.MainFragmentContentTest.TestApp;
import com.dimonvideo.client.util.AppController;
import com.dimonvideo.client.util.MessageEvent;
import com.google.android.material.navigation.NavigationView;
import com.google.android.material.tabs.TabLayout;

import org.greenrobot.eventbus.EventBus;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;

import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 35, application = TestApp.class)
public class MainMenuTest {
    private ActivityController<MainActivity> activity;

    @Before
    public void start() {
        AppController app = AppController.getInstance();
        app.getSharedPreferences().edit().clear().putInt("last_version_code", BuildConfig.VERSION_CODE).commit();
        activity = Robolectric.buildActivity(MainActivity.class).setup();
        idle();
    }

    @After
    public void stop() {
        if (activity != null) activity.pause().stop().destroy();
        AppController.getInstance().getExecutor().shutdownNow();
        AppController.getInstance().getDatabase().close();
        EventBus.getDefault().removeAllStickyEvents();
    }

    @Test
    @org.robolectric.annotation.Config(sdk = {27, 30})
    public void oldAndroidReceivesUnreadEventsWithoutRegisteringTheActivity() {
        EventBus bus = EventBus.getDefault();
        assertFalse(bus.isRegistered(activity.get()));
        TextView badge = MainActivity.binding.appBarMain.fabBadge;
        bus.post(new MessageEvent(null, null, null, "3", null, null));
        assertEquals("3", badge.getText().toString());
        assertEquals(View.VISIBLE, badge.getVisibility());

        activity.pause().stop();
        bus.postSticky(new MessageEvent(null, null, null, "0", null, null));
        assertEquals("3", badge.getText().toString());
        activity.restart().resume();
        assertEquals(View.GONE, badge.getVisibility());
        assertEquals("0", badge.getText().toString());
    }

    @Test
    public void drawerAfterRefreshAndRecreationChangesVisibleScreen() {
        select(R.id.nav_uploader);
        Fragment original = assertVisibleSection("2");
        assertTrue(toolbar().getMenu().performIdentifierAction(R.id.action_refresh, 0));
        idle();
        assertNotSame(original, assertVisibleSection("2"));
        activity.recreate();
        idle();
        assertVisibleSection("2");
        select(R.id.nav_news);
        assertVisibleSection("4");
    }

    @Test
    public void drawerAfterSearchAndReturnFromBackgroundChangesVisibleScreen() {
        select(R.id.nav_gallery);
        search();
        activity.pause().stop().restart().resume();
        idle();
        select(R.id.nav_uploader);
        assertVisibleSection("2");
        select(R.id.nav_gallery);
        assertTrue(assertVisibleSection("1") instanceof MainFragment);
    }

    @Test
    public void unreadCountCannotChangeSearchSection() {
        select(R.id.nav_gallery);
        EventBus.getDefault().post(new MessageEvent(null, null, null, "2", null, null));
        search();
        Fragment results = assertVisibleSection("1");
        assertEquals("test", results.requireArguments().getString(Config.TAG_STORY));
        activity.recreate();
        idle();
        assertEquals("test", assertVisibleSection("1").requireArguments().getString(Config.TAG_STORY));
        assertTrue(activity.get().onSupportNavigateUp());
        idle();
        assertTrue(assertVisibleSection("1") instanceof MainFragment);
        assertTrue(activity.get().onSupportNavigateUp());
        shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS);
        MainActivity.binding.drawerLayout.computeScroll();
        assertTrue(MainActivity.binding.drawerLayout.isDrawerVisible(MainActivity.binding.navView));
    }

    @Test
    public void openingAnotherSectionRestoresSearchHiddenByThePreviousTab() {
        select(R.id.nav_gallery);
        TabLayout tabs = activity.get().findViewById(R.id.tabLayout);
        tabs.getTabAt(1).select();
        idle();
        assertFalse(searchShown());
        activity.pause().stop().restart().resume();
        idle();
        select(R.id.nav_uploader);
        assertTrue(searchShown());
    }

    @Test
    public void restoringAddFileBeforeTheToolbarMenuIsInflatedKeepsSearchHidden() {
        NavHostFragment host = (NavHostFragment) activity.get().getSupportFragmentManager()
                .findFragmentById(R.id.nav_host_fragment);
        host.getNavController().navigate(R.id.nav_add);
        idle();
        activity.recreate();
        idle();
        assertVisibleSection("0");
        assertFalse(searchShown());
        select(R.id.nav_gallery);
        assertTrue(searchShown());
    }

    private boolean searchShown() {
        return toolbar().getMenu().findItem(R.id.action_search).getActionView().isShown();
    }

    @Test
    public void forumTabReselectionKeepsDrawerWorking() {
        select(R.id.nav_forum);
        TabLayout tabs = activity.get().findViewById(R.id.tabLayout);
        tabs.getTabAt(0).select();
        idle();
        select(R.id.nav_home);
        assertVisibleSection("10");
    }

    private Toolbar toolbar() {
        return activity.get().findViewById(R.id.toolbar);
    }

    private void search() {
        EditText text = toolbar().findViewById(R.id.search_src_text);
        text.setText("test");
        text.onEditorAction(EditorInfo.IME_ACTION_SEARCH);
        idle();
    }

    private void select(int item) {
        NavigationView drawer = activity.get().findViewById(R.id.nav_view);
        assertTrue(drawer.getMenu().performIdentifierAction(item, 0));
        idle();
    }

    private Fragment assertVisibleSection(String section) {
        Fragment host = activity.get().getSupportFragmentManager().findFragmentById(R.id.nav_host_fragment);
        assertTrue(host instanceof NavHostFragment);
        assertSame(host, activity.get().getSupportFragmentManager().getPrimaryNavigationFragment());
        Fragment current = host.getChildFragmentManager().getPrimaryNavigationFragment();
        assertNotNull(current);
        assertNotNull(current.getView());
        assertEquals(section, current.requireArguments().getString(Config.TAG_CATEGORY));
        return current;
    }

    private void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }
}
