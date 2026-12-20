/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.util;

import android.net.Uri;
import android.widget.ImageView;

import com.android.volley.Request;
import com.android.volley.VolleyError;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = BookmarkButtonTest.TestApp.class)
public class BookmarkButtonTest {
    private TestApp app;
    private ImageView star;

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
                .putString("dvc_password", "test").commit();
        star = new ImageView(app);
        ButtonsActions.bindBookmark(star, "books", 12, false);
    }

    private void reply(int state) {
        ReflectionHelpers.callInstanceMethod(app.request, "deliverResponse",
                ReflectionHelpers.ClassParameter.from(String.class, "{\"state\":" + state + "}"));
    }

    @Test public void savedOnSiteCanBeRemovedFromAnOrdinaryCard() throws Exception {
        Uri lookup = Uri.parse(app.request.getUrl());
        assertEquals("12", lookup.getQueryParameter("lid"));
        assertEquals("1", lookup.getQueryParameter("fav"));
        assertEquals("Я 1", lookup.getQueryParameter("login_name"));
        JSONArray rows = new JSONArray().put(new JSONObject().put("lid", 12).put("fav", 1));
        ReflectionHelpers.callInstanceMethod(app.request, "deliverResponse",
                ReflectionHelpers.ClassParameter.from(Object.class, rows));
        assertTrue(star.isSelected());
        star.performClick();
        assertEquals("2", Uri.parse(app.request.getUrl()).getQueryParameter("addfav"));
        reply(1);
        assertFalse(star.isSelected());
    }

    @Test public void onlySuccessfulResponsesToggleTheNextAction() {
        star.performClick();
        Uri add = Uri.parse(app.request.getUrl());
        assertEquals("Я 1", add.getQueryParameter("login_name"));
        assertEquals("books", add.getQueryParameter("razdel"));
        assertEquals("12", add.getQueryParameter("id"));
        assertEquals("1", add.getQueryParameter("addfav"));
        assertFalse(star.isEnabled());
        assertFalse(star.isSelected());
        reply(1);
        assertTrue(star.isEnabled());
        assertTrue(star.isSelected());
        star.performClick();
        assertEquals("2", Uri.parse(app.request.getUrl()).getQueryParameter("addfav"));
        reply(0);
        assertTrue(star.isSelected());
        star.performClick();
        app.request.deliverError(new VolleyError());
        assertTrue(star.isEnabled());
        assertTrue(star.isSelected());
        star.performClick();
        reply(1);
        assertFalse(star.isSelected());
    }

    @Test public void staleReplyAfterAccountSwitchDoesNotChangeTheStar() {
        star.performClick();
        app.getSharedPreferences().edit().putString("dvc_login", "Другой").commit();
        reply(1);
        assertFalse(star.isSelected());
        assertTrue(star.isEnabled());
    }
}
