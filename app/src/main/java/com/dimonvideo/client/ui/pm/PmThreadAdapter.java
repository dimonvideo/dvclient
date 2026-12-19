/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.pm;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Build;
import android.os.PersistableBundle;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.dimonvideo.client.Config;
import com.dimonvideo.client.R;
import com.dimonvideo.client.databinding.RowPmBubbleBinding;
import com.dimonvideo.client.databinding.RowPmThreadBinding;
import com.dimonvideo.client.ui.pm.PmThreadPage.Item;
import com.dimonvideo.client.util.AppController;
import com.dimonvideo.client.util.AsyncHtmlRenderer;
import com.dimonvideo.client.util.OpenUrl;
import com.dimonvideo.client.util.TextViewClickMovement;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;

/** Список бесед и история используют одинаковый порядок API, история развёрнута менеджером разметки. */
final class PmThreadAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    private final ArrayList<Item> items = new ArrayList<>();
    private final Set<String> keys = new HashSet<>();
    private final boolean history;
    private final Consumer<Item> open, remove, read;
    private final AsyncHtmlRenderer renderer = new AsyncHtmlRenderer();
    private final DateFormat day = DateFormat.getDateInstance(DateFormat.MEDIUM);
    private final DateFormat time = DateFormat.getTimeInstance(DateFormat.SHORT);
    private boolean writable;

    PmThreadAdapter(boolean history, Consumer<Item> open, Consumer<Item> remove, Consumer<Item> read) {
        this.history = history;
        this.open = open;
        this.remove = remove;
        this.read = read;
    }

    void submit(PmThreadPage page, boolean reset, Set<Integer> pending) {
        submit(page, reset, pending, page.writable);
    }

    void showPreview(PmThreadPage page, Set<Integer> pending) {
        submit(page, true, pending, false);
    }

    private void submit(PmThreadPage page, boolean reset, Set<Integer> pending, boolean allowActions) {
        if (reset) {
            keys.clear();
            items.clear();
        }
        int start = items.size();
        boolean permissionsChanged = writable != allowActions;
        writable = allowActions;
        for (Item item : page.items) {
            if (history && pending.contains(item.id) && !item.outgoing) continue;
            if (keys.add(item.key)) items.add(item);
        }
        if (reset || permissionsChanged) notifyDataSetChanged();
        else {
            if (start > 0 && history) notifyItemChanged(start - 1);
            notifyItemRangeInserted(start, items.size() - start);
        }
    }

    Item replyTarget() { return replyTarget(0); }

    /** Не перенаправляем черновик новому автору при обновлении или догрузке истории. */
    Item replyTarget(int selected) {
        if (!writable) return null;
        if (selected > 0) {
            for (Item item : items) {
                if (item.id == selected && (item.reply || item.peerId > 0)) return item;
            }
            return null;
        }
        for (Item item : items) if (item.reply) return item;
        return !items.isEmpty() && items.get(0).peerId > 0 ? items.get(0) : null;
    }

    int positionOf(Item item) { return items.indexOf(item); }

    void preview(TextView view, Item item) {
        renderer.bind(view, item.text, false);
        view.setHint(item.title);
    }

    @Override public int getItemCount() { return items.size(); }

    @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        return history ? new Bubble(RowPmBubbleBinding.inflate(inflater, parent, false))
                : new Card(RowPmThreadBinding.inflate(inflater, parent, false));
    }

    @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Item item = items.get(position);
        if (history) bindBubble(((Bubble) holder).view, item, position);
        else {
            Card card = (Card) holder;
            card.item = item;
            card.writable = writable;
            bindCard(card.view, item);
        }
    }

    private void bindCard(RowPmThreadBinding view, Item item) {
        Context context = view.getRoot().getContext();
        float size = AppController.getInstance().pmFontSize();
        view.name.setTextSize(size + 2);
        view.preview.setTextSize(size);
        view.name.setText(title(context, item));
        view.name.setTypeface(null, item.unread > 0 ? Typeface.BOLD : Typeface.NORMAL);
        view.preview.setText(item.outgoing ? context.getString(R.string.pm_you) + " · " + item.text : item.text);
        view.date.setText(item.time == 0 ? "" : DateUtils.formatDateTime(context, item.time,
                DateUtils.isToday(item.time) ? DateUtils.FORMAT_SHOW_TIME
                        : DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH));
        view.unread.setVisibility(item.unread > 0 ? View.VISIBLE : View.GONE);
        view.unread.setText(Integer.toString(item.unread));
        view.unread.setContentDescription(context.getString(R.string.pm_unread_count, item.unread));
        if ("user".equals(item.kind)) {
            view.avatar.setImageTintList(null);
            Glide.with(view.avatar).load(Config.WRITE_URL + item.avatar).circleCrop()
                    .placeholder(R.drawable.outline_people_24).into(view.avatar);
        } else {
            Glide.with(view.avatar).clear(view.avatar);
            view.avatar.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(context, R.color.form_primary)));
            view.avatar.setImageResource(icon(item.kind));
        }
        view.getRoot().setOnClickListener(v -> open.accept(item));
        view.getRoot().setOnLongClickListener(v -> {
            if (!writable) return false;
            PopupMenu actions = new PopupMenu(context, v);
            if (item.unread > 0) {
                actions.getMenu().add(R.string.pm_read_thread).setOnMenuItemClickListener(action -> {
                    read.accept(item);
                    return true;
                });
            }
            actions.getMenu().add(R.string.pm_delete_thread).setOnMenuItemClickListener(action -> {
                if (writable && items.contains(item)) remove.accept(item);
                return true;
            });
            actions.show();
            return true;
        });
    }

    static String title(Context context, Item item) {
        switch (item.key) {
            case "forum": return context.getString(R.string.pm_service_forum);
            case "files": return context.getString(R.string.pm_service_files);
            case "thanks": return context.getString(R.string.pm_service_thanks);
            case "receipts": return context.getString(R.string.pm_service_receipts);
            case "reputation": return context.getString(R.string.pm_service_reputation);
            case "comments": return context.getString(R.string.pm_service_comments);
            case "guest": return context.getString(R.string.pm_service_guest);
            case "service": return context.getString(R.string.pm_service_other);
            default: return item.title;
        }
    }

    private static int icon(String kind) {
        switch (kind) {
            case "forum": return R.drawable.outline_forum_24;
            case "files": return R.drawable.outline_inventory_2_24;
            case "thanks": return R.drawable.favorite_24px;
            case "reputation": return R.drawable.outline_star_border_24;
            case "receipts": return R.drawable.outline_email_24;
            case "guest": return R.drawable.outline_people_24;
            default: return R.drawable.outline_info_24;
        }
    }

    private String dayLabel(Context context, Item item) {
        return item.time > 0 ? day.format(new Date(item.time)) : context.getString(R.string.pm_no_date);
    }

    private void bindBubble(RowPmBubbleBinding view, Item item, int position) {
        Context context = view.getRoot().getContext();
        String date = dayLabel(context, item);
        boolean showDay = position + 1 == items.size() || !date.equals(dayLabel(context, items.get(position + 1)));
        view.day.setVisibility(showDay ? View.VISIBLE : View.GONE);
        view.day.setText(date);
        String author = item.outgoing ? context.getString(R.string.pm_you)
                : item.author.isEmpty() ? context.getString(R.string.pm_guest) : item.author;
        view.author.setText(author + (item.time > 0 ? " · " + time.format(new Date(item.time)) : "")
                + (item.unread > 0 ? " · " + context.getString(R.string.pm_unread) : ""));
        view.subject.setText(item.title);
        view.subject.setVisibility(item.title.isEmpty() ? View.GONE : View.VISIBLE);
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) view.bubble.getLayoutParams();
        params.gravity = item.outgoing ? Gravity.END : Gravity.START;
        int inset = Math.round(32 * context.getResources().getDisplayMetrics().density);
        params.setMarginStart(item.outgoing ? inset : 0);
        params.setMarginEnd(item.outgoing ? 0 : inset);
        view.bubble.setLayoutParams(params);
        view.bubble.setCardBackgroundColor(ContextCompat.getColor(context,
                item.outgoing ? R.color.pm_bubble_out : R.color.pm_bubble_in));
        view.body.setTextSize(AppController.getInstance().pmFontSize() + 2);
        renderer.bind(view.body, item.text, true);
        view.reply.setVisibility(writable && item.reply ? View.VISIBLE : View.GONE);
        view.reply.setOnClickListener(v -> open.accept(item));
        view.messageActions.setOnClickListener(anchor -> {
            PopupMenu menu = new PopupMenu(context, anchor);
            String text = view.body.getText().toString().trim();
            menu.getMenu().add(0, R.string.pm_copy_text, 0, R.string.pm_copy_text).setEnabled(!text.isEmpty())
                    .setOnMenuItemClickListener(action -> {
                        ClipData clip = ClipData.newPlainText(null, text);
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            PersistableBundle extras = new PersistableBundle();
                            extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
                            clip.getDescription().setExtras(extras);
                        }
                        ClipboardManager clipboard = context.getSystemService(ClipboardManager.class);
                        if (clipboard != null) clipboard.setPrimaryClip(clip);
                        return true;
                    });
            if (writable) menu.getMenu().add(R.string.pm_delete).setOnMenuItemClickListener(action -> {
                if (writable && items.contains(item)) remove.accept(item);
                return true;
            });
            menu.show();
        });
    }

    @Override public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder) {
        if (holder instanceof Bubble) renderer.clear(((Bubble) holder).view.body);
        else Glide.with(holder.itemView.getContext().getApplicationContext()).clear(((Card) holder).view.avatar);
    }

    @Override public void onDetachedFromRecyclerView(@NonNull RecyclerView recyclerView) {
        renderer.release();
    }

    static final class Card extends RecyclerView.ViewHolder {
        final RowPmThreadBinding view;
        Item item;
        boolean writable;
        Card(RowPmThreadBinding view) {
            super(view.getRoot());
            this.view = view;
        }
    }

    static final class Bubble extends RecyclerView.ViewHolder {
        final RowPmBubbleBinding view;
        Bubble(RowPmBubbleBinding view) {
            super(view.getRoot());
            this.view = view;
            view.body.setMovementMethod(new TextViewClickMovement() {
                @Override public void onLinkClick(String url) {
                    AppController app = AppController.getInstance();
                    OpenUrl.open_url(url, app.isOpenLinks(), app.isVuploaderPlayListtext(), itemView.getContext(), "pm");
                }
            });
        }
    }
}
