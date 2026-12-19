/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.pm;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.dimonvideo.client.R;
import com.dimonvideo.client.ui.pm.PmThreadPage.Item;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** A swipe invokes an action on the bound conversation. The server owns list membership. */
final class PmThreadSwipes extends ItemTouchHelper.SimpleCallback {
    private final BooleanSupplier enabled;
    private final Consumer<Item> read, delete;
    private final Drawable check, trash;
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int size;
    private final String readLabel, deleteLabel;

    PmThreadSwipes(Context context, BooleanSupplier enabled, Consumer<Item> read, Consumer<Item> delete) {
        super(0, ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT);
        this.enabled = enabled;
        this.read = read;
        this.delete = delete;
        size = Math.round(24 * context.getResources().getDisplayMetrics().density);
        check = ContextCompat.getDrawable(context, R.drawable.pm_read_check);
        trash = ContextCompat.getDrawable(context, R.drawable.outline_delete_24).mutate();
        trash.setTint(Color.WHITE);
        label.setColor(Color.WHITE);
        label.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,
                13, context.getResources().getDisplayMetrics()));
        readLabel = context.getString(R.string.pm_read);
        deleteLabel = context.getString(R.string.pm_delete);
    }

    @Override public int getSwipeDirs(@NonNull RecyclerView list, @NonNull RecyclerView.ViewHolder holder) {
        if (!enabled.getAsBoolean() || !(holder instanceof PmThreadAdapter.Card)) return 0;
        PmThreadAdapter.Card card = (PmThreadAdapter.Card) holder;
        if (!card.writable || card.item == null) return 0;
        return ItemTouchHelper.LEFT | (card.item.unread > 0 ? ItemTouchHelper.RIGHT : 0);
    }

    @Override public float getSwipeThreshold(@NonNull RecyclerView.ViewHolder holder) { return 0.32f; }

    @Override public boolean onMove(@NonNull RecyclerView list, @NonNull RecyclerView.ViewHolder source,
                                    @NonNull RecyclerView.ViewHolder target) { return false; }

    @Override public void onSwiped(@NonNull RecyclerView.ViewHolder holder, int direction) {
        int position = holder.getBindingAdapterPosition();
        if (position == RecyclerView.NO_POSITION) return;
        PmThreadAdapter.Card card = (PmThreadAdapter.Card) holder;
        // Restore the row immediately, including when the removal prompt is cancelled.
        holder.getBindingAdapter().notifyItemChanged(position);
        if (!enabled.getAsBoolean() || !card.writable) return;
        if (direction == ItemTouchHelper.LEFT) delete.accept(card.item);
        else if (card.item.unread > 0) read.accept(card.item);
    }

    @Override public void onChildDraw(@NonNull Canvas canvas, @NonNull RecyclerView list,
                                      @NonNull RecyclerView.ViewHolder holder, float dx, float dy,
                                      int state, boolean active) {
        if (dx != 0) {
            View row = holder.itemView;
            boolean reading = dx > 0;
            int edge = reading ? row.getLeft() : row.getRight();
            int middle = (row.getTop() + row.getBottom()) / 2;
            canvas.save();
            canvas.clipRect(edge + Math.min(dx, 0), row.getTop(), edge + Math.max(dx, 0), row.getBottom());
            canvas.drawColor(reading ? 0xFF1565C0 : 0xFFB3261E);
            Drawable icon = reading ? check : trash;
            int x = edge + (reading ? size : -size);
            icon.setBounds(x - size / 2, middle - size / 2, x + size / 2, middle + size / 2);
            icon.draw(canvas);
            String text = reading ? readLabel : deleteLabel;
            if (Math.abs(dx) >= 2.5f * size + label.measureText(text)) {
                label.setTextAlign(reading ? Paint.Align.LEFT : Paint.Align.RIGHT);
                canvas.drawText(text, edge + (reading ? 2 : -2) * size,
                        middle - (label.ascent() + label.descent()) / 2, label);
            }
            canvas.restore();
        }
        super.onChildDraw(canvas, list, holder, dx, dy, state, active);
    }
}
