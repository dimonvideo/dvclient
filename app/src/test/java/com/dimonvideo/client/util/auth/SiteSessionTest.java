/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.util.auth;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import com.android.volley.AuthFailureError;
import com.android.volley.Header;
import com.android.volley.NetworkResponse;
import com.android.volley.Request;
import com.android.volley.VolleyError;
import com.android.volley.toolbox.JsonArrayRequest;
import com.dimonvideo.client.Config;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.util.ReflectionHelpers;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 28, application = Application.class)
public class SiteSessionTest {
    private static final String BOOKS = Config.UPLOADER_URL + "1&c=limit,10,hbooks";
    private static final String SUCCESS = "{\"state\":1,\"user_id\":7}";
    private static final String USER = "dvs_user_id=7; Path=/; Secure";
    private static final String PASSWORD = "dvs_password=issued; Domain=.dimonvideo.ru; Path=/; HttpOnly";
    private final List<Request<?>> sent = new ArrayList<>();
    private final List<VolleyError> failures = new ArrayList<>();
    private SharedPreferences prefs;
    private SiteSession session;

    @Before
    public void setUp() {
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences("site", Context.MODE_PRIVATE);
        prefs.edit().clear().putInt("auth_state", 1).putInt("user_id", 7)
                .putString("dvc_login", "reader").putString("dvc_password", "sample_pass").commit();
        session = new SiteSession(prefs, sent::add);
    }

    private SiteSession.MemberRead read(String url) {
        SiteSession.MemberRead read = (SiteSession.MemberRead) session.read(url, ignored -> {}, failures::add);
        session.enqueue(read);
        return read;
    }

    private NetworkResponse response(String body, String... values) {
        List<Header> headers = new ArrayList<>();
        for (String value : values) headers.add(new Header("Set-Cookie", value));
        return new NetworkResponse(200, body.getBytes(StandardCharsets.UTF_8), false, 0, headers);
    }

    /** Exercise Volley's actual ordered header parsing, including repeated cookie names. */
    private void reply(String body, String... values) {
        LoginService.LoginRequest login = (LoginService.LoginRequest) sent.get(sent.size() - 1);
        String parsed = login.parseNetworkResponse(response(body, values)).result;
        ReflectionHelpers.callInstanceMethod(login, "deliverResponse",
                ReflectionHelpers.ClassParameter.from(String.class, parsed));
    }

    @Test
    public void loginReusesOnlyVerifiedSiteCookiesForReads() throws Exception {
        prefs.edit().clear().commit();
        new LoginService(prefs, sent::add, session).verify("reader", "sample_pass", new LoginService.Callback() {
            @Override public void onSuccess(LoginService.Profile profile) { assertEquals(7, profile.userId); }
            @Override public void onError(LoginService.Failure failure) { fail(failure.name()); }
        });
        reply(SUCCESS, "dvs_user_id=; Max-Age=0", "dvs_password=; Max-Age=0",
                "unrelated=other", USER, PASSWORD);
        SiteSession.MemberRead books = read(BOOKS);
        assertEquals(2, sent.size());
        assertEquals(Request.Method.POST, sent.get(0).getMethod());
        assertTrue(sent.get(0).getHeaders().get("Cache-Control").contains("no-store"));
        assertSame(books, sent.get(1));
        assertEquals(Request.Method.POST, books.getMethod());
        assertEquals(Config.WRITE_URL + "/apps/dvclient.php?op=1&razdel=uploader&min=1&c=limit,10,hbooks",
                books.getUrl());
        assertEquals("dvs_user_id=7; dvs_password=issued", books.getHeaders().get("Cookie"));
        assertTrue(books.getHeaders().get("Cache-Control").contains("no-store"));
        assertFalse(books.shouldCache());
        assertFalse(prefs.getAll().containsValue("issued"));
        assertFalse(books.toString().contains("issued"));
        assertTrue(failures.isEmpty());
    }

    @Test
    public void coldStartSharesOneVerificationAcrossReadsAndSkipsCancelledRequests() throws Exception {
        SiteSession.MemberRead cancelled = read(BOOKS);
        cancelled.cancel();
        String[] links = {Config.FORUM_FEED_URL + "1&fav=1&login_name=reader",
                Config.FORUM_POSTS_URL + "1&fav=1&login_name=reader",
                Config.READ_URL + "/dvclient.php?op=1&fav=1&razdel=uploader&lid=71&login_name=reader",
                Config.BOOKS_URL + "1&fav=1&login_name=reader", Config.UPLOADER_URL + "1&where=9", Config.UPLOADER_SEARCH_URL + "2&story=test",
                Config.NEW_FILES_URL + "1", Config.SINGLE_FILE_URL + "uploader&lid=21",
                Config.COMMENTS_READS_URL + "uploader&lid=21&min=1", Config.COMMENTS_NEW_READS_URL + "new&min=1&lid=0"};
        for (String url : links) read(url);
        assertEquals(1, sent.size());
        assertTrue(sent.get(0).getUrl().startsWith(Config.CHECK_AUTH_URL + "&"));
        assertFalse(sent.get(0).shouldCache());
        reply(SUCCESS, USER, PASSWORD);
        assertEquals(links.length + 1, sent.size());
        for (int i = 0; i < links.length; i++) {
            Request<?> read = sent.get(i + 1);
            assertEquals(Config.WRITE_URL + "/apps/dvclient.php" + links[i].substring(links[i].indexOf('?')), read.getUrl());
            assertEquals("dvs_user_id=7; dvs_password=issued", read.getHeaders().get("Cookie"));
        }
        assertTrue(failures.isEmpty());
    }

    @Test
    public void guestAndOtherOriginsNeverGetCredentials() throws Exception {
        for (String url : new String[]{Config.VUPLOADER_URL + "1", Config.NEWS_URL + "1",
                Config.FORUM_FEED_URL + "1", Config.FORUM_POSTS_URL + "2&id=55",
                Config.COMMENTS_READS_URL + "books&lid=3", BOOKS.replace(Config.READ_URL, "https://example.test")}) {
            JsonArrayRequest request = session.read(url, ignored -> {}, failures::add);
            assertEquals(url, request.getUrl());
            assertTrue(request.getHeaders().isEmpty());
        }
        prefs.edit().putInt("auth_state", 0).commit();
        JsonArrayRequest guest = session.read(BOOKS, ignored -> {}, failures::add);
        assertEquals(Request.Method.GET, guest.getMethod());
        assertEquals(BOOKS, guest.getUrl());
        assertTrue(guest.getHeaders().isEmpty());
        assertTrue(sent.isEmpty());
    }

    @Test
    public void badOrMismatchedCredentialsNeverFallBackToGuestData() {
        for (String body : new String[]{"{}", "bad", "{\"state\":2,\"user_id\":7}", "{\"state\":1,\"user_id\":8}"}) {
            read(BOOKS);
            reply(body, USER, PASSWORD);
        }
        for (String[] values : new String[][]{{USER}, {PASSWORD}, {"dvs_user_id=8", PASSWORD},
                {USER, PASSWORD + "; Max-Age=0"}, {USER, "dvs_password=bad; Domain=example.test"},
                {USER, "dvs_password=bad; Path=/other"}, {USER, PASSWORD, "dvs_password=; Max-Age=0"}}) {
            read(BOOKS);
            reply(SUCCESS, values);
        }
        assertEquals(11, failures.size());
        assertEquals(failures.size(), sent.size());
        for (VolleyError failure : failures) assertTrue(failure instanceof AuthFailureError);
    }

    @Test
    public void deletedCookiesOrHttpDenialInvalidateTheSessionBeforeTheNextRetry() {
        SiteSession.MemberRead books = read(BOOKS);
        reply(SUCCESS, USER, PASSWORD);
        assertTrue(books.parseNetworkResponse(response("[]")).isSuccess());
        VolleyError revoked = books.parseNetworkResponse(response("[]", "dvs_user_id=; Max-Age=0")).error;
        assertTrue(revoked instanceof AuthFailureError);
        books.deliverError(revoked);
        SiteSession.MemberRead retry = read(BOOKS);
        assertTrue(sent.get(2) instanceof LoginService.LoginRequest);
        reply(SUCCESS, USER, PASSWORD);
        retry.deliverError(new AuthFailureError());
        read(BOOKS);
        assertTrue(sent.get(4) instanceof LoginService.LoginRequest);
    }

    @Test
    public void accountChangesCancelPendingAndInFlightReadsEvenWhenTheIdIsRestored() {
        SiteSession.MemberRead original = read(BOOKS);
        prefs.edit().putInt("user_id", 8).commit();
        assertTrue(original.isCanceled());
        assertTrue(sent.get(0).isCanceled());
        prefs.edit().putInt("user_id", 7).commit();
        assertTrue(original.isCanceled());
        SiteSession.MemberRead current = read(BOOKS);
        reply(SUCCESS, USER, PASSWORD);
        assertEquals(3, sent.size());
        assertSame(current, sent.get(2));
        prefs.edit().putString("dvc_password", "changed").commit();
        assertTrue(current.isCanceled());
        assertThrows(AuthFailureError.class, current::getHeaders);
        read(BOOKS);
        assertTrue(sent.get(3) instanceof LoginService.LoginRequest);
    }
}
