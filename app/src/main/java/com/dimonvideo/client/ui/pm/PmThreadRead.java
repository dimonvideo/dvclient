/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.pm;

import com.dimonvideo.client.ui.pm.PmThreadPage.Item;
import com.dimonvideo.client.util.NetworkUtils;
import com.dimonvideo.client.util.pm.PmThreadApi;

import org.json.JSONException;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

/** The history endpoint can span pages. Only incoming unread messages belong in the read queue. */
final class PmThreadRead {
    private final Object tag;
    private final String account, tab;
    private final int folder;
    private final Item conversation;
    private final Runnable success, failure;
    private final Set<String> cursors = new HashSet<>();
    private final Set<Integer> unread = new LinkedHashSet<>();

    PmThreadRead(Object tag, String account, int folder, String tab, Item conversation,
                 Runnable success, Runnable failure) {
        this.tag = tag;
        this.account = account;
        this.folder = folder;
        this.tab = tab;
        this.conversation = conversation;
        this.success = success;
        this.failure = failure;
    }

    void load(String before) {
        if (!cursors.add(before)) {
            failure.run();
            return;
        }
        PmThreadApi.page(tag, account, folder, tab, conversation.key, before, response -> {
            try {
                PmThreadPage page = new PmThreadPage(response, true);
                if (!page.writable) {
                    failure.run();
                    return;
                }
                for (Item item : page.items) {
                    if (!item.outgoing && item.unread > 0) unread.add(item.id);
                }
                if (!page.next.isEmpty() && unread.size() < conversation.unread) {
                    load(page.next);
                } else {
                    // History may itself have acknowledged some or all of these messages.
                    NetworkUtils.readPmBatch(tag, account, unread.iterator(), success, failure);
                }
            } catch (JSONException malformed) {
                failure.run();
            }
        }, failure);
    }
}
