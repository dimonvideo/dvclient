/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.util.pm;

import com.android.volley.Request;
import com.android.volley.toolbox.StringRequest;
import com.dimonvideo.client.Config;
import com.dimonvideo.client.util.AppController;
import com.dimonvideo.client.util.MessageEvent;

import org.greenrobot.eventbus.EventBus;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Запросы бесед с проверкой владельца, без кэша, повторной отправки и пароля в URL. */
public final class PmThreadApi {
    private PmThreadApi() { }

    public static void page(Object tag, String account, int folder, String tab, String thread, String before,
                            Consumer<JSONObject> success, Runnable failure) {
        Map<String, String> fields = new HashMap<>();
        fields.put("tab", tab);
        fields.put("thread", thread);
        fields.put("before", before);
        request(tag, account, thread.isEmpty() ? 24 : 25, folder, fields, success, failure);
    }

    public static void remove(Object tag, String account, int folder, String thread, int messageId,
                              Runnable success, Runnable failure) {
        Map<String, String> fields = new HashMap<>();
        fields.put("thread", thread);
        fields.put("remove", messageId == 0 ? "thread" : "message");
        if (messageId != 0) fields.put("pm_id", Integer.toString(messageId));
        request(tag, account, 26, folder, fields, ignored -> success.run(), failure);
    }

    public static void publish(String account, int folder, int messageId, String target, String text,
                               Runnable success, Runnable failure) {
        Map<String, String> fields = new HashMap<>();
        fields.put("pm_id", Integer.toString(messageId));
        fields.put("target", target);
        fields.put("pm_text", text);
        request(new Object(), account, 27, folder, fields, ignored -> success.run(), failure);
    }

    private static void request(Object tag, String account, int op, int folder, Map<String, String> fields,
                                Consumer<JSONObject> success, Runnable failure) {
        AppController app = AppController.getInstance();
        if (account == null || !account.equals(PmDeletionQueue.currentAccountKey())) {
            failure.run();
            return;
        }
        fields.put("login_name", app.userName(""));
        fields.put("login_password", app.userPassword());
        fields.put("folder", Integer.toString(folder));
        StringRequest request = new StringRequest(Request.Method.POST, Config.WRITE_URL + "/apps/dvclient.php?op=" + op,
                response -> {
                    if (!account.equals(PmDeletionQueue.currentAccountKey())) return;
                    try {
                        JSONObject result = new JSONObject(response);
                        if (!result.getBoolean("ok")) {
                            failure.run();
                            return;
                        }
                        if (op == 26 || op == 27) app.invalidatePmInbox();
                        // PmInbox validates the list and its session before applying a preloaded count.
                        if (op != 24 && result.has("pm_unread")) {
                            int unread = Math.max(0, result.getInt("pm_unread"));
                            app.putPmUnread(unread);
                            EventBus.getDefault().post(new MessageEvent("13", null, null,
                                    Integer.toString(unread), "readPm", null));
                        }
                        success.accept(result);
                    } catch (JSONException malformed) {
                        failure.run();
                    }
                }, error -> {
                    if (account.equals(PmDeletionQueue.currentAccountKey())) failure.run();
                }) {
            @Override protected Map<String, String> getParams() { return fields; }
        };
        request.setTag(tag);
        request.setShouldCache(false);
        PmHttpTransport.queue(app).add(request);
    }
}
