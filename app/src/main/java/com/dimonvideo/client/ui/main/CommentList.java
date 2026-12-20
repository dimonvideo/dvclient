/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.main;

import android.annotation.SuppressLint;
import android.view.View;
import android.widget.TextView;

import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.android.volley.toolbox.JsonArrayRequest;
import com.dimonvideo.client.Config;
import com.dimonvideo.client.R;
import com.dimonvideo.client.adater.AdapterComments;
import com.dimonvideo.client.adater.DiscussionFooter;
import com.dimonvideo.client.model.FeedForum;
import com.dimonvideo.client.util.AppController;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Одинаково обрабатывает пустую страницу API в ленте раздела и у отдельного материала. */
final class CommentList {
    private final List<FeedForum> items = new ArrayList<>();
    private final RecyclerView rows;
    private final TextView error;
    private final String fileTitle;
    private final AdapterComments adapter;
    private final DiscussionFooter empty;
    private JsonArrayRequest request;

    CommentList(RecyclerView rows, TextView error, String fileTitle, DiscussionFooter empty,
                Consumer<FeedForum> select, boolean showReply) {
        this.rows = rows;
        this.error = error;
        this.fileTitle = fileTitle;
        this.empty = empty;
        adapter = new AdapterComments(items, rows.getContext(), select, showReply);
        rows.setAdapter(new ConcatAdapter(adapter, empty));
    }

    boolean canLoadMore() {
        return request == null && !items.isEmpty();
    }

    @SuppressLint("NotifyDataSetChanged")
    void load(String url, boolean first, Runnable finished) {
        if (request != null) request.cancel();
        if (first) {
            empty.setVisible(false);
            error.setVisibility(View.GONE);
        }
        request = AppController.getInstance().siteSession().read(url, response -> {
            request = null;
            finished.run();
            List<FeedForum> page;
            try {
                page = parse(response, fileTitle);
            } catch (JSONException malformed) {
                showError();
                return;
            }
            if (first) {
                items.clear();
                rows.scrollToPosition(0);
            }
            items.addAll(page);
            adapter.notifyDataSetChanged();
            empty.setVisible(items.isEmpty());
        }, failure -> {
            request = null;
            finished.run();
            showError();
        });
        AppController.getInstance().addToRequestQueue(request);
    }

    private void showError() {
        if (!items.isEmpty()) return;
        error.setText(R.string.error_network);
        error.setVisibility(View.VISIBLE);
    }

    void close() {
        if (request != null) request.cancel();
        rows.setAdapter(null);
    }

    static List<FeedForum> parse(JSONArray response, String fileTitle) throws JSONException {
        List<FeedForum> items = new ArrayList<>();
        for (int i = 0; i < response.length(); i++) {
            JSONObject json = response.getJSONObject(i);
            // У служебной записи API «Комментариев еще нет» нулевой topic_id.
            // lid у настоящих комментариев в ленте раздела тоже бывает нулевым.
            if (json.getInt(Config.TAG_TOPIC_ID) == 0) continue;
            FeedForum item = new FeedForum();
            item.setImageUrl(json.getString(Config.TAG_IMAGE_URL));
            item.setTitle(fileTitle != null ? fileTitle : json.getString(Config.TAG_TITLE));
            item.setText(json.getString(Config.TAG_TEXT));
            item.setDate(json.getString(Config.TAG_DATE));
            item.setUser(json.getString(Config.TAG_USER));
            item.setCategory(json.getString(Config.TAG_CATEGORY));
            item.setState(json.getString(Config.TAG_RAZDEL));
            item.setRazdel(json.getString(Config.TAG_RAZDEL));
            item.setTime(json.getLong(Config.TAG_TIME));
            item.setId(json.getInt(Config.TAG_ID));
            item.setPost_id(json.getInt(Config.TAG_POST_ID));
            item.setMin(json.getInt(Config.TAG_MIN));
            items.add(item);
        }
        return items;
    }
}
