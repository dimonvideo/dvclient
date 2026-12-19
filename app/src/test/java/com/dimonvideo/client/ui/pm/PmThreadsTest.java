package com.dimonvideo.client.ui.pm;

import android.content.DialogInterface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;

import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.ColorUtils;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.toolbox.NoCache;
import com.dimonvideo.client.R;
import com.dimonvideo.client.databinding.PmThreadComposerBinding;
import com.dimonvideo.client.model.FeedPm;
import com.dimonvideo.client.util.AppController;
import com.dimonvideo.client.util.pm.PmAttachmentEvent;
import com.dimonvideo.client.util.pm.PmAttachmentOwner;
import com.dimonvideo.client.util.pm.PmDeletionQueue;
import com.dimonvideo.client.util.pm.PmHttpTransport;
import com.google.android.material.shape.MaterialShapeDrawable;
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
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowDialog;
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

    private PmThreadsFragment history(String thread, boolean writable, JSONObject... rows) throws Exception {
        PmMailboxFragment mailbox = PmMailboxFragment.create(0);
        activity.get().getSupportFragmentManager().beginTransaction().add(android.R.id.content, mailbox).commitNow();
        mailbox.openHistory(thread, "Борис");
        mailbox.getChildFragmentManager().executePendingTransactions();
        // Запрос истории выполняется после чтения очереди отложенного удаления.
        for (int i = 0; i < 200 && !last.getUrl().endsWith("?op=25"); i++) {
            Thread.sleep(10);
            ShadowLooper.shadowMainLooper().idle();
        }
        assertTrue(last.getUrl().endsWith("?op=25"));
        deliver(new JSONObject().put("ok", true).put("writable", writable).put("next", "")
                .put("items", new JSONArray(rows)));
        return (PmThreadsFragment) mailbox.getChildFragmentManager().findFragmentById(R.id.pm_mailbox);
    }

    private void deliver(JSONObject response) {
        ReflectionHelpers.callInstanceMethod(last, "deliverResponse",
                ReflectionHelpers.ClassParameter.from(String.class, response.toString()));
    }

    private PmThreadComposerBinding editor(PmThreadsFragment fragment) {
        return PmThreadComposerBinding.bind(fragment.requireView().findViewById(R.id.composer));
    }

    private AlertDialog readableConfirmation() {
        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        Drawable background = dialog.getWindow().getDecorView().getBackground();
        while (background instanceof InsetDrawable) background = ((InsetDrawable) background).getDrawable();
        int surface = ((MaterialShapeDrawable) background).getFillColor().getDefaultColor();
        for (int action : new int[]{DialogInterface.BUTTON_NEGATIVE, DialogInterface.BUTTON_POSITIVE}) {
            Button button = dialog.getButton(action);
            assertEquals(View.VISIBLE, button.getVisibility());
            double contrast = ColorUtils.calculateContrast(button.getCurrentTextColor(), surface);
            assertTrue(button.getText() + " — контраст " + contrast, contrast >= 4.5);
        }
        return dialog;
    }

    @Test @Config(qualifiers = "ru-night")
    public void nightRemovalActionsAreReadableAndCancelKeepsMessageAndThread() throws Exception {
        PmThreadsFragment fragment = history("service", true, message(21, false));
        View removeThread = fragment.requireView().findViewById(R.id.header).findViewById(R.id.remove);
        Request<?> historyRequest = last;
        for (View remove : new View[]{editor(fragment).removeSource, removeThread}) {
            remove.performClick();
            AlertDialog dialog = readableConfirmation();
            assertEquals(app.getString(R.string.pm_delete), dialog.getButton(DialogInterface.BUTTON_POSITIVE).getText());
            dialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
            ShadowLooper.shadowMainLooper().idle();
            assertFalse(dialog.isShowing());
            assertSame(historyRequest, last);
        }
    }

    @Test public void privateComposerIsVisibleAndUsesPeerForSentOnlyHistory() throws Exception {
        PmThreadComposerBinding form = editor(history("u-7", true, message(80, true).put("peer_id", 7)));
        assertEquals(View.VISIBLE, form.getRoot().getVisibility());
        assertEquals(View.VISIBLE, form.attach.getVisibility());
        assertEquals(View.GONE, form.secondary.getVisibility());
        assertEquals(View.VISIBLE, form.removeSource.getVisibility());
        form.input.setText("Hello");
        form.send.performClick();
        assertTrue(last.getUrl().contains("&pm_id=0&pm=12&delete=0"));
        assertTrue(last.getUrl().endsWith("&uid=7"));
        assertFalse(form.send.isEnabled());
    }

    @Test @Config(qualifiers = "ru-night")
    public void publicReplyRequiresConfirmationAndKeepsDraftOnFailure() throws Exception {
        PmThreadsFragment fragment = history("forum-25", true, message(21, false).put("target", "forum"));
        PmThreadComposerBinding form = editor(fragment);
        assertEquals(View.VISIBLE, form.secondary.getVisibility());
        assertEquals(View.GONE, form.removeSource.getVisibility());
        assertEquals(app.getString(R.string.pm_forum_reply), form.send.getContentDescription());
        assertTrue(form.privately.getText().toString().contains("Борис"));
        form.input.setText("Ответ");
        form.send.performClick();
        assertTrue(last.getUrl().endsWith("?op=25"));
        readableConfirmation().getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.shadowMainLooper().idle();
        assertTrue(last.getUrl().endsWith("?op=27"));
        String body = new String(last.getBody(), StandardCharsets.UTF_8);
        assertTrue(body.contains("target=forum") && body.contains("pm_id=21"));
        assertFalse(form.privately.isEnabled());
        deliver(new JSONObject().put("ok", false));
        assertEquals("Ответ", form.input.getText().toString());
        form.privately.performClick();
        assertTrue(last.getUrl().contains("&pm_id=21&pm=12&delete=0"));
    }

    @Test public void commentWithImageWaitsForUploadAndClearsAfterSuccess() throws Exception {
        PmThreadsFragment fragment = history("files-6E657773-12", true, message(33, false).put("target", "comment"));
        PmThreadComposerBinding form = editor(fragment);
        assertEquals(app.getString(R.string.pm_comment_reply), form.send.getContentDescription());
        PmThreadDraft draft = new ViewModelProvider(fragment).get(PmThreadDraft.class);
        PmAttachmentOwner uploads = new ViewModelProvider(activity.get()).get(PmAttachmentOwner.class);
        String account = PmDeletionQueue.currentAccountKey();
        draft.request = "picked";
        assertTrue(uploads.beginPicker("picked", account));
        assertFalse(form.send.isEnabled());
        uploads.complete("picked", account, "test.png", PmAttachmentEvent.Outcome.READY, account);
        assertTrue(form.send.isEnabled());
        assertEquals(View.VISIBLE, form.attachment.getVisibility());
        form.send.performClick();
        readableConfirmation().getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.shadowMainLooper().idle();
        String body = new String(last.getBody(), StandardCharsets.UTF_8);
        assertTrue(body.contains("target=comment") && body.contains("pm_id=33") && body.contains("test.png"));
        deliver(new JSONObject().put("ok", true));
        assertNull(draft.image);
        assertEquals(View.GONE, form.attachment.getVisibility());
        assertEquals(View.VISIBLE, form.getRoot().getVisibility());
    }

    @Test public void readOnlyHistoryHasNoComposer() throws Exception {
        assertEquals(View.GONE, editor(history("u-7", false, message(22, false))).getRoot().getVisibility());
    }

    @Test public void refreshDoesNotRedirectDraftToAnotherAuthor() throws Exception {
        JSONObject original = message(21, false).put("target", "forum");
        JSONObject newer = message(22, false).put("target", "forum").put("author", "Анна");
        PmThreadComposerBinding form = editor(history("forum-25", true, original));
        form.input.setText("Для Бориса");
        JSONObject result = new JSONObject().put("ok", true).put("writable", true).put("next", "");
        deliver(result.put("items", new JSONArray().put(newer).put(original)));
        assertTrue(form.privately.getText().toString().contains("Борис"));
        deliver(result.put("items", new JSONArray().put(newer)));
        assertFalse(form.send.isEnabled());
        assertFalse(form.privately.isEnabled());
        assertEquals("Для Бориса", form.input.getText().toString());
    }

    @Test public void replyIconSelectsSourceAndTrashConfirmsOnlyThatMessage() throws Exception {
        PmThreadsFragment fragment = history("forum-25", true,
                message(22, false).put("target", "forum").put("author", "Анна"),
                message(21, false).put("target", "forum"));
        PmThreadComposerBinding form = editor(fragment);
        assertTrue(form.privately.getText().toString().contains("Анна"));
        RecyclerView rows = fragment.requireView().findViewById(R.id.rows);
        PmThreadAdapter adapter = (PmThreadAdapter) rows.getAdapter();
        RecyclerView.ViewHolder holder = adapter.onCreateViewHolder(rows, 0);
        adapter.onBindViewHolder(holder, 1);
        holder.itemView.findViewById(R.id.reply).performClick();
        assertTrue(form.privately.getText().toString().contains("Борис"));
        form.removeNotification.performClick();
        assertTrue(last.getUrl().endsWith("?op=25"));
        readableConfirmation().getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.shadowMainLooper().idle();
        assertTrue(last.getUrl().endsWith("?op=26"));
        String body = new String(last.getBody(), StandardCharsets.UTF_8);
        assertTrue(body.contains("remove=message") && body.contains("pm_id=21"));
        adapter.onViewRecycled(holder);
    }

    @Test @Config(qualifiers = "w800dp-h640dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void inlineInputGrowsAndLeavesSpaceForHistory() throws Exception {
        PmThreadComposerBinding form = editor(history("u-7", true, message(22, false)));
        View root = form.getRoot();
        int width = View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.AT_MOST);
        int height = View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.AT_MOST);
        root.measure(width, height);
        int compact = form.input.getMeasuredWidth();
        form.input.setText(String.join("", Collections.nCopies(300, "Long text ")));
        root.measure(width, height);
        assertTrue(form.input.getMeasuredWidth() > compact);
        assertTrue(form.input.getMeasuredWidth() <= 560);
        assertTrue(root.getMeasuredHeight() < 320);
        root.measure(View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.AT_MOST), height);
        root.layout(0, 0, root.getMeasuredWidth(), root.getMeasuredHeight());
        assertTrue(form.removeSource.getRight() <= 320);
        assertTrue(form.input.getMeasuredWidth() >= 120);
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
