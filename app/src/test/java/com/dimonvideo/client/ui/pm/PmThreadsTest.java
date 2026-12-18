package com.dimonvideo.client.ui.pm;

import android.os.Bundle;
import android.view.View;

import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.toolbox.NoCache;
import com.dimonvideo.client.R;
import com.dimonvideo.client.model.FeedPm;
import com.dimonvideo.client.util.AppController;
import com.dimonvideo.client.util.pm.PmHttpTransport;
import com.google.android.material.tabs.TabLayout;

import org.json.JSONArray;
import org.json.JSONException;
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
import java.util.Collections;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = PmThreadsTest.TestApp.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class PmThreadsTest {
    private ActivityController<Host> activity;
    private AppController app;
    private Request<?> last;

    public static class TestApp extends AppController {
        @Override public void onCreate() {
            ReflectionHelpers.setStaticField(AppController.class, "sInstance", this);
        }
    }

    public static class Host extends FragmentActivity {
        @Override protected void onCreate(Bundle state) {
            setTheme(R.style.AppTheme);
            super.onCreate(state);
        }
    }

    @Before public void setup() {
        activity = Robolectric.buildActivity(Host.class).setup();
        app = AppController.getInstance();
        app.getSharedPreferences().edit().clear().putInt("user_id", 9).putString("dvc_login", "sample")
                .putString("dvc_password", "sample_pass").putInt("auth_state", 1).commit();
        ReflectionHelpers.setStaticField(PmHttpTransport.class, "requestQueue",
                new RequestQueue(new NoCache(), request -> null) {
                    @Override public <T> Request<T> add(Request<T> request) {
                        last = request;
                        // Очередь не запущена, но Volley регистрирует запрос для проверки отмены.
                        return super.add(request);
                    }
                });
    }

    @After public void close() {
        activity.pause().stop().destroy();
        ReflectionHelpers.setStaticField(PmHttpTransport.class, "requestQueue", null);
    }

    @Test public void defaultViewUsesPostAndSwitchesBackToClassicOnResume() throws Exception {
        PmMailboxFragment mailbox = PmMailboxFragment.create(2);
        activity.get().getSupportFragmentManager().beginTransaction().add(android.R.id.content, mailbox).commitNow();
        assertTrue(mailbox.getChildFragmentManager().findFragmentById(R.id.pm_mailbox) instanceof PmThreadsFragment);
        assertEquals(Request.Method.POST, last.getMethod());
        assertTrue(last.getUrl().endsWith("?op=24"));
        assertFalse(last.shouldCache());
        assertTrue(new String(last.getBody(), StandardCharsets.UTF_8).contains("folder=2"));
        activity.pause();
        app.getSharedPreferences().edit().putBoolean("dvc_pm_threads", false).commit();
        activity.resume();
        assertTrue(mailbox.getChildFragmentManager().findFragmentById(R.id.pm_mailbox) instanceof PmFragment);
        activity.pause();
        app.getSharedPreferences().edit().putBoolean("dvc_pm_threads", true).commit();
        activity.resume();
        assertTrue(mailbox.getChildFragmentManager().findFragmentById(R.id.pm_mailbox) instanceof PmThreadsFragment);
    }

    @Test public void hidingTabsResetsActiveFilterAndReenablingShowsAll() throws Exception {
        PmMailboxFragment mailbox = PmMailboxFragment.create(0);
        activity.get().getSupportFragmentManager().beginTransaction().add(android.R.id.content, mailbox).commitNow();
        TabLayout tabs = mailbox.requireView().findViewById(R.id.filters);
        assertEquals(View.VISIBLE, tabs.getVisibility());
        tabs.selectTab(tabs.getTabAt(2));
        assertTrue(new String(last.getBody(), StandardCharsets.UTF_8).contains("tab=users"));
        Request<?> users = last;

        activity.pause();
        app.getSharedPreferences().edit().putBoolean("dvc_pm_thread_tabs", false).commit();
        activity.resume();
        assertEquals(View.GONE, tabs.getVisibility());
        assertTrue(users.isCanceled());
        assertTrue(new String(last.getBody(), StandardCharsets.UTF_8).contains("tab=all"));

        activity.pause();
        app.getSharedPreferences().edit().putBoolean("dvc_pm_thread_tabs", true).commit();
        activity.resume();
        assertEquals(View.VISIBLE, tabs.getVisibility());
        assertEquals(0, tabs.getSelectedTabPosition());
        tabs.selectTab(tabs.getTabAt(1));
        assertTrue(new String(last.getBody(), StandardCharsets.UTF_8).contains("tab=service"));
    }

    @Test public void disablingTabsInHistoryResetsRestoredListFilter() throws Exception {
        PmMailboxFragment mailbox = PmMailboxFragment.create(5);
        activity.get().getSupportFragmentManager().beginTransaction().add(android.R.id.content, mailbox).commitNow();
        TabLayout tabs = mailbox.requireView().findViewById(R.id.filters);
        tabs.selectTab(tabs.getTabAt(1));
        mailbox.openHistory("forum-25", "Тема");
        mailbox.getChildFragmentManager().executePendingTransactions();
        assertEquals(View.GONE, mailbox.requireView().findViewById(R.id.filters).getVisibility());
        activity.pause();
        app.getSharedPreferences().edit().putBoolean("dvc_pm_thread_tabs", false).commit();
        activity.resume();
        assertTrue(last.getUrl().endsWith("?op=25"));
        mailbox.closeHistory();
        mailbox.getChildFragmentManager().executePendingTransactions();
        assertEquals(View.GONE, mailbox.requireView().findViewById(R.id.filters).getVisibility());
        assertTrue(new String(last.getBody(), StandardCharsets.UTF_8).contains("tab=all"));
    }

    @Test public void historyUsesSameFolderAndBackReturnsToCards() throws Exception {
        PmMailboxFragment mailbox = PmMailboxFragment.create(5);
        activity.get().getSupportFragmentManager().beginTransaction().add(android.R.id.content, mailbox).commitNow();
        mailbox.openHistory("forum-25", "Тема");
        mailbox.getChildFragmentManager().executePendingTransactions();
        assertTrue(last.getUrl().endsWith("?op=25"));
        String body = new String(last.getBody(), StandardCharsets.UTF_8);
        assertTrue(body.contains("folder=5") && body.contains("thread=forum-25"));
        activity.get().getOnBackPressedDispatcher().onBackPressed();
        mailbox.getChildFragmentManager().executePendingTransactions();
        assertEquals(0, mailbox.getChildFragmentManager().getBackStackEntryCount());
        assertTrue(last.getUrl().endsWith("?op=24"));
    }

    @Test public void switchingAccountClosesHistoryAndCancelsOldRequest() {
        PmMailboxFragment mailbox = PmMailboxFragment.create(5);
        activity.get().getSupportFragmentManager().beginTransaction().add(android.R.id.content, mailbox).commitNow();
        mailbox.openHistory("u-5", "Борис");
        mailbox.getChildFragmentManager().executePendingTransactions();
        Request<?> history = last;
        app.getSharedPreferences().edit().putString("dvc_login", "other").putInt("user_id", 11).commit();
        ShadowLooper.shadowMainLooper().idle();
        mailbox.getChildFragmentManager().executePendingTransactions();
        assertTrue(history.isCanceled());
        assertEquals(0, mailbox.getChildFragmentManager().getBackStackEntryCount());
        assertTrue(last.getUrl().endsWith("?op=24"));
    }

    @Test public void cardsDeduplicateByKeyAndUseLocalizedServiceName() throws Exception {
        JSONObject card = new JSONObject().put("thread", "thanks").put("kind", "thanks")
                .put("title", "Благодарности").put("time", 123).put("outgoing", false)
                .put("preview", "Спасибо").put("unread", 4);
        PmThreadPage page = new PmThreadPage(new JSONObject().put("next", "").put("writable", true)
                .put("items", new JSONArray().put(card)), false);
        PmThreadAdapter adapter = new PmThreadAdapter(false, item -> {}, item -> {});
        adapter.submit(page, true, Collections.emptySet());
        adapter.submit(page, false, Collections.emptySet());
        assertEquals(1, adapter.getItemCount());
        assertEquals(activity.get().getString(R.string.pm_service_thanks),
                PmThreadAdapter.title(activity.get(), page.items.get(0)));
        assertEquals(4, page.items.get(0).unread);
    }

    @Test public void replyAndContinuationUseDifferentIdsAndKeepPageOrder() throws Exception {
        JSONObject outgoing = message(80, true).put("peer_id", 7);
        JSONObject incoming = message(79, false).put("target", "forum");
        PmThreadPage page = page(outgoing, incoming);
        FeedPm member = page.items.get(0).composer(0, "Борис", "");
        assertEquals(7, member.getId());
        assertEquals("", member.getPublicTarget());
        assertNull(page.items.get(0).composer(5, "Борис", ""));
        FeedPm reply = page.items.get(1).composer(0, "Борис", "");
        assertEquals(79, reply.getId());
        assertEquals("forum", reply.getPublicTarget());
        assertEquals("80:79", page.next);
        PmThreadAdapter adapter = new PmThreadAdapter(true, item -> {}, item -> {});
        adapter.submit(page, true, Collections.emptySet());
        adapter.submit(page(incoming, message(78, false)), false, Collections.emptySet());
        assertEquals(3, adapter.getItemCount());
        assertEquals(79, adapter.replyTarget().id);
        adapter.submit(page, true, Collections.singleton(79));
        assertEquals(1, adapter.getItemCount());
        assertEquals(7, adapter.replyTarget().peerId);
    }

    @Test @Config(qualifiers = "ru-night")
    public void historyBindsDayAndButtonsAndClearsRecycledReply() throws Exception {
        RecyclerView list = new RecyclerView(activity.get());
        list.setLayoutManager(new LinearLayoutManager(activity.get()));
        PmThreadAdapter adapter = new PmThreadAdapter(true, item -> {}, item -> {});
        list.setAdapter(adapter);
        adapter.submit(page(message(2, false), message(1, true)), true, Collections.emptySet());
        RecyclerView.ViewHolder holder = adapter.onCreateViewHolder(list, 0);
        adapter.onBindViewHolder(holder, 0);
        assertEquals(View.GONE, holder.itemView.findViewById(R.id.day).getVisibility());
        assertEquals(View.VISIBLE, holder.itemView.findViewById(R.id.reply).getVisibility());
        adapter.onBindViewHolder(holder, 1);
        assertEquals(View.VISIBLE, holder.itemView.findViewById(R.id.day).getVisibility());
        assertEquals(View.GONE, holder.itemView.findViewById(R.id.reply).getVisibility());
        adapter.onViewRecycled(holder);
        list.setAdapter(null);
        ShadowLooper.shadowMainLooper().idle();
    }

    private static JSONObject message(int id, boolean outgoing) throws JSONException {
        return new JSONObject().put("id", id).put("time", 80).put("outgoing", outgoing)
                .put("author", "Борис").put("unread", false).put("subject", "ЛС")
                .put("body", "Сообщение").put("reply", true);
    }

    private static PmThreadPage page(JSONObject first, JSONObject second) throws JSONException {
        return new PmThreadPage(new JSONObject().put("next", "80:79").put("writable", true)
                .put("items", new JSONArray().put(first).put(second)), true);
    }
}
