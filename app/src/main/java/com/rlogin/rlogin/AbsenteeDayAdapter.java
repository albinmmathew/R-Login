package com.rlogin.rlogin;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class AbsenteeDayAdapter extends RecyclerView.Adapter<AbsenteeDayAdapter.ViewHolder> {

    public interface OnSlotClickListener {
        void onSlotClick(AbsenteeTimetableParser.AbsentEntry entry);
    }

    private final List<AbsenteeTimetableParser.DayGroup> dayGroups = new ArrayList<>();
    private List<AbsenteeTimetableParser.HourSlot> hourSlots = new ArrayList<>();
    private final OnSlotClickListener listener;

    public AbsenteeDayAdapter(OnSlotClickListener listener) {
        this.listener = listener;
    }

    public void updateData(
            List<AbsenteeTimetableParser.DayGroup> groups,
            List<AbsenteeTimetableParser.HourSlot> slots
    ) {
        dayGroups.clear();
        if (groups != null) dayGroups.addAll(groups);
        hourSlots = slots != null ? slots : new ArrayList<>();
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        boolean isBrutalist = ThemeManager.isBrutalist(parent.getContext());
        int layoutId = isBrutalist
                ? R.layout.item_absentee_day_brutalist
                : R.layout.item_absentee_day;
        View v = LayoutInflater.from(parent.getContext()).inflate(layoutId, parent, false);
        return new ViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        AbsenteeTimetableParser.DayGroup group = dayGroups.get(position);
        Context ctx = holder.itemView.getContext();
        boolean isBrutalist = ThemeManager.isBrutalist(ctx);

        holder.txtDate.setText(group.date);
        int count = group.entries.size();
        String countText = count + (count == 1 ? " hr missed" : " hrs missed");
        holder.txtMissedCount.setText(isBrutalist ? countText.toUpperCase(Locale.ROOT) : countText);

        holder.containerHourBlocks.removeAllViews();
        float density = ctx.getResources().getDisplayMetrics().density;
        int totalSlots = hourSlots.isEmpty() ? group.entries.size() : hourSlots.size();
        boolean fitAllInRow = totalSlots > 0 && totalSlots <= 8;
        int blockWidth = fitAllInRow ? 0 : (int) (58 * density);
        int blockMargin = (int) ((fitAllInRow ? 3 : 6) * density);
        int padH = (int) ((fitAllInRow ? 2 : 5) * density);
        int padV = (int) (7 * density);

        if (hourSlots.isEmpty()) {
            for (int i = 0; i < group.entries.size(); i++) {
                AbsenteeTimetableParser.AbsentEntry e = group.entries.get(i);
                int margin = (i == group.entries.size() - 1) ? 0 : blockMargin;
                addSlotBlock(holder.containerHourBlocks, ctx, isBrutalist, "HR",
                        e.normalizedTiming, e, blockWidth, fitAllInRow, margin, padH, padV, density);
            }
        } else {
            for (int i = 0; i < hourSlots.size(); i++) {
                AbsenteeTimetableParser.HourSlot slot = hourSlots.get(i);
                AbsenteeTimetableParser.AbsentEntry entry = group.slotToEntry.get(slot.timing);
                int margin = (i == hourSlots.size() - 1) ? 0 : blockMargin;
                addSlotBlock(holder.containerHourBlocks, ctx, isBrutalist, slot.label,
                        slot.timing, entry, blockWidth, fitAllInRow, margin, padH, padV, density);
            }
        }
    }

    private void addSlotBlock(
            LinearLayout parent,
            Context ctx,
            boolean isBrutalist,
            String slotLabel,
            String timing,
            AbsenteeTimetableParser.AbsentEntry entry,
            int blockWidth,
            boolean fitAllInRow,
            int blockMargin,
            int padH,
            int padV,
            float density
    ) {
        LinearLayout block = new LinearLayout(ctx);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setGravity(Gravity.CENTER);
        block.setPadding(padH, padV, padH, padV);
        LinearLayout.LayoutParams lp = fitAllInRow
                ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                : new LinearLayout.LayoutParams(blockWidth, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(blockMargin);
        block.setLayoutParams(lp);

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(10 * density);

        boolean isMissed = entry != null;
        boolean isDutyOrLeave = isMissed && entry.status != null
                && (entry.status.toLowerCase(Locale.ROOT).contains("duty")
                || entry.status.toLowerCase(Locale.ROOT).contains("od")
                || entry.status.toLowerCase(Locale.ROOT).contains("leave"));

        int textColor;
        if (isMissed) {
            if (isDutyOrLeave) {
                bg.setColor(isBrutalist ? 0xFFEAD97F : 0x22FF9800);
                bg.setStroke((int) ((isBrutalist ? 2 : 1) * density),
                        isBrutalist ? 0xFF1A1616 : 0xFFF57C00);
                textColor = isBrutalist ? 0xFF1A1616 : 0xFFE65100;
            } else {
                bg.setColor(isBrutalist ? 0xFFFFE4E6 : 0x1AF44336);
                bg.setStroke((int) ((isBrutalist ? 2 : 1) * density),
                        isBrutalist ? 0xFFD52C36 : 0xFFD32F2F);
                textColor = isBrutalist ? 0xFFD52C36 : 0xFFC62828;
            }
        } else {
            bg.setColor(isBrutalist ? 0xFFF2EFE9 : 0x0F4CAF50);
            bg.setStroke((int) (1 * density), isBrutalist ? 0x441A1616 : 0x334CAF50);
            textColor = isBrutalist
                    ? ContextCompat.getColor(ctx, R.color.neo_muted)
                    : 0xFF2E7D32;
        }
        block.setBackground(bg);

        TextView txtHour = new TextView(ctx);
        txtHour.setText(slotLabel);
        txtHour.setTextSize(fitAllInRow ? 9f : 10f);
        txtHour.setTypeface(isBrutalist ? Typeface.MONOSPACE : Typeface.DEFAULT, Typeface.BOLD);
        txtHour.setTextColor(textColor);
        txtHour.setSingleLine(true);
        txtHour.setGravity(Gravity.CENTER);

        TextView txtCode = new TextView(ctx);
        txtCode.setText(isMissed ? AbsenteeTimetableParser.abbreviateCourse(entry.course) : "✓");
        txtCode.setTextSize(fitAllInRow ? (isMissed ? 10.5f : 12f) : (isMissed ? 12f : 14f));
        txtCode.setTypeface(Typeface.DEFAULT_BOLD);
        txtCode.setTextColor(textColor);
        txtCode.setSingleLine(true);
        txtCode.setEllipsize(TextUtils.TruncateAt.END);
        txtCode.setGravity(Gravity.CENTER);
        txtCode.setPadding(0, (int) (2 * density), 0, (int) (2 * density));

        TextView txtTime = new TextView(ctx);
        txtTime.setText(shortStartTime(timing));
        txtTime.setTextSize(fitAllInRow ? 8f : 9.5f);
        txtTime.setTypeface(Typeface.MONOSPACE);
        txtTime.setSingleLine(true);
        txtTime.setTextColor(isBrutalist
                ? ContextCompat.getColor(ctx, R.color.neo_muted)
                : 0xFF64748B);
        txtTime.setGravity(Gravity.CENTER);

        block.addView(txtHour);
        block.addView(txtCode);
        block.addView(txtTime);

        if (isMissed) {
            block.setClickable(true);
            block.setFocusable(true);
            block.setOnClickListener(v -> {
                if (listener != null) listener.onSlotClick(entry);
            });
        }

        parent.addView(block);
    }

    private static String shortStartTime(String timing) {
        if (timing == null || timing.isEmpty()) return "";
        int dash = timing.indexOf('-');
        return dash > 0 ? timing.substring(0, dash).trim() : timing;
    }

    @Override
    public int getItemCount() {
        return dayGroups.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView txtDate;
        final TextView txtMissedCount;
        final LinearLayout containerHourBlocks;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            txtDate = itemView.findViewById(R.id.txt_date);
            txtMissedCount = itemView.findViewById(R.id.txt_missed_count);
            containerHourBlocks = itemView.findViewById(R.id.container_hour_blocks);
        }
    }
}
