/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.main;

import static org.junit.Assert.*;

import android.graphics.Rect;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;

import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.VolleyError;
import com.android.volley.toolbox.NoCache;
import com.dimonvideo.client.MainActivity;
import com.dimonvideo.client.R;
import com.dimonvideo.client.databinding.ActivityMainBinding;
import com.dimonvideo.client.databinding.CommentsListBinding;
import com.dimonvideo.client.databinding.DiscussionEmptyBinding;
import com.dimonvideo.client.databinding.PmThreadComposerBinding;
import com.dimonvideo.client.ui.DiscussionComposer;
import com.dimonvideo.client.ui.forum.ForumFragmentPosts;
import com.dimonvideo.client.util.AppController;
import com.dimonvideo.client.util.pm.PmAttachmentEvent;
import com.dimonvideo.client.util.pm.PmAttachmentOwner;
import com.dimonvideo.client.util.pm.PmDeletionQueue;
import com.dimonvideo.client.util.pm.PmHttpTransport;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import org.greenrobot.eventbus.EventBus;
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
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.util.ReflectionHelpers;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "ru-night", application = DiscussionEmptyTest.TestApp.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class DiscussionEmptyTest {
    private ActivityController<Host> host;
    private TestApp app;
    private Request<?> send;

    public static class TestApp extends AppController {
        Request<?> page;
        @Override public void onCreate() {
            ReflectionHelpers.setStaticField(AppController.class, "sInstance", this);
        }
        @Override public <T> void addToRequestQueue(Request<T> request) { page = request; }
    }

    public static class Host extends FragmentActivity {
        @Override protected void onCreate(Bundle state) {
            setTheme(R.style.AppTheme);
            super.onCreate(state);
        }
    }

    @Before public void setup() {
        host = Robolectric.buildActivity(Host.class).setup();
        app = (TestApp) AppController.getInstance();
        app.getSharedPreferences().edit().clear().putInt("auth_state", 1).putInt("user_id", 9)
                .putString("dvc_login", "sample").putString("dvc_password", "sample_pass").commit();
        ReflectionHelpers.setStaticField(PmHttpTransport.class, "requestQueue",
                new RequestQueue(new NoCache(), request -> null) {
                    @Override public <T> Request<T> add(Request<T> request) {
                        send = request;
                        return request;
                    }
                });
    }

    @After public void close() {
        host.pause().stop().destroy();
        MainActivity.binding = null;
        EventBus.getDefault().removeAllStickyEvents();
        ReflectionHelpers.setStaticField(PmHttpTransport.class, "requestQueue", null);
    }

    private void deliver(JSONArray response) {
        ReflectionHelpers.callInstanceMethod(app.page, "deliverResponse",
                ReflectionHelpers.ClassParameter.from(Object.class, response));
    }

    private View row(RecyclerView rows, int position) {
        rows.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY));
        rows.layout(0, 0, 360, 640);
        return rows.findViewHolderForAdapterPosition(position).itemView;
    }

    private DiscussionEmptyBinding footer(RecyclerView rows, int position) {
        return DiscussionEmptyBinding.bind(row(rows, position));
    }

    private JSONObject comment() throws Exception {
        return new JSONObject().put("topic_id", 71).put("lid", 0).put("post_id", 12)
                .put("image", "/avatar").put("title", "Файл").put("text", "Комментарий")
                .put("user", "Автор").put("category", "Ранг").put("date", "Сегодня")
                .put("razdel", "articles").put("time", 123).put("min", 0);
    }

    private CommentsListBinding file() {
        MainFragmentCommentsFile file = new MainFragmentCommentsFile();
        Bundle args = new Bundle();
        args.putString("lid", "12");
        args.putString("razdel", "articles");
        args.putString("file_link", "https://localhost/?min=");
        file.setArguments(args);
        file.showNow(host.get().getSupportFragmentManager(), "file");
        return CommentsListBinding.bind(file.requireView());
    }

    @Test public void apiPlaceholderIsReplacedAndFirstCommentLoadsAfterAcknowledgement() throws Exception {
        CommentsListBinding file = file();
        RecyclerView rows = file.recyclerView;
        assertEquals(0, rows.getAdapter().getItemCount());
        deliver(new JSONArray().put(new JSONObject().put("topic_id", 0).put("lid", 12)));
        DiscussionEmptyBinding empty = footer(rows, 0);
        assertEquals("Обсуждения пока нет", empty.emptyTitle.getText());
        assertEquals("Будьте первым!", empty.emptyHint.getText());
        assertEquals(View.VISIBLE, empty.emptyHint.getVisibility());
        Request<?> original = app.page;
        file.composer.input.setText("Первый комментарий");
        file.composer.send.performClick();
        assertSame(original, app.page);
        ReflectionHelpers.callInstanceMethod(send, "deliverResponse",
                ReflectionHelpers.ClassParameter.from(String.class, "[{\"state\":1}]"));
        assertNotSame(original, app.page);
        assertEquals(0, rows.getAdapter().getItemCount());
        deliver(new JSONArray().put(comment()));
        assertEquals(1, rows.getAdapter().getItemCount());
        assertEquals(1, CommentList.parse(new JSONArray().put(comment()), null).size());
    }

    @Test public void emptySectionHasNoInvitationAndAnErrorIsNotAnEmptyPage() {
        MainFragmentCommentsTab tab = new MainFragmentCommentsTab();
        host.get().getSupportFragmentManager().beginTransaction().add(android.R.id.content, tab).commitNow();
        RecyclerView rows = tab.requireView().findViewById(R.id.recycler_view);
        deliver(new JSONArray());
        DiscussionEmptyBinding empty = footer(rows, 0);
        assertEquals("Комментариев не найдено", empty.emptyTitle.getText());
        assertEquals(View.GONE, empty.emptyHint.getVisibility());
        CommentsListBinding file = file();
        app.page.deliverError(new VolleyError());
        assertEquals(0, file.recyclerView.getAdapter().getItemCount());
        assertEquals(View.VISIBLE, file.emptyView.getVisibility());
    }

    private CommentsListBinding topic(String state) throws Exception {
        MainActivity.binding = ActivityMainBinding.inflate(host.get().getLayoutInflater());
        ForumFragmentPosts topic = new ForumFragmentPosts();
        Bundle args = new Bundle();
        args.putString("lid", "12");
        args.putString("state", state);
        topic.setArguments(args);
        topic.showNow(host.get().getSupportFragmentManager(), "topic");
        deliver(new JSONArray().put(comment().put("newtopic", 1).put("last_poster_name", "Автор")
                .put("state", "").put("pinned", 0).put("rating", 2).put("views", 0)));
        return CommentsListBinding.bind(topic.requireView());
    }

    @Test public void closedTopicKeepsOpeningPostWithoutInvitingAReply() throws Exception {
        CommentsListBinding topic = topic("closed");
        assertEquals(View.GONE, topic.composer.getRoot().getVisibility());
        RecyclerView rows = topic.recyclerView;
        assertEquals(2, rows.getAdapter().getItemCount());
        DiscussionEmptyBinding empty = footer(rows, 1);
        assertEquals(View.GONE, empty.emptyHint.getVisibility());
        assertNotNull(rows.findViewHolderForAdapterPosition(0).itemView.findViewById(R.id.thumbnail));
    }

    private String body() throws Exception {
        return URLDecoder.decode(new String(send.getBody(), StandardCharsets.UTF_8), "UTF-8");
    }

    @Test public void forumReplyKeepsDraftAndMentionsAuthorOnceAfterRetry() throws Exception {
        CommentsListBinding topic = topic("open");
        PmThreadComposerBinding editor = topic.composer;
        assertEquals("Ваш ответ", editor.input.getHint());
        assertEquals("Ответить на форуме", editor.send.getContentDescription());
        assertEquals(View.GONE, editor.destination.getVisibility());
        editor.input.setText("   ");
        assertFalse(editor.send.isEnabled());
        editor.input.setText("Согласен");
        View post = row(topic.recyclerView, 0);
        post.findViewById(R.id.reply).performClick();
        assertEquals("В ответ · Автор", editor.recipient.getText());
        assertEquals("Комментарий", editor.preview.getText().toString());
        editor.cancelReply.performClick();
        assertEquals(View.GONE, editor.replyContext.getVisibility());
        assertEquals("Согласен", editor.input.getText().toString());
        post.performClick();
        Request<?> page = app.page;
        editor.send.performClick();
        Request<?> initial = send;
        assertTrue(send.getUrl().contains("&pm_id=12&pm=12&delete=2&"));
        assertTrue(body().contains("pm_text=[b]Автор[/b], Согласен"));
        assertFalse(editor.send.isEnabled());
        editor.send.performClick();
        assertSame(initial, send);
        send.deliverError(new VolleyError());
        assertSame(page, app.page);
        assertEquals("Согласен", editor.input.getText().toString());
        assertTrue(editor.send.isEnabled());
        editor.send.performClick();
        assertTrue(body().contains("pm_text=[b]Автор[/b], Согласен"));
        ReflectionHelpers.callInstanceMethod(send, "deliverResponse",
                ReflectionHelpers.ClassParameter.from(String.class, "[{\"state\":1}]"));
        assertNotSame(page, app.page);
        assertEquals("", editor.input.getText().toString());
        assertEquals(View.GONE, editor.replyContext.getVisibility());
    }

    @Test public void commentAttachmentAndReplyBelongToTheirOwnSheet() throws Exception {
        CommentsListBinding file = file();
        deliver(new JSONArray().put(comment()));
        PmThreadComposerBinding editor = file.composer;
        assertEquals("Отправить как комментарий", editor.send.getContentDescription());
        row(file.recyclerView, 0).findViewById(R.id.reply).performClick();
        assertEquals("В ответ · Автор", editor.recipient.getText());
        editor.input.setText("Спасибо!");
        DiscussionComposer.Draft draft = new ViewModelProvider(host.get().getSupportFragmentManager()
                .findFragmentByTag("file")).get(DiscussionComposer.Draft.class);
        PmAttachmentOwner uploads = new ViewModelProvider(host.get()).get(PmAttachmentOwner.class);
        String account = PmDeletionQueue.currentAccountKey();
        String request = draft.beginAttachment();
        assertTrue(uploads.beginPicker(request, account));
        assertFalse(editor.send.isEnabled());
        assertEquals(View.VISIBLE, editor.attachment.getVisibility());
        uploads.complete(request, account, "photo.png", PmAttachmentEvent.Outcome.READY, account);
        editor.send.performClick();
        assertTrue(send.getUrl().contains("&pm_id=12&pm=12&delete=20&razdel=articles&"));
        assertTrue(body().contains("pm_text=[b]Автор[/b], Спасибо!"));
        assertTrue(body().contains("photo.png"));
        send.deliverError(new VolleyError());
        assertEquals(View.VISIBLE, editor.detach.getVisibility());
        editor.detach.performClick();
        assertEquals(View.GONE, editor.attachment.getVisibility());
        assertEquals("Спасибо!", editor.input.getText().toString());
        editor.cancelReply.performClick();
        editor.send.performClick();
        assertEquals("pm_text=Спасибо!&", body());
    }

    @Test public void openingACommentFromSectionKeepsReplyInTheFile() throws Exception {
        MainFragmentCommentsTab tab = new MainFragmentCommentsTab();
        host.get().getSupportFragmentManager().beginTransaction().add(android.R.id.content, tab).commitNow();
        deliver(new JSONArray().put(comment()));
        View item = row(tab.requireView().findViewById(R.id.recycler_view), 0);
        assertEquals(View.GONE, item.findViewById(R.id.reply).getVisibility());
        item.performClick();
        host.get().getSupportFragmentManager().executePendingTransactions();
        assertTrue(app.page.getUrl().contains("articles&lid=12&min=1"));
        assertNotNull(host.get().getSupportFragmentManager().findFragmentByTag("MainFragmentCommentsFile"));
    }

    @Test public void draftAndAuthorSurviveRecreationUntilTheServerAcknowledges() throws Exception {
        CommentsListBinding file = file();
        deliver(new JSONArray().put(comment()));
        row(file.recyclerView, 0).performClick();
        file.composer.input.setText("Черновик");
        file.composer.send.performClick();
        Request<?> pending = send;
        host.recreate();
        PmThreadComposerBinding restored = CommentsListBinding.bind(host.get().getSupportFragmentManager()
                .findFragmentByTag("file").requireView()).composer;
        assertEquals("Черновик", restored.input.getText().toString());
        assertEquals("В ответ · Автор", restored.recipient.getText());
        assertFalse(restored.send.isEnabled());
        assertSame(pending, send);
        ReflectionHelpers.callInstanceMethod(pending, "deliverResponse",
                ReflectionHelpers.ClassParameter.from(String.class, "[{\"state\":1}]"));
        assertEquals("", restored.input.getText().toString());
        assertEquals(View.GONE, restored.replyContext.getVisibility());
    }

    @Test @Config(qualifiers = "fa-rIR-w360dp-h640dp-mdpi")
    public void forumUsesPersianLabelsAndMirrorsComposer() throws Exception {
        CommentsListBinding topic = topic("open");
        ViewGroup root = topic.getRoot();
        root.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 360, 640);
        PmThreadComposerBinding editor = topic.composer;
        assertEquals("پاسخ شما", editor.input.getHint());
        assertEquals(View.LAYOUT_DIRECTION_RTL, editor.getRoot().getLayoutDirection());
        Rect send = new Rect(), attach = new Rect();
        editor.send.getDrawingRect(send);
        editor.attach.getDrawingRect(attach);
        root.offsetDescendantRectToMyCoords(editor.send, send);
        root.offsetDescendantRectToMyCoords(editor.attach, attach);
        assertTrue(send.right < attach.left);
    }

    @Test public void guestsAndReadOnlyUsersCannotPublish() throws Exception {
        app.getSharedPreferences().edit().putInt("auth_state", 0).commit();
        assertEquals(View.GONE, file().composer.getRoot().getVisibility());
        app.getSharedPreferences().edit().putInt("auth_state", 1).putString("dvc_login", "Read_only").commit();
        assertEquals(View.GONE, topic("open").composer.getRoot().getVisibility());
    }

    @Test @Config(sdk = {35, 37}, qualifiers = "ru-w360dp-h640dp-night-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void replyStaysBelowListAndAboveKeyboardInExpandedSheet() throws Exception {
        CommentsListBinding file = file();
        deliver(new JSONArray().put(comment()));
        PmThreadComposerBinding editor = file.composer;
        row(file.recyclerView, 0).findViewById(R.id.reply).performClick();
        editor.input.setText(String.join("", Collections.nCopies(32, "Длинный ответ ")));
        MainFragmentCommentsFile fragment = (MainFragmentCommentsFile) host.get()
                .getSupportFragmentManager().findFragmentByTag("file");
        BottomSheetDialog dialog = (BottomSheetDialog) fragment.requireDialog();
        assertEquals(BottomSheetBehavior.STATE_EXPANDED, dialog.getBehavior().getState());
        ViewGroup root = dialog.findViewById(android.R.id.content);
        for (int ime : new int[]{0, 300, 370, 0}) {
            ViewCompat.dispatchApplyWindowInsets(root, new WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, 24, 0, 48))
                    .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, ime)).build());
            root.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 360, 640);
            Rect bounds = new Rect();
            for (View control : new View[]{editor.input, editor.send, editor.getRoot()}) {
                control.getDrawingRect(bounds);
                root.offsetDescendantRectToMyCoords(control, bounds);
                assertTrue(ime + " " + bounds, bounds.height() >= 48);
                assertTrue(bounds.toString(), bounds.bottom <= 640 - Math.max(48, ime));
            }
            assertEquals(640 - Math.max(48, ime), bounds.bottom);
            assertEquals(file.recyclerView.getHeight() + file.header.getHeight(), editor.getRoot().getTop());
        }
    }
}
