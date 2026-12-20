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
import static org.junit.Assert.assertThrows;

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
                .putString("dvc_password", "test-password").putInt("auth_state", 1)
                .putInt("user_id", 7).commit();
        star = new ImageView(app);
        ButtonsActions.bindBookmark(star, "books", 12, false);
    }

    private void reply(int state) {
        ReflectionHelpers.callInstanceMethod(app.request, "deliverResponse",
                ReflectionHelpers.ClassParameter.from(String.class, "{\"state\":" + state + "}"));
    }

    @Test public void savedOnSiteCanBeRemovedFromAnOrdinaryCard() throws Exception {
        Uri lookup = Uri.parse(app.request.getUrl());
        assertEquals("dimonvideo.ru", lookup.getHost());
        assertEquals("/apps/dvclient.php", lookup.getPath());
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

    @Test public void onlySuccessfulResponsesToggleTheNextAction() throws Exception {
        star.performClick();
        assertEquals(Request.Method.POST, app.request.getMethod());
        assertFalse(app.request.shouldCache());
        assertTrue(app.request.getHeaders().get("Cache-Control").contains("no-store"));
        assertFalse(app.request.toString().contains("test-password"));
        assertThrows(VolleyError.class, () -> app.request.getRetryPolicy().retry(new VolleyError()));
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

    @Test public void hiddenBookLookupUsesOwnerSessionAndLogoutCancelsIt() {
        ButtonsActions.bindBookmark(star, "uploader", 77, false);
        Request<?> lookup = app.request;
        Uri uri = Uri.parse(lookup.getUrl());
        assertEquals("dimonvideo.ru", uri.getHost());
        assertEquals("uploader", uri.getQueryParameter("razdel"));
        assertEquals("77", uri.getQueryParameter("lid"));
        app.getSharedPreferences().edit().putInt("auth_state", 0).commit();
        assertTrue(lookup.isCanceled());
        ButtonsActions.bindBookmark(star, "uploader", 77, false);
        star.performClick();
        assertEquals(lookup, app.request);
    }

    @Test public void wrongUserIdInReplyDoesNotChangeTheStar() {
        star.performClick();
        ReflectionHelpers.callInstanceMethod(app.request, "deliverResponse",
                ReflectionHelpers.ClassParameter.from(String.class, "{\"state\":1,\"user_id\":8}"));
        assertFalse(star.isSelected());
        assertTrue(star.isEnabled());
    }

    @Test public void staleReplyAfterAccountSwitchDoesNotChangeTheStar() {
        star.performClick();
        app.getSharedPreferences().edit().putString("dvc_login", "Другой").commit();
        reply(1);
        assertFalse(star.isSelected());
        assertTrue(star.isEnabled());
    }
}
