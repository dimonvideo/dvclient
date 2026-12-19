/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui;

import android.os.Bundle;
import android.text.Html;
import android.text.TextUtils;
import android.view.View;
import android.view.inputmethod.InputMethodManager;

import androidx.annotation.Nullable;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.ViewModelProvider;

import com.dimonvideo.client.R;
import com.dimonvideo.client.databinding.CommentsListBinding;
import com.dimonvideo.client.databinding.PmThreadComposerBinding;
import com.dimonvideo.client.util.AppController;
import com.dimonvideo.client.util.BBCodes;
import com.dimonvideo.client.util.NetworkUtils;
import com.dimonvideo.client.util.SafeWindowInsets;
import com.dimonvideo.client.util.pm.PmDeletionQueue;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

/** Ответ в открытом обсуждении с заранее заданным местом публикации. */
public final class DiscussionComposer {
    private final PmThreadComposerBinding editor;
    private final Draft draft;

    /** Для темы форума раздел не передаётся, для комментария берётся из аргументов материала. */
    @Nullable public static DiscussionComposer attach(BottomSheetDialogFragment host, CommentsListBinding views,
                                                     String id, @Nullable String section, Runnable onSent) {
        AppController app = AppController.getInstance();
        String account = PmDeletionQueue.currentAccountKey();
        if (account == null || app.isUserGroup() > 4 || "Read_only".equals(app.userName(""))) return null;
        int target;
        try {
            target = Integer.parseInt(id);
        } catch (NumberFormatException invalid) {
            return null;
        }
        if (target <= 0) return null;
        return new DiscussionComposer(host, views, account, target, section, onSent);
    }

    private DiscussionComposer(BottomSheetDialogFragment host, CommentsListBinding views,
                               String account, int id, @Nullable String section, Runnable onSent) {
        editor = views.composer;
        draft = new ViewModelProvider(host).get(Draft.class);
        if (!account.equals(draft.account)) {
            draft.clear();
            draft.account = account;
        }
        BottomSheetDialog dialog = (BottomSheetDialog) host.requireDialog();
        dialog.getBehavior().setSkipCollapsed(true);
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        // У диалога отдельное окно. Учитываем навигацию и клавиатуру до измерения списка и формы.
        SafeWindowInsets.apply(dialog.getWindow(), dialog.findViewById(android.R.id.content));
        editor.getRoot().setVisibility(View.VISIBLE);
        editor.input.setHint(R.string.pm_reply_text);
        editor.send.setContentDescription(host.getString(section == null
                ? R.string.pm_forum_reply : R.string.pm_comment_reply));
        editor.send.setTooltipText(editor.send.getContentDescription());
        editor.send.setOnClickListener(v -> draft.send(id, section));
        editor.cancelReply.setOnClickListener(v -> {
            draft.author = draft.preview = null;
            render();
        });
        ReplyComposer.bind(host, editor, draft, account, () -> {
            render();
            if (draft.posted) {
                draft.posted = false;
                keyboard().hideSoftInputFromWindow(editor.input.getWindowToken(), 0);
                onSent.run();
            }
        }, text -> ReplyComposer.updateSend(editor, draft, true), () -> true);
        render();
    }

    /** Обращение добавляется к отправляемому тексту только при публикации. */
    public void replyTo(String author, String html) {
        if (draft.sending() || TextUtils.isEmpty(author)) return;
        draft.author = author;
        String snippet = html == null ? "" : html.substring(0, Math.min(512, html.length()));
        draft.preview = Html.fromHtml(snippet, Html.FROM_HTML_MODE_COMPACT).toString().trim();
        render();
        editor.input.requestFocus();
        keyboard().showSoftInput(editor.input, InputMethodManager.SHOW_IMPLICIT);
    }

    private InputMethodManager keyboard() {
        return editor.input.getContext().getSystemService(InputMethodManager.class);
    }

    private void render() {
        boolean reply = draft.author != null;
        editor.input.setEnabled(!draft.sending());
        editor.replyContext.setVisibility(reply || draft.hasImage() ? View.VISIBLE : View.GONE);
        editor.recipient.setVisibility(reply ? View.VISIBLE : View.GONE);
        editor.cancelReply.setVisibility(reply && !draft.hasImage() ? View.VISIBLE : View.GONE);
        editor.cancelReply.setEnabled(!draft.sending());
        editor.preview.setVisibility(reply && !draft.hasImage() ? View.VISIBLE : View.GONE);
        if (reply) {
            editor.recipient.setText(editor.input.getContext().getString(R.string.pm_reply_author, draft.author));
            editor.preview.setText(draft.preview);
        }
        ReplyComposer.updateAttachment(editor, draft, !draft.busy(), !draft.sending());
        ReplyComposer.updateSend(editor, draft, true);
    }

    public static final class Draft extends ReplyDraft {
        private String account, author, preview;
        private boolean posted;

        public Draft(SavedStateHandle state) {
            super(state);
            Bundle saved = state.get("draft");
            if (saved != null) {
                account = saved.getString("account");
                author = saved.getString("author");
                preview = saved.getString("preview");
            }
        }

        @Override protected void saveContext(Bundle draft) {
            draft.putString("account", account);
            draft.putString("author", author);
            draft.putString("preview", preview);
        }

        @Override public void clear() {
            super.clear();
            author = preview = null;
        }

        private void send(int id, @Nullable String section) {
            if (busy() || !hasContent() || !account.equals(PmDeletionQueue.currentAccountKey())) return;
            sending.setValue(true);
            String post = author == null ? text : "[b]" + author + "[/b], " + text;
            boolean forum = section == null;
            NetworkUtils.sendPm(AppController.getInstance(), id, BBCodes.imageCodes(post, image, forum ? "8" : section),
                    forum ? 2 : 20, section, 0, new NetworkUtils.PmOperationCallback() {
                        @Override public void onSuccess() {
                            clear();
                            posted = true;
                            sending.setValue(false);
                        }

                        @Override public void onError() { sending.setValue(false); }
                    });
        }
    }
}
