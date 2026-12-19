/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.adater;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.recyclerview.widget.RecyclerView;

import com.dimonvideo.client.R;
import com.dimonvideo.client.databinding.DiscussionEmptyBinding;

/** Заглушка прокручивается вместе со списком, в теме остаётся под первым сообщением. */
public final class DiscussionFooter extends RecyclerView.Adapter<DiscussionFooter.Holder> {
    private final int title;
    private final boolean invite;
    private boolean visible;

    public DiscussionFooter(@StringRes int title, boolean invite) {
        this.title = title;
        this.invite = invite;
    }

    public void setVisible(boolean show) {
        if (visible == show) return;
        visible = show;
        if (show) notifyItemInserted(0);
        else notifyItemRemoved(0);
    }

    @Override public int getItemCount() { return visible ? 1 : 0; }

    @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        return new Holder(DiscussionEmptyBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override public void onBindViewHolder(@NonNull Holder holder, int position) {
        holder.view.emptyTitle.setText(title);
        holder.view.emptyHint.setText(R.string.discussion_first);
        holder.view.emptyHint.setVisibility(invite ? View.VISIBLE : View.GONE);
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final DiscussionEmptyBinding view;

        Holder(DiscussionEmptyBinding view) {
            super(view.getRoot());
            this.view = view;
        }
    }
}
