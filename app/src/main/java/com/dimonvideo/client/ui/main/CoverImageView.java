/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.main;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;

import androidx.appcompat.widget.AppCompatImageView;

/** Размер карточки следует за обложкой, даже если исходник меньше окна. */
public final class CoverImageView extends AppCompatImageView {
    public CoverImageView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        Drawable cover = getDrawable();
        if (cover == null || cover.getIntrinsicWidth() <= 0 || cover.getIntrinsicHeight() <= 0
                || MeasureSpec.getMode(widthSpec) != MeasureSpec.AT_MOST
                || MeasureSpec.getMode(heightSpec) != MeasureSpec.AT_MOST) {
            super.onMeasure(widthSpec, heightSpec);
            return;
        }

        int width = cover.getIntrinsicWidth();
        int height = cover.getIntrinsicHeight();
        float scale = Math.min((float) MeasureSpec.getSize(widthSpec) / width,
                (float) MeasureSpec.getSize(heightSpec) / height);
        setMeasuredDimension(Math.round(width * scale), Math.round(height * scale));
    }
}
