/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.pm;

import android.os.Bundle;
import android.widget.Toast;

import androidx.lifecycle.SavedStateHandle;

import com.dimonvideo.client.R;
import com.dimonvideo.client.adater.PmMessageDialog.RuntimeOperations;
import com.dimonvideo.client.model.FeedPm;
import com.dimonvideo.client.ui.ReplyDraft;
import com.dimonvideo.client.util.AppController;
import com.dimonvideo.client.util.MessageEvent;
import com.dimonvideo.client.util.NetworkUtils;
import com.dimonvideo.client.util.pm.PmDeletionQueue;

import org.greenrobot.eventbus.EventBus;

/** Один черновик на открытую историю. Не хранит Activity и переживает поворот во время отправки. */
public final class PmThreadDraft extends ReplyDraft {
    int selected;
    boolean explicitReply, privateReply;

    public PmThreadDraft(SavedStateHandle state) {
        super(state);
        Bundle saved = state.get("draft");
        if (saved != null) {
            selected = saved.getInt("selected");
            explicitReply = saved.getBoolean("explicitReply");
            privateReply = saved.getBoolean("privateReply");
        }
    }

    @Override protected void saveContext(Bundle draft) {
        draft.putInt("selected", selected);
        draft.putBoolean("explicitReply", explicitReply);
        draft.putBoolean("privateReply", privateReply);
    }

    @Override public void clear() {
        super.clear();
        selected = 0;
        explicitReply = privateReply = false;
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
