/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Toast;

import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.dimonvideo.client.R;
import com.dimonvideo.client.adater.PmMessageDialog.RuntimeOperations;
import com.dimonvideo.client.databinding.PmThreadComposerBinding;
import com.dimonvideo.client.util.pm.PmAttachmentOwner;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Общие действия формы ответа. Назначение и способ публикации определяет экран. */
public final class ReplyComposer {
    private ReplyComposer() { }

    public static void bind(Fragment host, PmThreadComposerBinding editor, ReplyDraft draft,
                            String account, Runnable render, Consumer<Editable> onText,
                            BooleanSupplier preparePicker) {
        editor.input.setText(draft.text);
        editor.input.setSelection(draft.text.length());
        editor.input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                draft.text = s.toString();
                onText.accept(s);
            }
        });
        editor.attach.setOnClickListener(v -> {
            if (draft.busy() || !preparePicker.getAsBoolean()) return;
            String request = draft.beginAttachment();
            if (!new RuntimeOperations(host.requireActivity()).pickImage(request, account)) {
                draft.request = null;
                Toast.makeText(host.requireContext(), R.string.pm_attachment_unavailable, Toast.LENGTH_SHORT).show();
            }
            render.run();
        });
        editor.detach.setOnClickListener(v -> {
            draft.image = null;
            render.run();
        });
        draft.sending.observe(host.getViewLifecycleOwner(), sending -> {
            if (!sending && draft.text.isEmpty()) editor.input.getText().clear();
            render.run();
        });
        PmAttachmentOwner uploads = new ViewModelProvider(host.requireActivity()).get(PmAttachmentOwner.class);
        uploads.changes().observe(host.getViewLifecycleOwner(), ignored -> {
            draft.receive(uploads, account);
            render.run();
        });
        draft.receive(uploads, account);
    }

    public static void updateSend(PmThreadComposerBinding editor, ReplyDraft draft, boolean allowed) {
        boolean enabled = allowed && !draft.busy() && draft.hasContent();
        editor.send.setEnabled(enabled);
        editor.send.setAlpha(enabled ? 1f : 0.45f);
    }

    public static void updateAttachment(PmThreadComposerBinding editor, ReplyDraft draft,
                                        boolean canAttach, boolean canDetach) {
        editor.attachment.setVisibility(draft.hasImage() ? View.VISIBLE : View.GONE);
        editor.attachment.setText(draft.request != null ? R.string.pm_image_uploading : R.string.success_image);
        editor.detach.setVisibility(draft.image != null && draft.request == null ? View.VISIBLE : View.GONE);
        editor.detach.setEnabled(canDetach);
        editor.attach.setEnabled(canAttach);
    }
}
