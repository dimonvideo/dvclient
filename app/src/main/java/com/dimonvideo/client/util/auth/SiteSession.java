/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.util.auth;

import android.content.SharedPreferences;
import android.net.Uri;

import androidx.annotation.MainThread;

import com.android.volley.AuthFailureError;
import com.android.volley.Header;
import com.android.volley.NetworkResponse;
import com.android.volley.Request;
import com.android.volley.Response;
import com.android.volley.VolleyError;
import com.android.volley.toolbox.JsonArrayRequest;
import com.dimonvideo.client.Config;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import okhttp3.Cookie;
import okhttp3.HttpUrl;

/** The site checks cookies, independently of the app's local auth_state and the favorites login_name. */
public final class SiteSession implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static final String ENDPOINT = Config.WRITE_URL + "/apps/dvclient.php";
    private static final HttpUrl SITE = HttpUrl.get(ENDPOINT);
    private final SharedPreferences preferences;
    private final Consumer<Request<?>> send;
    private final List<MemberRead> pending = new ArrayList<>();
    private LoginService.LoginRequest renewal;
    private volatile Cookies cookies;
    private volatile int generation;

    public SiteSession(SharedPreferences preferences, Consumer<Request<?>> send) {
        this.preferences = preferences;
        this.send = send;
        preferences.registerOnSharedPreferenceChangeListener(this);
    }

    public int memberId() {
        return preferences.getInt("auth_state", 0) == LoginService.STATE_AUTHENTICATED
                ? Math.max(0, preferences.getInt("user_id", 0)) : 0;
    }

    public static boolean isSessionKey(String key) {
        return key == null || "auth_state".equals(key) || "user_id".equals(key)
                || "dvc_login".equals(key) || "dvc_password".equals(key);
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
        if (isSessionKey(key)) {
            generation++;
            cookies = null;
            if (renewal != null) renewal.cancel();
            renewal = null;
            for (MemberRead read : pending) read.cancel();
            pending.clear();
        }
    }

    /** Called only after LoginService has verified the response and committed the account. */
    @MainThread
    void onLogin(int userId, Cookies issued) {
        if (userId == memberId() && issued != null && issued.validFor(userId)) {
            cookies = issued;
            if (renewal != null) renewal.cancel();
            finishRenewal(null);
        }
    }

    /** A login identifies the list. Only a verified session gives the viewer the owner's rights. */
    private static boolean isBookmarkRead(String url) {
        if (!url.startsWith(Config.READ_URL + "/dvclient.php?")) return false;
        Uri uri = Uri.parse(url);
        if (!"1".equals(uri.getQueryParameter("fav"))) return false;
        String op = uri.getQueryParameter("op");
        return "1".equals(op) || "3".equals(op) || "5".equals(op) || "7".equals(op);
    }

    /** Only uploader, mixed feeds and bookmarks require the site's private transport. */
    @MainThread
    public JsonArrayRequest read(String url, Response.Listener<JSONArray> success, Response.ErrorListener error) {
        int userId = memberId();
        if (userId > 0 && (isBookmarkRead(url) || url.startsWith(Config.UPLOADER_URL) || url.startsWith(Config.UPLOADER_SEARCH_URL)
                || url.startsWith(Config.NEW_FILES_URL) || url.startsWith(Config.COMMENTS_NEW_READS_URL)
                || url.startsWith(Config.COMMENTS_READS_URL + Config.UPLOADER_RAZDEL + "&")
                || url.startsWith(Config.SINGLE_FILE_URL + Config.UPLOADER_RAZDEL + "&"))) {
            return new MemberRead(userId, ENDPOINT + url.substring(url.indexOf('?')), success, error);
        }
        return new JsonArrayRequest(url, success, error);
    }

    /** Cold starts share one op=10 request. A failed verification must never cache a guest page. */
    @MainThread
    public void enqueue(MemberRead read) {
        if (read.isCanceled()) return;
        Cookies current = cookies;
        if (current != null && current.validFor(read.userId)) {
            send.accept(read);
            return;
        }
        pending.add(read);
        if (renewal != null) return;
        String login = preferences.getString("dvc_login", "");
        String password = preferences.getString("dvc_password", "");
        if (login.isEmpty() || password.isEmpty()) {
            finishRenewal(new AuthFailureError());
            return;
        }
        int owner = generation;
        renewal = new LoginService.LoginRequest(login, password, body -> {
            if (owner != generation || renewal == null) return;
            try {
                JSONObject result = new JSONObject(body);
                Cookies issued = renewal.cookies;
                if ("1".equals(result.optString(Config.TAG_STATE))
                        && String.valueOf(read.userId).equals(result.optString(Config.TAG_UID))
                        && issued != null && issued.validFor(read.userId)) {
                    cookies = issued;
                    finishRenewal(null);
                    return;
                }
            } catch (JSONException ignored) {
                // Refuse to treat malformed or incomplete authentication as an empty list.
            }
            finishRenewal(new AuthFailureError());
        }, error -> {
            if (owner == generation && renewal != null) finishRenewal(error);
        });
        send.accept(renewal);
    }

    private void finishRenewal(VolleyError failure) {
        renewal = null;
        List<MemberRead> waiting = new ArrayList<>(pending);
        pending.clear();
        for (MemberRead read : waiting) {
            if (read.isCanceled()) continue;
            if (failure == null) send.accept(read);
            else read.deliverError(failure);
        }
    }

    /** The existing op and filters stay in the query. A bodyless POST avoids shared GET caches. */
    public final class MemberRead extends JsonArrayRequest {
        private final int owner = generation;
        private final int userId;

        private MemberRead(int userId, String url, Response.Listener<JSONArray> success,
                           Response.ErrorListener error) {
            super(Method.POST, url, null, success, error);
            this.userId = userId;
            setShouldCache(false);
        }

        @Override
        public boolean isCanceled() {
            return super.isCanceled() || owner != generation || userId != memberId();
        }

        @Override
        public Map<String, String> getHeaders() throws AuthFailureError {
            Cookies current = cookies;
            if (isCanceled() || current == null || !current.validFor(userId)) throw new AuthFailureError();
            Map<String, String> headers = new HashMap<>();
            headers.put("Cookie", current.header());
            headers.put("Cache-Control", "no-cache, no-store");
            return headers;
        }

        @Override
        protected Response<JSONArray> parseNetworkResponse(NetworkResponse response) {
            // sitelogin.php also returns HTTP 200 on logout, but explicitly deletes both cookies.
            if (Cookies.parse(response).revokedFor(userId)) return Response.error(new AuthFailureError());
            return super.parseNetworkResponse(response);
        }

        @Override
        public void deliverError(VolleyError error) {
            if (error instanceof AuthFailureError && !isCanceled()) cookies = null;
            super.deliverError(error);
        }

        @Override
        public String toString() { return "Site member read"; }
    }

    /** Keep only the two site credentials in memory. PHP may send deletions before the fresh pair. */
    static final class Cookies {
        private Cookie id;
        private Cookie password;

        static Cookies parse(NetworkResponse response) {
            Cookies result = new Cookies();
            if (response.allHeaders == null) return result;
            for (Header header : response.allHeaders) {
                if (!"Set-Cookie".equalsIgnoreCase(header.getName())) continue;
                Cookie cookie = Cookie.parse(SITE, header.getValue());
                if (cookie == null || !cookie.matches(SITE)) continue;
                if ("dvs_user_id".equals(cookie.name())) result.id = cookie;
                if ("dvs_password".equals(cookie.name())) result.password = cookie;
            }
            return result;
        }

        boolean validFor(int userId) {
            return userId > 0 && id != null && password != null && !revokedFor(userId);
        }

        boolean revokedFor(int userId) {
            long now = System.currentTimeMillis();
            return (id != null && (id.expiresAt() <= now || !id.value().equals(String.valueOf(userId))))
                    || (password != null && (password.expiresAt() <= now || password.value().isEmpty()));
        }

        String header() {
            return id.name() + "=" + id.value() + "; " + password.name() + "=" + password.value();
        }
    }
}
