/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.forum;

import android.net.Uri;
import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.RecyclerView;

import com.android.volley.Request;
import com.dimonvideo.client.MainActivity;
import com.dimonvideo.client.R;
import com.dimonvideo.client.adater.AdapterForum;
import com.dimonvideo.client.databinding.ActivityMainBinding;
import com.dimonvideo.client.databinding.FragmentHomeBinding;
import com.dimonvideo.client.databinding.FragmentTabsBinding;
import com.dimonvideo.client.util.AppController;
import com.dimonvideo.client.util.BookmarkChange;

import org.greenrobot.eventbus.EventBus;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;

import static com.dimonvideo.client.Config.FORUM_FEED_URL;
import static com.dimonvideo.client.Config.TAG_STORY;
import static com.dimonvideo.client.Config.WRITE_URL;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "ru", application = ForumBookmarksTest.TestApp.class)
public class ForumBookmarksTest {
    private ActivityController<AppCompatActivity> activity;
    private TestApp app;

    public static class TestApp extends AppController {
        Request<?> request;

        @Override public void onCreate() {
            ReflectionHelpers.setStaticField(AppController.class, "sInstance", this);
        }

        @Override public <T> void addToRequestQueue(Request<T> request) {
            this.request = request;
        }
    }

    @Before public void setup() {
        app = (TestApp) RuntimeEnvironment.getApplication();
        app.getSharedPreferences().edit().clear().putString("dvc_login", "Я 1")
                .putBoolean("dvc_favor", true).putInt("auth_state", 1).putInt("user_id", 7).commit();
        activity = Robolectric.buildActivity(AppCompatActivity.class);
        activity.get().setTheme(R.style.AppTheme);
        activity.setup();
        MainActivity.binding = ActivityMainBinding.inflate(activity.get().getLayoutInflater());
    }

    @After public void close() {
        activity.pause().stop().destroy();
        EventBus.getDefault().removeAllStickyEvents();
        MainActivity.binding = null;
    }

    @Test public void twoCharacterLoginShowsBookmarkTabsOnlyForMembers() {
        activity.get().setContentView(MainActivity.binding.getRoot());
        app.getSharedPreferences().edit().putString("dvc_login", "Я1").commit();
        assertEquals(4, openForum().tabLayout.getTabCount());
        app.getSharedPreferences().edit().putInt("auth_state", 0).commit();
        assertEquals(2, openForum().tabLayout.getTabCount());
    }

    private FragmentTabsBinding openForum() {
        ForumFragment forum = new ForumFragment();
        activity.get().getSupportFragmentManager().beginTransaction()
                .replace(R.id.nav_host_fragment, forum).commitNow();
        return FragmentTabsBinding.bind(forum.requireView());
    }

    @Test public void topicsUseTidAndRepliesUsePid() throws Exception {
        for (String section : new String[]{"forum", "posts"}) {
            ForumFragmentTopics page = ForumFragmentTopics.bookmarks(section);
            RecyclerView list = open(page);
            Uri uri = Uri.parse(app.request.getUrl());
            assertEquals(Uri.parse(WRITE_URL).getHost(), uri.getHost());
            assertEquals("/apps/dvclient.php", uri.getPath());
            assertEquals("forum".equals(section) ? "5" : "7", uri.getQueryParameter("op"));
            assertEquals("Я 1", uri.getQueryParameter("login_name"));
            assertEquals("1", uri.getQueryParameter("fav"));
            deliver(new JSONArray().put(item()).put(item().put("fav", 1)));
            assertEquals(1, list.getAdapter().getItemCount());
            page.onBookmarkChanged(new BookmarkChange("Я 1", section, 112, false));
            assertEquals(1, list.getAdapter().getItemCount());
            page.onBookmarkChanged(new BookmarkChange("Я 1", section, 12, false));
            assertEquals(0, list.getAdapter().getItemCount());
            assertTrue(app.request.getUrl().contains("min=1"));
        }
    }

    @Test public void switchingAccountsAndSigningOutClearSavedPostsEvenWithRetainedLogin() throws Exception {
        RecyclerView list = open(ForumFragmentTopics.bookmarks(BookmarkChange.POSTS));
        deliver(new JSONArray().put(item().put("fav", 1)));
        assertEquals(1, list.getAdapter().getItemCount());
        app.request = null;
        app.getSharedPreferences().edit().putInt("user_id", 8).commit();
        ShadowLooper.shadowMainLooper().idle();
        assertEquals(0, list.getAdapter().getItemCount());
        deliver(new JSONArray().put(item().put("fav", 1)));
        assertEquals(1, list.getAdapter().getItemCount());

        app.request = null;
        app.getSharedPreferences().edit().putInt("auth_state", 0).commit();
        ShadowLooper.shadowMainLooper().idle();
        assertEquals(0, list.getAdapter().getItemCount());
        assertNull(app.request);
        open(ForumFragmentTopics.bookmarks(BookmarkChange.TOPICS));
        assertNull(app.request);
    }

    @Test public void searchTextDoesNotTurnAPublicRequestIntoABookmarkRead() {
        ForumFragmentTopics page = new ForumFragmentTopics();
        Bundle args = new Bundle();
        args.putString(TAG_STORY, "A&B&fav=1");
        page.setArguments(args);
        open(page);
        assertEquals(FORUM_FEED_URL + "1&story=A%26B%26fav%3D1", app.request.getUrl());
    }

    @Test public void publicTopicOnlyReflectsMatchingBookmarkChanges() throws Exception {
        ForumFragmentTopics page = new ForumFragmentTopics();
        page.setArguments(new Bundle());
        RecyclerView list = open(page);
        assertEquals(FORUM_FEED_URL + "1", app.request.getUrl());
        deliver(new JSONArray().put(item()));
        AdapterForum adapter = (AdapterForum) list.getAdapter();
        AdapterForum.ViewHolder holder = adapter.onCreateViewHolder(list, 0);
        EventBus bus = EventBus.getDefault();
        bus.post(new BookmarkChange("Я 1", "posts", 12, true));
        bus.post(new BookmarkChange("Я 1", "forum", 112, true));
        bus.post(new BookmarkChange("other", "forum", 12, true));
        adapter.onBindViewHolder(holder, 0);
        assertEquals(View.GONE, holder.fav_star.getVisibility());
        bus.post(new BookmarkChange("Я 1", "forum", 12, true));
        adapter.onBindViewHolder(holder, 0);
        assertEquals(View.VISIBLE, holder.fav_star.getVisibility());
        bus.post(new BookmarkChange("Я 1", "forum", 12, false));
        adapter.onBindViewHolder(holder, 0);
        assertEquals(View.GONE, holder.fav_star.getVisibility());
    }

    private RecyclerView open(ForumFragmentTopics page) {
        activity.get().getSupportFragmentManager().beginTransaction()
                .replace(android.R.id.content, page).commitNow();
        return FragmentHomeBinding.bind(page.requireView()).recyclerView;
    }

    private JSONObject item() throws JSONException {
        return new JSONObject().put("lid", 12).put("topic_id", 112)
                .put("newtopic", 0).put("min", 0).put("image", "/test.jpg").put("rating", 3)
                .put("last_poster_name", "Автор").put("title", "Тема").put("text", "Ответ")
                .put("user", "Имя").put("category", "Форум").put("date", "Сегодня")
                .put("state", "open").put("pinned", 0).put("time", 1).put("views", 5);
    }

    private void deliver(JSONArray response) {
        ReflectionHelpers.callInstanceMethod(app.request, "deliverResponse",
                ReflectionHelpers.ClassParameter.from(Object.class, response));
    }
}
