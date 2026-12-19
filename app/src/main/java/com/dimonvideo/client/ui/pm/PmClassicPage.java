/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.pm;

import com.android.volley.DefaultRetryPolicy;
import com.android.volley.toolbox.JsonArrayRequest;
import com.dimonvideo.client.Config;
import com.dimonvideo.client.model.FeedPm;
import com.dimonvideo.client.util.AppController;
import com.dimonvideo.client.util.pm.PmDeletionQueue;
import com.dimonvideo.client.util.pm.PmHttpTransport;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** A complete server page. Pending deletions are filtered at display time, never at fetch time. */
final class PmClassicPage {
    final List<FeedPm> items = new ArrayList<>();

    boolean fitsPreview() {
        int remaining = 128 * 1024;
        for (FeedPm row : items) {
            remaining -= 128 + row.getFullHtml().length() + row.getPreviewHtml().length()
                    + row.getTitle().length() + row.getSenderName().length() + row.getRecipientName().length()
                    + row.getImageUrl().length() + row.getDate().length();
            if (remaining < 0) return false;
        }
        return true;
    }

    private PmClassicPage(JSONArray response, int page, int folder, String login) throws JSONException {
        for (int i = 0; i < response.length(); i++) {
            JSONObject json = response.getJSONObject(i);
            FeedPm message = new FeedPm();
            message.setId(json.getInt(Config.TAG_ID));
            message.setSourcePage(page);
            message.setTitle(json.getString(Config.TAG_TITLE));
            message.setImageUrl(json.optString(Config.TAG_CATEGORY));
            message.setDate(json.getString(Config.TAG_DATE));
            String sender = json.optString(Config.TAG_LAST_POSTER_NAME);
            String recipient = json.optString(Config.TAG_USER);
            boolean outgoing = sender.trim().equalsIgnoreCase(login.trim());
            message.setSenderName(sender);
            message.setRecipientName(recipient);
            message.setOutgoing(outgoing);
            message.setSourceFolder(folder);
            if (!outgoing && folder != 5) message.setPublicTarget(json.optString("target"));
            message.setLast_poster_name(outgoing ? recipient : sender);
            message.setIs_new(outgoing ? 0 : json.optInt(Config.TAG_HITS));
            message.setFullHtml(json.getString(Config.TAG_TEXT));
            message.setPreviewHtml(json.getString(Config.TAG_FULL_TEXT));
            items.add(message);
        }
    }

    static void load(Object tag, String account, int folder, int page, Consumer<PmClassicPage> callback) {
        AppController controller = AppController.getInstance();
        if (!account.equals(PmDeletionQueue.currentAccountKey())) {
            callback.accept(null);
            return;
        }
        String login = controller.userName("");
        String url = Config.PM_URL + page + "&pm=" + folder + "&targets=1"
                + "&login_name=" + encode(login) + "&login_password=" + encode(controller.userPassword());
        JsonArrayRequest request = new JsonArrayRequest(url, response -> {
            PmClassicPage result = null;
            if (account.equals(PmDeletionQueue.currentAccountKey())) {
                try {
                    result = new PmClassicPage(response, page, folder, login);
                } catch (JSONException malformed) {
                    // Ignore the whole invalid page and retain the last successful snapshot.
                }
            }
            callback.accept(result);
        }, error -> callback.accept(null)) {
            @Override public String toString() { return "Private mailbox page"; }
        };
        request.setTag(tag);
        request.setShouldCache(false);
        request.setRetryPolicy(new DefaultRetryPolicy(10000, 0, 1f));
        PmHttpTransport.queue(controller).add(request);
    }

    private static String encode(String value) {
        try { return URLEncoder.encode(value, "UTF-8"); }
        catch (UnsupportedEncodingException impossible) { throw new IllegalStateException(impossible); }
    }
}
