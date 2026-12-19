/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.pm;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.DialogInterface;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;

import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.toolbox.NoCache;
import com.dimonvideo.client.R;
import com.dimonvideo.client.adater.AdapterTabs;
import com.dimonvideo.client.databinding.ActivityMainBinding;
import com.dimonvideo.client.databinding.DiscussionEmptyBinding;
import com.dimonvideo.client.databinding.PmThreadComposerBinding;
import com.dimonvideo.client.model.FeedPm;
import com.dimonvideo.client.util.AppController;
import com.dimonvideo.client.util.SafeWindowInsets;
import com.dimonvideo.client.util.pm.PmAttachmentEvent;
import com.dimonvideo.client.util.pm.PmAttachmentOwner;
import com.dimonvideo.client.util.pm.PmDeletionQueue;
import com.dimonvideo.client.util.pm.PmHttpTransport;
import com.google.android.material.appbar.AppBarLayout;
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
import org.robolectric.shadows.ShadowPopupMenu;
import org.robolectric.util.ReflectionHelpers;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = PmThreadsTest.TestApp.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class PmThreadsTest {
    private ActivityController<Host> activity;
    private AppController app;
    private Request<?> last;
    private int requestCount;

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
                        requestCount++;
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

    @Test @Config(qualifiers = "ru-night")
    public void emptyFolderAndFiltersHaveSeparateLabelsAndNeverReplaceAnError() throws Exception {
        PmMailboxFragment mailbox = PmMailboxFragment.create(5);
        activity.get().getSupportFragmentManager().beginTransaction().add(android.R.id.content, mailbox).commitNow();
        DiscussionEmptyBinding empty = DiscussionEmptyBinding.bind(mailbox.requireView().findViewById(R.id.pmEmpty));
        TabLayout tabs = mailbox.requireView().findViewById(R.id.filters);
        JSONObject page = new JSONObject().put("ok", true).put("writable", true).put("next", "")
                .put("items", new JSONArray());
        assertEquals(View.GONE, empty.getRoot().getVisibility());
        deliver(page);
        assertEquals(View.VISIBLE, empty.getRoot().getVisibility());
        assertNotNull(empty.emptyIllustration.getDrawable());
        assertEquals("Корзина пуста", empty.emptyTitle.getText());
        assertEquals(View.VISIBLE, empty.emptyHint.getVisibility());
        tabs.selectTab(tabs.getTabAt(1));
        assertEquals(View.GONE, empty.getRoot().getVisibility());
        deliver(page);
        assertEquals("Нет служебных бесед", empty.emptyTitle.getText());
        assertEquals(View.GONE, empty.emptyHint.getVisibility());
        tabs.selectTab(tabs.getTabAt(2));
        deliver(page);
        assertEquals("Нет бесед с пользователями", empty.emptyTitle.getText());
        tabs.selectTab(tabs.getTabAt(0));
        deliver(new JSONObject().put("ok", false));
        assertEquals(View.GONE, empty.getRoot().getVisibility());
        assertEquals(View.VISIBLE, mailbox.requireView().findViewById(R.id.action).getVisibility());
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
        deliver(new JSONObject().put("ok", true).put("writable", true).put("next", "")
                .put("items", new JSONArray().put(message(21, false).put("reply", false))));
        assertEquals(View.GONE, mailbox.requireView().findViewById(R.id.composer).getVisibility());
        assertEquals(View.GONE, mailbox.requireView().findViewById(R.id.pmEmpty).getVisibility());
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
        PmThreadAdapter adapter = new PmThreadAdapter(false, item -> {}, item -> {}, item -> {});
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
        PmThreadAdapter adapter = new PmThreadAdapter(true, item -> {}, item -> {}, item -> {});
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
        PmThreadAdapter adapter = new PmThreadAdapter(true, item -> {}, item -> {}, item -> {});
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
        View actions = fragment.requireView().findViewById(R.id.threadActions);
        Request<?> historyRequest = last;
        for (int action : new int[]{R.string.pm_delete_source, R.string.pm_delete_thread}) {
            actions.performClick();
            assertTrue(ShadowPopupMenu.getLatestPopupMenu().getMenu().performIdentifierAction(action, 0));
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
        assertEquals(View.GONE, form.destination.getVisibility());
        assertEquals(View.GONE, form.replyContext.getVisibility());
        assertFalse(form.send.isEnabled());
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
        assertEquals(View.VISIBLE, form.destination.getVisibility());
        assertTrue(form.publish.isChecked());
        assertEquals(app.getString(R.string.pm_forum_reply), form.send.getContentDescription());
        assertTrue(form.recipient.getText().toString().contains("Борис"));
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
        Request<?> publicPost = last;
        form.privately.performClick();
        assertSame(publicPost, last);
        assertTrue(form.privately.isChecked());
        assertEquals(app.getString(R.string.pm_reply_privately), form.send.getContentDescription());
        form.send.performClick();
        assertTrue(last.getUrl().contains("&pm_id=21&pm=12&delete=0"));
    }

    @Test public void commentWithImageWaitsForUploadAndClearsAfterSuccess() throws Exception {
        PmThreadsFragment fragment = history("files-6E657773-12", true, message(33, false).put("target", "comment"));
        PmThreadComposerBinding form = editor(fragment);
        assertEquals(app.getString(R.string.pm_comment_reply), form.send.getContentDescription());
        PmThreadDraft draft = new ViewModelProvider(fragment).get(PmThreadDraft.class);
        PmAttachmentOwner uploads = new ViewModelProvider(activity.get()).get(PmAttachmentOwner.class);
        String account = PmDeletionQueue.currentAccountKey();
        String request = draft.beginAttachment();
        assertTrue(uploads.beginPicker(request, account));
        assertFalse(form.send.isEnabled());
        uploads.complete(request, account, "test.png", PmAttachmentEvent.Outcome.READY, account);
        assertTrue(form.send.isEnabled());
        assertEquals(View.VISIBLE, form.attachment.getVisibility());
        form.send.performClick();
        readableConfirmation().getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.shadowMainLooper().idle();
        String body = new String(last.getBody(), StandardCharsets.UTF_8);
        assertTrue(body.contains("target=comment") && body.contains("pm_id=33") && body.contains("test.png"));
        deliver(new JSONObject().put("ok", true));
        assertFalse(draft.hasImage());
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
        assertTrue(form.recipient.getText().toString().contains("Борис"));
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
        assertTrue(form.recipient.getText().toString().contains("Анна"));
        RecyclerView rows = fragment.requireView().findViewById(R.id.rows);
        PmThreadAdapter adapter = (PmThreadAdapter) rows.getAdapter();
        RecyclerView.ViewHolder holder = adapter.onCreateViewHolder(rows, 0);
        adapter.onBindViewHolder(holder, 1);
        holder.itemView.findViewById(R.id.reply).performClick();
        assertTrue(form.recipient.getText().toString().contains("Борис"));
        fragment.requireView().findViewById(R.id.threadActions).performClick();
        assertTrue(ShadowPopupMenu.getLatestPopupMenu().getMenu()
                .performIdentifierAction(R.string.pm_delete_source, 0));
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
        int width = View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY);
        int height = View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.AT_MOST);
        root.measure(width, height);
        int compact = form.input.getMeasuredHeight();
        form.input.setText(String.join("", Collections.nCopies(300, "Long text ")));
        root.measure(width, height);
        assertTrue(form.input.getMeasuredHeight() > compact);
        assertTrue(form.input.getMeasuredWidth() <= 560);
        assertTrue(root.getMeasuredHeight() < 320);
        root.measure(View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY), height);
        root.layout(0, 0, root.getMeasuredWidth(), root.getMeasuredHeight());
        assertTrue(form.send.getRight() <= 320);
        assertTrue(form.input.getMeasuredWidth() >= 180);
    }

    @Test @Config(qualifiers = "fa-rIR-w360dp-h640dp-mdpi")
    public void iranConversationMirrorsNavigationAndReplyDestinations() throws Exception {
        PmThreadsFragment fragment = history("forum", true,
                message(21, false).put("author", "Alice").put("target", "forum"));
        PmThreadComposerBinding form = editor(fragment);
        View root = fragment.requireView();
        root.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 360, 540);
        assertEquals(View.LAYOUT_DIRECTION_RTL, root.getLayoutDirection());
        assertTrue(root.findViewById(R.id.back).getLeft() > root.findViewById(R.id.latest).getLeft());
        assertTrue(form.publish.getLeft() > form.privately.getLeft());
        assertEquals("در انجمن", form.publish.getText().toString());
        assertEquals("خصوصی", form.privately.getText().toString());
        assertTrue(form.recipient.getText().toString().contains("Alice"));
        form.privately.performClick();
        assertEquals("پاسخ خصوصی", form.send.getContentDescription().toString());
    }

    @Test public void replyingInPrivateChatCanBeCancelledWithoutLosingText() throws Exception {
        PmThreadsFragment fragment = history("u-7", true, message(22, false), message(21, false));
        PmThreadComposerBinding form = editor(fragment);
        RecyclerView rows = fragment.requireView().findViewById(R.id.rows);
        PmThreadAdapter adapter = (PmThreadAdapter) rows.getAdapter();
        RecyclerView.ViewHolder holder = adapter.onCreateViewHolder(rows, 0);
        adapter.onBindViewHolder(holder, 1);
        holder.itemView.findViewById(R.id.reply).performClick();
        assertEquals(View.VISIBLE, form.replyContext.getVisibility());
        form.input.setText("Draft");
        form.cancelReply.performClick();
        assertEquals(View.GONE, form.replyContext.getVisibility());
        assertEquals("Draft", form.input.getText().toString());
        form.send.performClick();
        assertTrue(last.getUrl().contains("&pm_id=22&pm=12"));
        adapter.onViewRecycled(holder);
    }

    @Test public void copyingPrivateMessageHidesTextFromClipboardPreview() throws Exception {
        PmThreadsFragment fragment = history("u-7", true, message(22, false));
        RecyclerView rows = fragment.requireView().findViewById(R.id.rows);
        PmThreadAdapter adapter = (PmThreadAdapter) rows.getAdapter();
        PmThreadAdapter.Bubble holder = (PmThreadAdapter.Bubble) adapter.onCreateViewHolder(rows, 0);
        adapter.onBindViewHolder(holder, 0);
        holder.view.body.setText("Личное сообщение");
        holder.view.messageActions.performClick();
        assertTrue(ShadowPopupMenu.getLatestPopupMenu().getMenu()
                .performIdentifierAction(R.string.pm_copy_text, 0));
        ClipData clip = activity.get().getSystemService(ClipboardManager.class).getPrimaryClip();
        assertEquals("Личное сообщение", clip.getItemAt(0).getText().toString());
        assertTrue(clip.getDescription().getExtras().getBoolean(ClipDescription.EXTRA_IS_SENSITIVE));
        adapter.onViewRecycled(holder);
    }

    @Test public void removingImageKeepsTextAndDoesNotSubmit() throws Exception {
        PmThreadsFragment fragment = history("u-7", true, message(22, false));
        PmThreadComposerBinding form = editor(fragment);
        PmThreadDraft draft = new ViewModelProvider(fragment).get(PmThreadDraft.class);
        PmAttachmentOwner owner = new ViewModelProvider(activity.get()).get(PmAttachmentOwner.class);
        String account = PmDeletionQueue.currentAccountKey();
        form.input.setText("Draft");
        String request = draft.beginAttachment();
        assertTrue(owner.beginPicker(request, account));
        owner.complete(request, account, "photo.png", PmAttachmentEvent.Outcome.READY, account);
        assertEquals(View.VISIBLE, form.attachment.getVisibility());
        form.detach.performClick();
        assertFalse(draft.hasImage());
        assertEquals(View.GONE, form.attachment.getVisibility());
        assertEquals("Draft", form.input.getText().toString());
        assertTrue(last.getUrl().endsWith("?op=25"));
    }

    @Test public void shortcutRestoredWhenLeavingHistoryIncludingAfterPause() throws Exception {
        View shortcut = new View(activity.get());
        shortcut.setId(R.id.pmShortcut);
        activity.get().addContentView(shortcut, new android.view.ViewGroup.LayoutParams(48, 48));
        PmThreadsFragment fragment = history("u-7", true, message(22, false));
        assertEquals(View.GONE, shortcut.getVisibility());
        activity.pause().resume();
        assertEquals(View.GONE, shortcut.getVisibility());
        PmMailboxFragment mailbox = (PmMailboxFragment) fragment.getParentFragment();
        mailbox.closeHistory();
        mailbox.getChildFragmentManager().executePendingTransactions();
        assertEquals(View.VISIBLE, shortcut.getVisibility());
    }

    @Test @Config(sdk = {35, 37}, qualifiers = "ru-w360dp-h640dp-night-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void historyFitsBelowToolbarAndAboveNavigationAndKeyboard() throws Exception {
        ActivityMainBinding main = ActivityMainBinding.inflate(activity.get().getLayoutInflater());
        FrameLayout root = main.getRoot();
        activity.get().setContentView(root);
        SafeWindowInsets.apply(activity.get().getWindow(), root);
        PmMailboxFragment mailbox = PmMailboxFragment.create(0);
        Fragment tabs = new Fragment(R.layout.fragment_tabs);
        activity.get().getSupportFragmentManager().beginTransaction().add(R.id.nav_host_fragment, tabs).commitNow();
        AdapterTabs pages = new AdapterTabs(tabs.getChildFragmentManager(), tabs.getLifecycle());
        pages.addFragment(mailbox);
        ViewPager2 pager = tabs.requireView().findViewById(R.id.view_pager);
        pager.setAdapter(pages);
        root.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 360, 640);
        mailbox.openHistory("forum-25", "Тема");
        mailbox.getChildFragmentManager().executePendingTransactions();
        for (int i = 0; i < 200 && !last.getUrl().endsWith("?op=25"); i++) {
            Thread.sleep(10);
            ShadowLooper.shadowMainLooper().idle();
        }
        assertTrue(last.getUrl().endsWith("?op=25"));
        deliver(new JSONObject().put("ok", true).put("writable", true).put("next", "")
                .put("items", new JSONArray().put(message(21, false).put("target", "forum"))));
        PmThreadComposerBinding form = PmThreadComposerBinding.bind(root.findViewById(R.id.composer));
        assertEquals(View.VISIBLE, form.getRoot().getVisibility());
        for (int ime : new int[]{0, 300, 370, 0}) {
            ViewCompat.dispatchApplyWindowInsets(root, new WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, 24, 0, 48))
                    .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, ime)).build());
            root.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 360, 640);
            Rect bounds = new Rect();
            for (View control : new View[]{form.input, form.send, form.getRoot()}) {
                control.getDrawingRect(bounds);
                root.offsetDescendantRectToMyCoords(control, bounds);
                assertTrue(ime + " " + bounds, bounds.height() >= 48);
                assertTrue(bounds.toString(), bounds.bottom <= 640 - Math.max(48, ime));
            }
            assertEquals(640 - Math.max(48, ime), bounds.bottom);
        }
        mailbox.closeHistory();
        mailbox.getChildFragmentManager().executePendingTransactions();
        AppBarLayout.LayoutParams params = (AppBarLayout.LayoutParams) main.appBarMain.toolbar.getLayoutParams();
        assertTrue(params.getScrollFlags() != 0);
    }

    @Test @Config(qualifiers = "ru-w360dp-h640dp-night-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void publicReplyWithImageFitsAboveKeyboardAndGrowsAgain() throws Exception {
        PmThreadsFragment fragment = history("forum", true, message(21, false).put("target", "forum"));
        PmThreadComposerBinding form = editor(fragment);
        form.privately.performClick();
        form.input.setText(String.join("", Collections.nCopies(40, "Длинный ответ ")));
        PmThreadDraft draft = new ViewModelProvider(fragment).get(PmThreadDraft.class);
        PmAttachmentOwner owner = new ViewModelProvider(activity.get()).get(PmAttachmentOwner.class);
        String account = PmDeletionQueue.currentAccountKey();
        String request = draft.beginAttachment();
        assertTrue(owner.beginPicker(request, account));
        owner.complete(request, account, "photo.png", PmAttachmentEvent.Outcome.READY, account);
        android.view.ViewGroup root = (android.view.ViewGroup) fragment.requireView();
        for (int height : new int[]{640, 226, 640}) {
            root.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 360, height);
            android.graphics.Rect button = new android.graphics.Rect();
            form.send.getDrawingRect(button);
            root.offsetDescendantRectToMyCoords(form.send, button);
            assertTrue(button.bottom <= height && button.right <= 360);
            assertTrue(button.height() >= 48 && button.width() >= 48);
            assertEquals(height == 226 ? 1 : 5, form.input.getMaxLines());
            assertTrue(form.privately.isChecked());
            assertTrue(form.send.isEnabled());
        }
    }

    private RecyclerView conversations(int unread, boolean writable) throws Exception {
        PmMailboxFragment mailbox = PmMailboxFragment.create(2);
        activity.get().getSupportFragmentManager().beginTransaction().add(android.R.id.content, mailbox).commitNow();
        JSONObject card = new JSONObject().put("thread", "thanks").put("kind", "thanks")
                .put("title", "Благодарности").put("time", 123).put("outgoing", false)
                .put("preview", "Спасибо").put("unread", unread);
        deliver(new JSONObject().put("ok", true).put("writable", writable).put("next", "")
                .put("items", new JSONArray().put(card)));
        RecyclerView rows = mailbox.requireView().findViewById(R.id.rows);
        rows.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.EXACTLY));
        rows.layout(0, 0, 360, 500);
        return rows;
    }

    private PmThreadSwipes swipes(RecyclerView rows) {
        ItemTouchHelper helper = (ItemTouchHelper) rows.getItemDecorationAt(0);
        return ReflectionHelpers.getField(helper, "mCallback");
    }

    private void acknowledge() {
        ReflectionHelpers.callInstanceMethod(last, "deliverResponse",
                ReflectionHelpers.ClassParameter.from(String.class, "[]"));
    }

    private void swipeCard(RecyclerView rows, boolean toRight) {
        View row = rows.findViewHolderForAdapterPosition(0).itemView;
        long start = SystemClock.uptimeMillis();
        int y = (row.getTop() + row.getBottom()) / 2;
        for (int step = 0; step <= 8; step++) {
            float x = rows.getWidth() * (0.18f + 0.08f * (toRight ? step : 8 - step));
            int action = step == 0 ? MotionEvent.ACTION_DOWN
                    : step == 8 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE;
            MotionEvent event = MotionEvent.obtain(start, start + step * 20L, action, x, y, 0);
            rows.dispatchTouchEvent(event);
            event.recycle();
        }
        ShadowLooper.shadowMainLooper().idleFor(600, TimeUnit.MILLISECONDS);
        // ItemTouchHelper applies the final translation when the list draws.
        rows.draw(new android.graphics.Canvas());
    }

    @Test @Config(qualifiers = "w360dp-h640dp-mdpi")
    public void rightSideSwipeConfirmsDeletionOfThreadAndCancelRestoresRow() throws Exception {
        RecyclerView rows = conversations(0, true);
        RecyclerView.ViewHolder card = rows.findViewHolderForAdapterPosition(0);
        PmThreadSwipes swipe = swipes(rows);
        assertEquals(ItemTouchHelper.LEFT, swipe.getSwipeDirs(rows, card));
        Request<?> request = last;
        swipeCard(rows, false);
        assertSame(request, last);
        readableConfirmation().getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
        ShadowLooper.shadowMainLooper().idle();
        assertSame(request, last);
        assertEquals(1, rows.getAdapter().getItemCount());
        assertEquals(0f, rows.findViewHolderForAdapterPosition(0).itemView.getTranslationX(), 0.1f);
        swipeCard(rows, false);
        readableConfirmation().getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.shadowMainLooper().idle();
        assertTrue(last.getUrl().endsWith("?op=26"));
        String body = new String(last.getBody(), StandardCharsets.UTF_8);
        assertTrue(body.contains("remove=thread") && body.contains("thread=thanks") && body.contains("folder=2"));
        assertFalse(body.contains("pm_id="));
    }

    @Test @Config(qualifiers = "w360dp-h640dp-mdpi")
    public void leftSideSwipeReadsOnlyUnreadIncomingAcrossPagesWithoutPrompt() throws Exception {
        RecyclerView rows = conversations(2, true);
        RecyclerView.ViewHolder card = rows.findViewHolderForAdapterPosition(0);
        PmThreadSwipes swipe = swipes(rows);
        assertEquals(ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT, swipe.getSwipeDirs(rows, card));
        swipeCard(rows, true);
        assertEquals(0f, rows.findViewHolderForAdapterPosition(0).itemView.getTranslationX(), 0.1f);
        assertEquals(0, swipe.getSwipeDirs(rows, card));
        assertNull(ShadowDialog.getLatestDialog());
        assertTrue(last.getUrl().endsWith("?op=25"));
        String fields = new String(last.getBody(), StandardCharsets.UTF_8);
        assertTrue(fields.contains("thread=thanks") && fields.contains("folder=2"));
        JSONObject first = message(21, false).put("unread", true);
        deliver(new JSONObject().put("ok", true).put("writable", true).put("next", "older")
                .put("items", new JSONArray().put(message(23, true).put("unread", true))
                        .put(message(22, false)).put(first)));
        assertTrue(new String(last.getBody(), StandardCharsets.UTF_8).contains("before=older"));
        deliver(new JSONObject().put("ok", true).put("writable", true).put("next", "")
                .put("items", new JSONArray().put(first).put(message(18, false).put("unread", true))));
        assertTrue(last.getUrl().endsWith("&pm_id=21&pm=11"));
        acknowledge();
        assertTrue(last.getUrl().endsWith("&pm_id=18&pm=11"));
        int beforeRefresh = requestCount;
        acknowledge();
        assertTrue(last.getUrl().endsWith("?op=24"));
        assertEquals(1, rows.getAdapter().getItemCount());
        deliver(new JSONObject().put("ok", true).put("writable", true).put("next", "").put("pm_unread", 4)
                .put("items", new JSONArray()));
        assertEquals(4, app.isPmUnread());
        assertEquals(beforeRefresh + 1, requestCount);
    }

    @Test public void readFallsBackToLegacyBadgeOnlyWhenMissingFromList() throws Exception {
        RecyclerView rows = conversations(1, true);
        swipes(rows).onSwiped(rows.findViewHolderForAdapterPosition(0), ItemTouchHelper.RIGHT);
        deliver(new JSONObject().put("ok", true).put("writable", true).put("next", "")
                .put("items", new JSONArray().put(message(21, false).put("unread", true))));
        int beforeRefresh = requestCount;
        acknowledge();
        assertTrue(last.getUrl().endsWith("?op=24"));
        deliver(new JSONObject().put("ok", true).put("writable", true).put("next", "")
                .put("items", new JSONArray()));
        assertEquals(beforeRefresh + 2, requestCount);
        assertTrue(last.getUrl().startsWith(com.dimonvideo.client.Config.CHECK_AUTH_URL));
        deliver(new JSONObject().put("state", 1).put("user_id", 9).put("pm_unread", 3));
        assertEquals(3, app.isPmUnread());
    }

    @Test public void repeatedCursorRecoversWithoutMarkingAnythingLocally() throws Exception {
        RecyclerView rows = conversations(2, true);
        swipes(rows).onSwiped(rows.findViewHolderForAdapterPosition(0), ItemTouchHelper.RIGHT);
        JSONObject page = new JSONObject().put("ok", true).put("writable", true).put("next", "duplicate")
                .put("items", new JSONArray().put(message(12, false)));
        deliver(page);
        deliver(page);
        assertTrue(last.getUrl().endsWith("?op=24"));
        assertEquals(1, rows.getAdapter().getItemCount());
    }

    @Test public void readOnlyCardHasNoSwipeActions() throws Exception {
        RecyclerView rows = conversations(2, false);
        assertEquals(0, swipes(rows).getSwipeDirs(rows, rows.findViewHolderForAdapterPosition(0)));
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
