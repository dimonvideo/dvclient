/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.util;

import android.content.Context;
import android.view.View;
import android.widget.TextView;

import com.dimonvideo.client.R;

public class UpdatePm {

    /** Both callers are already on the main thread. Volley performs the network work. */
    public static void update(Context context, String razdel, View view) {
        AppController app = AppController.getInstance();
        showCount(view);
        if (app.isAuth() > 0 && "on".equals(app.isPm())) {
            NetworkUtils.checkPassword(context, app.userPassword(), razdel);
        }
    }

    public static void showCount(View view) {
        AppController app = AppController.getInstance();
        TextView badge = view.findViewById(R.id.fab_badge);
        int count = app.isPmUnread();
        boolean visible = app.isAuth() > 0 && "on".equals(app.isPm()) && count > 0;
        badge.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible) badge.setText(String.valueOf(count));
    }
}
