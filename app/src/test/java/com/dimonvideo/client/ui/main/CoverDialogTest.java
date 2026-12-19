/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;

import com.dimonvideo.client.R;
import com.dimonvideo.client.util.ButtonsActions;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = Application.class, qualifiers = "fa-rIR-w360dp-h640dp-mdpi")
public class CoverDialogTest {
    @Test
    public void coverFitsWindowAndCloseStaysOnTopRightInRtl() {
        try (ActivityController<Activity> activity = Robolectric.buildActivity(Activity.class)) {
            activity.get().setTheme(R.style.AppTheme);
            activity.setup();
            ButtonsActions.loadScreen(activity.get(), null);
            ShadowLooper.shadowMainLooper().idle();
            Dialog dialog = ShadowDialog.getLatestDialog();
            ImageButton close = dialog.findViewById(R.id.btn_close);
            assertEquals("بستن", close.getContentDescription().toString());
            assertTrue(dialog.isShowing());

            checkCover(dialog, 160, 90, 360, 640);
            checkCover(dialog, 900, 1600, 640, 360);
            assertTrue(close.performClick());
            assertFalse(dialog.isShowing());
        }
    }

    private static void checkCover(Dialog dialog, int width, int height, int maxWidth, int maxHeight) {
        ImageView image = dialog.findViewById(R.id.screenshot);
        GradientDrawable cover = new GradientDrawable();
        cover.setSize(width, height);
        image.setImageDrawable(cover);
        View window = dialog.getWindow().getDecorView();
        window.measure(View.MeasureSpec.makeMeasureSpec(maxWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST));
        window.layout(0, 0, window.getMeasuredWidth(), window.getMeasuredHeight());

        View card = (View) image.getParent();
        assertEquals(card.getWidth(), image.getWidth());
        assertEquals(card.getHeight(), image.getHeight());
        assertTrue(card.getWidth() >= maxWidth - 16 || card.getHeight() >= maxHeight - 16);
        assertEquals((double) width / height, (double) image.getWidth() / image.getHeight(), 0.01);
        assertEquals(ImageView.ScaleType.FIT_CENTER, image.getScaleType());
        View close = dialog.findViewById(R.id.btn_close);
        assertEquals(0, close.getTop());
        assertEquals(card.getWidth(), close.getRight());
        assertTrue(close.getWidth() >= 48 && close.getHeight() >= 48);
    }
}
