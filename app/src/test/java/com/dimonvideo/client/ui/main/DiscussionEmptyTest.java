/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.main;

import static org.junit.Assert.*;

import android.os.Bundle;
import android.view.View;

import androidx.fragment.app.FragmentActivity;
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
import com.dimonvideo.client.ui.forum.ForumFragmentPosts;
import com.dimonvideo.client.util.AppController;
import com.dimonvideo.client.util.pm.PmHttpTransport;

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
import org.robolectric.annotation.LooperMode;
import org.robolectric.util.ReflectionHelpers;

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

    private DiscussionEmptyBinding footer(RecyclerView rows, int position) {
        rows.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY));
        rows.layout(0, 0, 360, 640);
        return DiscussionEmptyBinding.bind(rows.findViewHolderForAdapterPosition(position).itemView);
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
        file.post.textInput.setText("Первый комментарий");
        file.post.btnSend.performClick();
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

    @Test public void closedTopicKeepsOpeningPostWithoutInvitingAReply() throws Exception {
        MainActivity.binding = ActivityMainBinding.inflate(host.get().getLayoutInflater());
        ForumFragmentPosts topic = new ForumFragmentPosts();
        Bundle args = new Bundle();
        args.putString("lid", "12");
        args.putString("state", "closed");
        topic.setArguments(args);
        topic.showNow(host.get().getSupportFragmentManager(), "topic");
        deliver(new JSONArray().put(comment().put("newtopic", 1).put("last_poster_name", "Автор")
                .put("state", "").put("pinned", 0).put("rating", 2).put("views", 0)));
        RecyclerView rows = topic.requireView().findViewById(R.id.recycler_view);
        assertEquals(2, rows.getAdapter().getItemCount());
        DiscussionEmptyBinding empty = footer(rows, 1);
        assertEquals(View.GONE, empty.emptyHint.getVisibility());
        assertNotNull(rows.findViewHolderForAdapterPosition(0).itemView.findViewById(R.id.thumbnail));
    }
}
