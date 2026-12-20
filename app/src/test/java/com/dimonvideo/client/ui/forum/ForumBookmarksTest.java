/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.forum;

import android.net.Uri;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.RecyclerView;

import com.android.volley.Request;
import com.dimonvideo.client.MainActivity;
import com.dimonvideo.client.R;
import com.dimonvideo.client.databinding.ActivityMainBinding;
import com.dimonvideo.client.databinding.FragmentHomeBinding;
import com.dimonvideo.client.util.AppController;
import com.dimonvideo.client.util.BookmarkChange;

import org.json.JSONArray;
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
import org.robolectric.util.ReflectionHelpers;

import static org.junit.Assert.assertEquals;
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
        app.getSharedPreferences().edit().clear().putString("dvc_login", "Я 1").commit();
        activity = Robolectric.buildActivity(AppCompatActivity.class);
        activity.get().setTheme(R.style.AppTheme);
        activity.setup();
        MainActivity.binding = ActivityMainBinding.inflate(activity.get().getLayoutInflater());
    }

    @After public void close() {
        activity.pause().stop().destroy();
        MainActivity.binding = null;
    }

    @Test public void topicsUseTidAndRepliesUsePid() throws Exception {
        for (String section : new String[]{"forum", "posts"}) {
            ForumFragmentTopics page = ForumFragmentTopics.bookmarks(section);
            activity.get().getSupportFragmentManager().beginTransaction()
                    .replace(android.R.id.content, page).commitNow();
            Uri uri = Uri.parse(app.request.getUrl());
            assertEquals("forum".equals(section) ? "5" : "7", uri.getQueryParameter("op"));
            assertEquals("Я 1", uri.getQueryParameter("login_name"));
            assertEquals("1", uri.getQueryParameter("fav"));
            RecyclerView list = FragmentHomeBinding.bind(page.requireView()).recyclerView;
            JSONObject item = new JSONObject().put("lid", 12).put("topic_id", 112)
                    .put("newtopic", 0).put("min", 0).put("image", "/test.jpg").put("rating", 3)
                    .put("last_poster_name", "Автор").put("title", "Тема").put("text", "Ответ")
                    .put("user", "Имя").put("category", "Форум").put("date", "Сегодня")
                    .put("state", "open").put("pinned", 0).put("time", 1).put("views", 5);
            JSONArray response = new JSONArray().put(new JSONObject(item.toString()))
                    .put(item.put("fav", 1));
            ReflectionHelpers.callInstanceMethod(app.request, "deliverResponse",
                    ReflectionHelpers.ClassParameter.from(Object.class, response));
            assertEquals(1, list.getAdapter().getItemCount());
            page.onBookmarkChanged(new BookmarkChange("Я 1", section, 112, false));
            assertEquals(1, list.getAdapter().getItemCount());
            page.onBookmarkChanged(new BookmarkChange("Я 1", section, 12, false));
            assertEquals(0, list.getAdapter().getItemCount());
            assertTrue(app.request.getUrl().contains("min=1"));
        }
    }
}
