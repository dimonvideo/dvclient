/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui;

import android.os.Bundle;
import android.widget.Toast;

import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.ViewModel;

import com.dimonvideo.client.R;
import com.dimonvideo.client.util.AppController;
import com.dimonvideo.client.util.pm.PmAttachmentEvent;
import com.dimonvideo.client.util.pm.PmAttachmentOwner;
import com.dimonvideo.client.util.pm.PmDeletionQueue;

import java.util.UUID;

/** Черновик одной формы. Текст и адрес загрузки переживают пересоздание окна. */
public abstract class ReplyDraft extends ViewModel {
    protected final MutableLiveData<Boolean> sending = new MutableLiveData<>(false);
    protected String text = "", image, request;

    protected ReplyDraft(SavedStateHandle state) {
        Bundle saved = state.get("draft");
        if (saved != null) {
            text = saved.getString("text", "");
            image = saved.getString("image");
            request = saved.getString("request");
        }
        state.setSavedStateProvider("draft", () -> {
            Bundle draft = new Bundle();
            draft.putString("text", text);
            draft.putString("image", image);
            draft.putString("request", request);
            saveContext(draft);
            return draft;
        });
    }

    protected abstract void saveContext(Bundle draft);

    public boolean busy() { return sending() || request != null; }
    public boolean sending() { return Boolean.TRUE.equals(sending.getValue()); }
    public boolean hasImage() { return request != null || image != null; }
    public boolean hasContent() { return !text.trim().isEmpty() || image != null; }
    public boolean empty() { return text.isEmpty() && image == null && !busy(); }

    /** Идентификатор нужен до запуска выбора, чтобы не потерять синхронный результат. */
    public String beginAttachment() {
        request = UUID.randomUUID().toString();
        return request;
    }

    public void clear() {
        text = "";
        image = request = null;
    }

    /** Получает только результат своего выбора, в том числе после восстановления окна. */
    void receive(PmAttachmentOwner owner, String account) {
        if (request == null || !account.equals(PmDeletionQueue.currentAccountKey())) return;
        PmAttachmentEvent result = owner.result(request, account);
        if (result == null && owner.isPending(request, account)) return;
        String completed = request;
        request = null;
        if (result != null && result.outcome == PmAttachmentEvent.Outcome.READY) {
            image = result.filename;
        } else if (result == null || result.outcome == PmAttachmentEvent.Outcome.FAILED) {
            Toast.makeText(AppController.getInstance(), R.string.pm_image_failed, Toast.LENGTH_LONG).show();
        }
        owner.consume(completed, account);
    }
}
