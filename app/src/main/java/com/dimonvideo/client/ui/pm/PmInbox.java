/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.pm;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.util.LruCache;

import androidx.annotation.MainThread;

import com.dimonvideo.client.Config;
import com.dimonvideo.client.util.AppController;
import com.dimonvideo.client.util.pm.PmDeletionQueue;
import com.dimonvideo.client.util.pm.PmHttpTransport;
import com.dimonvideo.client.util.pm.PmThreadApi;

import org.json.JSONException;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Session-local first pages. Volley does the I/O; subscriptions, preferences and results all
 * run on the main thread. A preview never controls pagination, permissions or the unread badge.
 */
@MainThread
public final class PmInbox implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static final long PRELOAD_INTERVAL = TimeUnit.MINUTES.toMillis(1);
    private static final long MAX_AGE = TimeUnit.MINUTES.toMillis(5);
    private final AppController app;
    private final Load<PmThreadPage> threads = new Load<>();
    private final Load<PmClassicPage> classic = new Load<>();
    private final LruCache<String, Snapshot<PmThreadPage>> recent = new LruCache<>(6);
    private Snapshot<PmClassicPage> inbox;
    private long nextPreload;
    private int revision;

    public PmInbox(AppController app) {
        this.app = app;
        app.getSharedPreferences().registerOnSharedPreferenceChangeListener(this);
    }

    private boolean enabled(String account, boolean threaded) {
        return account != null && account.equals(PmDeletionQueue.currentAccountKey())
                && "on".equals(app.isPm()) && app.isPmThreads() == threaded
                && app.userPassword().length() >= 5;
    }

    /** Called only by the foreground activity, never when a receiver or deletion worker wakes the app. */
    public void preload() {
        String account = PmDeletionQueue.currentAccountKey();
        boolean threaded = app.isPmThreads();
        if (SystemClock.elapsedRealtime() < nextPreload || !enabled(account, threaded)) return;
        if (threaded) loadThreads(null, account, 0, "all", "", "", null);
        else loadClassic(null, account, 0, 1, null);
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
        if (key == null || "dvc_pm".equals(key) || "dvc_pm_threads".equals(key)
                || "auth_state".equals(key) || "user_id".equals(key)
                || "dvc_login".equals(key) || "dvc_password".equals(key)) {
            clear();
            nextPreload = 0;
            threads.cancel();
            classic.cancel();
        }
    }

    /** A write can change list membership and several service threads at once. */
    public void clear() {
        revision++;
        recent.evictAll();
        inbox = null;
        threads.cancelIfUnobserved();
        classic.cancelIfUnobserved();
    }

    void detach(Object owner) {
        threads.observers.remove(owner);
        classic.observers.remove(owner);
    }

    PmThreadPage preview(String account, int folder, String tab, String thread) {
        if (!enabled(account, true)) return null;
        Snapshot<PmThreadPage> saved = recent.get(key(folder, tab, thread));
        return saved == null ? null : saved.current(account);
    }

    PmClassicPage previewClassic(String account) {
        return enabled(account, false) && inbox != null ? inbox.current(account) : null;
    }

    private static String key(int folder, String tab, String thread) {
        return folder + "/" + tab + "/" + thread;
    }

    void loadThreads(Object owner, String account, int folder, String tab, String thread,
                     String before, Consumer<PmThreadPage> callback) {
        boolean cache = before.isEmpty() && enabled(account, true);
        boolean history = !thread.isEmpty();
        int version = revision;
        int originalCount = app.isPmUnread();
        BiConsumer<Object, Consumer<PmThreadPage>> fetch = (tag, result) ->
                PmThreadApi.page(tag, account, folder, tab, thread, before, response -> {
                    PmThreadPage page;
                    try {
                        page = new PmThreadPage(response, history);
                    } catch (JSONException malformed) {
                        result.accept(null);
                        return;
                    }
                    // A push or a later action may already have supplied a newer unread count.
                    if (!history && version == revision && originalCount == app.isPmUnread()) {
                        int count = page.unreadCount;
                        if (count >= 0 && count != originalCount) {
                            app.putPmUnread(count);
                            // The rest of the app must keep its current navigation section.
                            app.sendBroadcast(new Intent(Config.INTENT_READ_PM).setPackage(app.getPackageName()));
                        }
                    }
                    if (cache && version == revision && enabled(account, true)) {
                        String key = key(folder, tab, thread);
                        if (page.fitsPreview()) recent.put(key, new Snapshot<>(account, page));
                        else recent.remove(key);
                    }
                    result.accept(page);
                }, () -> result.accept(null));
        if (cache && folder == 0 && "all".equals(tab) && !history) {
            threads.join(owner, callback, fetch);
        } else {
            fetch.accept(owner, callback);
        }
    }

    void loadClassic(Object owner, String account, int folder, int number, Consumer<PmClassicPage> callback) {
        if (folder != 0 || number != 1 || !enabled(account, false)) {
            PmClassicPage.load(owner, account, folder, number, callback);
            return;
        }
        int version = revision;
        classic.join(owner, callback, (tag, result) ->
                PmClassicPage.load(tag, account, folder, number, page -> {
                    if (page != null && version == revision && enabled(account, false)) {
                        inbox = page.fitsPreview() ? new Snapshot<>(account, page) : null;
                    }
                    result.accept(page);
                }));
    }

    private static final class Snapshot<T> {
        final String account;
        final T page;
        final long until = SystemClock.elapsedRealtime() + MAX_AGE;

        Snapshot(String account, T page) {
            this.account = account;
            this.page = page;
        }

        T current(String owner) {
            return account.equals(owner) && SystemClock.elapsedRealtime() < until ? page : null;
        }
    }

    /** One request per inbox. A fragment can leave or rotate without cancelling another reader. */
    private final class Load<T> {
        final Map<Object, Consumer<T>> observers = new HashMap<>();
        Object active;
        int startedAtRevision;

        void join(Object owner, Consumer<T> callback, BiConsumer<Object, Consumer<T>> fetch) {
            if (active != null && startedAtRevision != revision) cancel();
            if (owner != null) observers.put(owner, callback);
            if (active != null) return;
            nextPreload = SystemClock.elapsedRealtime() + PRELOAD_INTERVAL;
            Object tag = new Object();
            active = tag;
            startedAtRevision = revision;
            fetch.accept(tag, page -> {
                if (active == tag) finish(page);
            });
        }

        void cancelIfUnobserved() {
            if (observers.isEmpty()) cancel();
        }

        void cancel() {
            if (active == null) return;
            PmHttpTransport.queue(app).cancelAll(active);
            finish(null);
        }

        void finish(T page) {
            active = null;
            Map<Object, Consumer<T>> listeners = new HashMap<>(observers);
            observers.clear();
            for (Consumer<T> listener : listeners.values()) listener.accept(page);
        }
    }
}
