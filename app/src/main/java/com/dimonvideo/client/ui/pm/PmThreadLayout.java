/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.pm;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;

import com.dimonvideo.client.R;

/** Limit the editor during measurement, before a keyboard resize can push Send off screen. */
public final class PmThreadLayout extends LinearLayout {
    private View composer, header;
    private EditText input;

    public PmThreadLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override protected void onFinishInflate() {
        super.onFinishInflate();
        composer = findViewById(R.id.composer);
        header = findViewById(R.id.header);
        input = composer.findViewById(R.id.input);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        super.onMeasure(widthSpec, heightSpec);
        if (composer.getVisibility() != VISIBLE) return;
        int overhead = composer.getMeasuredHeight() - input.getMeasuredHeight()
                + input.getCompoundPaddingTop() + input.getCompoundPaddingBottom();
        int remaining = getMeasuredHeight() - header.getMeasuredHeight() - overhead;
        int reserve = Math.round(48 * getResources().getDisplayMetrics().density);
        int available = Math.min(getMeasuredHeight() / 4, remaining - reserve);
        int lines = Math.max(1, Math.min(5, available / input.getLineHeight()));
        if (input.getMaxLines() != lines) {
            input.setMaxLines(lines);
            super.onMeasure(widthSpec, heightSpec);
        }
    }
}
