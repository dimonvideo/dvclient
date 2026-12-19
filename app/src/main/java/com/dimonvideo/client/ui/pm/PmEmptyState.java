/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.pm;

import android.view.View;

import com.dimonvideo.client.R;
import com.dimonvideo.client.databinding.DiscussionEmptyBinding;

/** Пустая вкладка или история не означает, что во всей папке нет сообщений. */
final class PmEmptyState {
    private PmEmptyState() { }

    static void show(DiscussionEmptyBinding view, int folder, boolean conversations, int filter) {
        int title = conversations ? R.string.pm_empty_threads : R.string.pm_empty_messages;
        int hint = 0;
        if (filter == 1) title = R.string.pm_empty_service;
        else if (filter == 2) title = R.string.pm_empty_users;
        else {
            switch (folder) {
                case 0: hint = R.string.pm_empty_inbox_hint; break;
                case 1: hint = R.string.pm_empty_sent_hint; break;
                case 2: hint = R.string.pm_empty_archive_hint; break;
                case 3: hint = R.string.pm_empty_outgoing_hint; break;
                case 5:
                    title = R.string.pm_empty_trash;
                    hint = R.string.pm_empty_trash_hint;
                    break;
            }
        }
        view.emptyTitle.setText(title);
        if (hint != 0) view.emptyHint.setText(hint);
        view.emptyHint.setVisibility(hint == 0 ? View.GONE : View.VISIBLE);
        view.getRoot().setVisibility(View.VISIBLE);
    }
}
