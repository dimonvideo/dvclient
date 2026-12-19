/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.pm;

import android.os.Bundle;
import android.widget.Toast;

import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.ViewModel;

import com.dimonvideo.client.R;
import com.dimonvideo.client.adater.PmMessageDialog.RuntimeOperations;
import com.dimonvideo.client.model.FeedPm;
import com.dimonvideo.client.util.AppController;
import com.dimonvideo.client.util.MessageEvent;
import com.dimonvideo.client.util.NetworkUtils;
import com.dimonvideo.client.util.pm.PmAttachmentEvent;
import com.dimonvideo.client.util.pm.PmAttachmentOwner;
import com.dimonvideo.client.util.pm.PmDeletionQueue;

import org.greenrobot.eventbus.EventBus;

/** Один черновик на открытую историю. Не хранит Activity и переживает поворот во время отправки. */
public final class PmThreadDraft extends ViewModel {
    final MutableLiveData<Boolean> sending = new MutableLiveData<>(false);
    String text = "", image, request;
    int selected;
    boolean explicitReply, privateReply;

    public PmThreadDraft(SavedStateHandle state) {
        Bundle saved = state.get("draft");
        if (saved != null) {
            text = saved.getString("text", "");
            image = saved.getString("image");
            request = saved.getString("request");
            selected = saved.getInt("selected");
            explicitReply = saved.getBoolean("explicitReply");
            privateReply = saved.getBoolean("privateReply");
        }
        state.setSavedStateProvider("draft", () -> {
            Bundle draft = new Bundle();
            draft.putString("text", text);
            draft.putString("image", image);
            draft.putString("request", request);
            draft.putInt("selected", selected);
            draft.putBoolean("explicitReply", explicitReply);
            draft.putBoolean("privateReply", privateReply);
            return draft;
        });
    }

    boolean busy() { return Boolean.TRUE.equals(sending.getValue()) || request != null; }

    void clear() {
        text = "";
        image = request = null;
        selected = 0;
        explicitReply = privateReply = false;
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

    /** Использует те же запросы и BB-коды, что и классический режим. Очищает только подтверждённый ответ. */
    void send(String account, FeedPm feed, boolean member, boolean publish) {
        if (busy() || !account.equals(PmDeletionQueue.currentAccountKey())) return;
        AppController app = AppController.getInstance();
        RuntimeOperations operations = new RuntimeOperations(app);
        sending.setValue(true);
        NetworkUtils.PmOperationCallback result = new NetworkUtils.PmOperationCallback() {
            @Override public void onSuccess() {
                if (!account.equals(PmDeletionQueue.currentAccountKey())) return;
                clear();
                sending.setValue(false);
                if (publish) Toast.makeText(app, R.string.pm_published, Toast.LENGTH_SHORT).show();
                else EventBus.getDefault().post(new MessageEvent("13", null, null, null, "pmSent", null));
            }

            @Override public void onError() {
                sending.setValue(false);
                if (publish && account.equals(PmDeletionQueue.currentAccountKey())) {
                    Toast.makeText(app, R.string.pm_publish_failed, Toast.LENGTH_LONG).show();
                }
            }
        };
        if (publish) operations.publish(feed, text, image, result);
        else operations.send(feed, member, text, image, result);
    }
}
