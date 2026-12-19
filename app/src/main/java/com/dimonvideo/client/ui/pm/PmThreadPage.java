/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.pm;

import com.dimonvideo.client.model.FeedPm;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Страница карточек или сообщений, упорядоченная от новых к старым, включая одинаковые даты. */
final class PmThreadPage {
    final String next;
    final int unreadCount;
    final boolean writable;
    final List<Item> items = new ArrayList<>();

    boolean fitsPreview() {
        int remaining = 128 * 1024;
        for (Item row : items) {
            remaining -= 128 + row.text.length() + row.title.length() + row.author.length()
                    + row.key.length() + row.avatar.length() + row.kind.length() + row.target.length();
            if (remaining < 0) return false;
        }
        return true;
    }

    PmThreadPage(JSONObject response, boolean history) throws JSONException {
        next = response.getString("next");
        unreadCount = response.optInt("pm_unread", -1);
        writable = response.getBoolean("writable");
        JSONArray rows = response.getJSONArray("items");
        for (int i = 0; i < rows.length(); i++) items.add(new Item(rows.getJSONObject(i), history));
    }

    static final class Item {
        final String key, kind, title, text, author, avatar, target;
        final boolean outgoing, reply;
        final int id, unread, peerId;
        final long time;

        Item(JSONObject row, boolean history) throws JSONException {
            id = history ? row.getInt("id") : 0;
            key = history ? Integer.toString(id) : row.getString("thread");
            if (key.isEmpty() || (history && id <= 0)) throw new JSONException("Некорректный ID");
            kind = row.optString("kind");
            title = row.getString(history ? "subject" : "title");
            text = row.getString(history ? "body" : "preview");
            author = row.optString("author");
            avatar = row.optString("avatar");
            time = row.getLong("time") * 1000L;
            outgoing = row.getBoolean("outgoing");
            unread = history ? (row.getBoolean("unread") ? 1 : 0) : row.getInt("unread");
            reply = history && !outgoing && row.getBoolean("reply");
            target = reply ? row.optString("target") : "";
            peerId = row.optInt("peer_id");
        }

        /** У входящего есть ID ЛС. Для продолжения исходящей переписки нужен именно ID собеседника. */
        FeedPm composer(int folder, String name, String date) {
            if (folder == 5 || (!reply && peerId <= 0)) return null;
            FeedPm feed = new FeedPm();
            feed.setSourceFolder(folder);
            feed.setId(reply ? id : peerId);
            feed.setTitle(reply ? title : name);
            if (reply) {
                feed.setLast_poster_name(author);
                feed.setSenderName(author);
                feed.setDate(date);
                feed.setFullHtml(text);
                feed.setPublicTarget(target);
            }
            return feed;
        }
    }
}
