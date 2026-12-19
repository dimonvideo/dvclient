/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.pm;

import android.os.Bundle;
import android.view.View;

import androidx.lifecycle.Lifecycle;
import androidx.recyclerview.widget.RecyclerView;

import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.toolbox.NoCache;
import com.dimonvideo.client.R;
import com.dimonvideo.client.util.AppController;
import com.dimonvideo.client.util.pm.PmDeletionDurableFixture;
import com.dimonvideo.client.util.pm.PmDeletionQueue;
import com.dimonvideo.client.util.pm.PmHttpTransport;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.*;

/** Counts real Volley requests without starting the transport or touching a live mailbox. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = PmThreadsTest.TestApp.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class PmInboxTest {
    private final List<Request<?>> requests = new ArrayList<>();
    private ActivityController<PmThreadsTest.Host> activity;
    private AppController app;
    private PmInbox inbox;
    private String account;

    @Before public void setup() {
        activity = Robolectric.buildActivity(PmThreadsTest.Host.class).setup();
        app = AppController.getInstance();
        PmDeletionDurableFixture.reset(app);
        app.getSharedPreferences().edit().clear().putInt("user_id", 9).putString("dvc_login", "sample")
                .putString("dvc_password", "sample_pass").putInt("auth_state", 1)
                .putString("dvc_pm", "on").commit();
        account = PmDeletionQueue.currentAccountKey();
        inbox = app.pmInbox();
        ReflectionHelpers.setStaticField(PmHttpTransport.class, "requestQueue",
                new RequestQueue(new NoCache(), request -> null) {
                    @Override public <T> Request<T> add(Request<T> request) {
                        requests.add(request);
                        return super.add(request);
                    }
                });
    }

    @After public void close() {
        activity.pause().stop().destroy();
        PmDeletionDurableFixture.reset(app);
        inbox.clear();
        ReflectionHelpers.setStaticField(PmHttpTransport.class, "requestQueue", null);
    }

    private PmMailboxFragment openMailbox() {
        PmMailboxFragment mailbox = PmMailboxFragment.create(0);
        activity.get().getSupportFragmentManager().beginTransaction()
                .add(android.R.id.content, mailbox).commitNow();
        return mailbox;
    }

    private void waitFor(BooleanSupplier condition) throws Exception {
        for (int i = 0; i < 200 && !condition.getAsBoolean(); i++) {
            Thread.sleep(10);
            ShadowLooper.shadowMainLooper().idle();
        }
        assertTrue(condition.getAsBoolean());
    }

    private void deliver(int index, JSONObject response) {
        ReflectionHelpers.callInstanceMethod(requests.get(index), "deliverResponse",
                ReflectionHelpers.ClassParameter.from(String.class, response.toString()));
    }

    private JSONObject cards(String... names) throws Exception {
        JSONArray array = new JSONArray();
        for (String name : names) {
            array.put(new JSONObject().put("thread", name).put("title", name).put("time", 123)
                    .put("outgoing", false).put("preview", "Message").put("unread", 1));
        }
        return new JSONObject().put("ok", true).put("writable", true).put("next", "")
                .put("pm_unread", names.length).put("items", array);
    }

    @Test public void disabledSignedOutAndIncompleteAccountsDoNotPreload() {
        app.getSharedPreferences().edit().putString("dvc_pm", "off").commit();
        inbox.preload();
        app.getSharedPreferences().edit().putString("dvc_pm", "on").putInt("auth_state", 0).commit();
        inbox.preload();
        app.getSharedPreferences().edit().putInt("auth_state", 1).remove("dvc_password").commit();
        inbox.preload();
        assertTrue(requests.isEmpty());
    }

    @Test public void openingDuringPreloadJoinsOneRequestAndNeverFetchesHistory() throws Exception {
        inbox.preload();
        inbox.preload();
        RecyclerView rows = openMailbox().requireView().findViewById(R.id.rows);
        assertEquals(1, requests.size());
        Request<?> request = requests.get(0);
        assertEquals(Request.Method.POST, request.getMethod());
        assertTrue(request.getUrl().endsWith("?op=24"));
        assertFalse(request.shouldCache());
        String fields = new String(request.getBody(), StandardCharsets.UTF_8);
        assertTrue(fields.contains("folder=0") && fields.contains("tab=all") && fields.contains("before="));
        deliver(0, cards("thanks", "forum"));
        assertEquals(2, rows.getAdapter().getItemCount());
        assertEquals(2, app.isPmUnread());
        inbox.preload();
        assertEquals(1, requests.size());
    }

    @Test public void snapshotIsImmediateButOnlyLivePageGrantsActionsAndDrivesPaging() throws Exception {
        inbox.preload();
        deliver(0, cards("thanks").put("next", "stale"));
        RecyclerView rows = openMailbox().requireView().findViewById(R.id.rows);
        assertEquals(1, rows.getAdapter().getItemCount());
        PmThreadAdapter adapter = (PmThreadAdapter) rows.getAdapter();
        PmThreadAdapter.Card card = (PmThreadAdapter.Card) adapter.onCreateViewHolder(rows, 0);
        adapter.onBindViewHolder(card, 0);
        assertFalse(card.writable);
        ShadowLooper.shadowMainLooper().idle();
        assertEquals(2, requests.size());
        assertTrue(requests.get(1).getUrl().endsWith("?op=24"));
        deliver(1, cards("thanks", "forum"));
        assertEquals(2, adapter.getItemCount());
        adapter.onBindViewHolder(card, 0);
        assertTrue(card.writable);
        assertNull(inbox.preview(account, 2, "all", ""));
        assertNull(inbox.preview(account, 0, "users", ""));
        assertNull(inbox.preview(account, 0, "all", "forum"));
        adapter.onViewRecycled(card);
    }

    @Test public void invalidRefreshLeavesPreviewUntilItExpires() throws Exception {
        inbox.preload();
        deliver(0, cards("thanks"));
        RecyclerView rows = openMailbox().requireView().findViewById(R.id.rows);
        deliver(1, cards("empty").put("items", new JSONArray().put(new JSONObject())));
        assertEquals(1, rows.getAdapter().getItemCount());
        assertNotNull(inbox.preview(account, 0, "all", ""));
        ShadowLooper.shadowMainLooper().idleFor(6, TimeUnit.MINUTES);
        assertNull(inbox.preview(account, 0, "all", ""));
        inbox.preload();
        assertEquals(3, requests.size());
    }

    @Test public void sessionChangesEvictDataAndRejectLatePreloadsEvenForSameLogin() throws Exception {
        inbox.preload();
        deliver(0, cards("private"));
        app.getSharedPreferences().edit().putString("dvc_password", "other_password").commit();
        assertNull(inbox.preview(account, 0, "all", ""));
        inbox.preload();
        app.getSharedPreferences().edit().putInt("auth_state", 0).commit();
        assertTrue(requests.get(1).isCanceled());
        app.getSharedPreferences().edit().putInt("auth_state", 1).commit();
        deliver(1, cards("old"));
        assertNull(inbox.preview(account, 0, "all", ""));
        inbox.preload();
        app.getSharedPreferences().edit().putString("dvc_pm", "off").commit();
        assertTrue(requests.get(2).isCanceled());
    }

    @Test public void liveAccountSwitchClearsPreviewAndStartsOneNewRequest() throws Exception {
        inbox.preload();
        deliver(0, cards("old-user"));
        RecyclerView rows = openMailbox().requireView().findViewById(R.id.rows);
        assertEquals(1, rows.getAdapter().getItemCount());
        app.getSharedPreferences().edit().putString("dvc_login", "other").putInt("user_id", 10)
                .putString("dvc_password", "other_password").commit();
        assertEquals(0, rows.getAdapter().getItemCount());
        ShadowLooper.shadowMainLooper().idle();
        assertTrue(requests.get(1).isCanceled());
        assertEquals(3, requests.size());
        assertFalse(requests.get(2).isCanceled());
        assertNull(inbox.preview(PmDeletionQueue.currentAccountKey(), 0, "all", ""));
        deliver(2, cards("new-user", "other-user"));
        assertEquals(2, rows.getAdapter().getItemCount());
    }

    @Test public void cancelledMalformedAndOutdatedLoadsCannotRollBackTheBadge() throws Exception {
        app.putPmUnread(8);
        inbox.preload();
        app.putPmUnread(9);
        deliver(0, cards("stale"));
        assertEquals(9, app.isPmUnread());
        openMailbox();
        deliver(1, cards("invalid").put("items", new JSONArray().put(new JSONObject())));
        assertEquals(9, app.isPmUnread());
        ShadowLooper.shadowMainLooper().idleFor(65, TimeUnit.SECONDS);
        inbox.preload();
        inbox.clear();
        assertTrue(requests.get(2).isCanceled());
        deliver(2, cards("cancelled"));
        assertEquals(9, app.isPmUnread());
        assertNull(inbox.preview(account, 0, "all", ""));
    }

    @Test public void queuedScreenRefreshCannotJoinARequestFromBeforeAMutation() throws Exception {
        RecyclerView rows = openMailbox().requireView().findViewById(R.id.rows);
        app.invalidatePmInbox();
        activity.pause().resume();
        assertEquals(2, requests.size());
        assertTrue(requests.get(0).isCanceled());
        deliver(0, cards("obsolete"));
        assertEquals(0, rows.getAdapter().getItemCount());
        deliver(1, cards("current", "forum"));
        assertEquals(2, rows.getAdapter().getItemCount());
    }

    @Test public void historyIsCachedOnlyAfterOpeningAndRechecksPendingDeletions() throws Exception {
        inbox.preload();
        deliver(0, cards("u-7"));
        PmMailboxFragment mailbox = openMailbox();
        deliver(1, cards("u-7"));
        mailbox.openHistory("u-7", "Name");
        mailbox.getChildFragmentManager().executePendingTransactions();
        waitFor(() -> requests.size() == 3);
        assertTrue(requests.get(2).getUrl().endsWith("?op=25"));
        JSONArray messages = new JSONArray();
        for (int id : new int[]{22, 21}) {
            messages.put(new JSONObject().put("id", id).put("time", 123).put("outgoing", false)
                    .put("unread", false).put("reply", true).put("subject", "Title").put("body", "Body"));
        }
        deliver(2, cards().put("items", messages));
        mailbox.closeHistory();
        mailbox.getChildFragmentManager().executePendingTransactions();
        PmDeletionDurableFixture.persist(app, account, 9, 21, 0, System.currentTimeMillis());
        mailbox.openHistory("u-7", "Name");
        mailbox.getChildFragmentManager().executePendingTransactions();
        RecyclerView rows = mailbox.requireView().findViewById(R.id.rows);
        waitFor(() -> requests.size() == 5);
        assertEquals(1, rows.getAdapter().getItemCount());
        assertEquals(View.GONE, mailbox.requireView().findViewById(R.id.composer).getVisibility());
        deliver(4, cards().put("items", messages));
        assertEquals(1, rows.getAdapter().getItemCount());
        assertEquals(View.VISIBLE, mailbox.requireView().findViewById(R.id.composer).getVisibility());
        PmDeletionDurableFixture.completeConfirmed(app, account, 21);
        ShadowLooper.shadowMainLooper().idle();
        assertNull(inbox.preview(account, 0, "all", "u-7"));
        assertNull(inbox.preview(account, 0, "all", ""));
    }

    @Test public void classicPreloadShowsOnlyRowsOutsideTheDurableDeletionQueue() throws Exception {
        app.getSharedPreferences().edit().putBoolean("dvc_pm_threads", false).commit();
        inbox.preload();
        assertEquals(1, requests.size());
        assertTrue(requests.get(0).getUrl().contains("min=1&pm=0&targets=1"));
        JSONArray page = new JSONArray();
        for (int id : new int[]{22, 21}) {
            page.put(new JSONObject().put("lid", id).put("title", "Title").put("date", "date")
                    .put("text", "Body").put("full_text", "Excerpt").put("last_poster_name", "Name"));
        }
        ReflectionHelpers.callInstanceMethod(requests.get(0), "deliverResponse",
                ReflectionHelpers.ClassParameter.from(Object.class, page));
        assertNotNull(inbox.previewClassic(account));
        PmDeletionDurableFixture.persist(app, account, 9, 21, 0, System.currentTimeMillis());
        RecyclerView rows = openMailbox().requireView().findViewById(R.id.recycler_view);
        waitFor(() -> requests.size() == 2 && rows.getAdapter().getItemCount() == 1);
        assertEquals(22, rows.getAdapter().getItemId(0));
        ReflectionHelpers.callInstanceMethod(requests.get(1), "deliverResponse",
                ReflectionHelpers.ClassParameter.from(Object.class, new JSONArray()));
        waitFor(() -> rows.getAdapter().getItemCount() == 0);
        android.widget.TextView title = activity.get().findViewById(R.id.emptyTitle);
        assertTrue(title.isShown());
        assertEquals(app.getString(R.string.pm_empty_messages), title.getText());
        assertEquals(2, requests.size());
    }

    @Test public void adjacentPagerTabsWaitUntilSelected() {
        PmFragmentMembers members = new PmFragmentMembers();
        Bundle arguments = new Bundle();
        arguments.putString("tab", app.getString(R.string.tab_friends));
        members.setArguments(arguments);
        activity.get().getSupportFragmentManager().beginTransaction().add(android.R.id.content, members)
                .setMaxLifecycle(members, Lifecycle.State.STARTED).commitNow();
        assertTrue(requests.isEmpty());
        activity.get().getSupportFragmentManager().beginTransaction()
                .setMaxLifecycle(members, Lifecycle.State.RESUMED).commitNow();
        assertEquals(1, requests.size());
        assertTrue(requests.get(0).getUrl().contains("&pm=6"));
    }
}
