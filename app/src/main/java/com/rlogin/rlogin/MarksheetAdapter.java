package com.rlogin.rlogin;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class MarksheetAdapter extends RecyclerView.Adapter<MarksheetAdapter.ViewHolder> {

    private final List<FedenaHtmlParser.TableColumn> columns;
    private final List<Map<String, String>> rows;
    private final Set<Integer> expandedPositions = new HashSet<>();

    public MarksheetAdapter(
            List<FedenaHtmlParser.TableColumn> columns,
            List<Map<String, String>> rows
    ) {
        this.columns = columns;
        this.rows = rows;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        boolean isBrutalist = ThemeManager.isBrutalist(parent.getContext());
        int layoutId = isBrutalist
                ? R.layout.item_marksheet_subject_brutalist
                : R.layout.item_marksheet_subject;
        View view = LayoutInflater.from(parent.getContext()).inflate(layoutId, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Map<String, String> row = rows.get(position);
        Context ctx = holder.itemView.getContext();
        boolean isBrutalist = ThemeManager.isBrutalist(ctx);

        String subject = safeGet(row, "subject");
        if (subject.isEmpty()) subject = safeGet(row, "name");
        if (subject.isEmpty()) subject = "Subject " + (position + 1);

        String code = safeGet(row, "code");

        holder.txtSubject.setText(subject);
        if (!code.isEmpty()) {
            holder.txtCode.setVisibility(View.VISIBLE);
            holder.txtCode.setText(code);
        } else {
            holder.txtCode.setVisibility(View.GONE);
        }

        String summaryLabel = "Total";
        String summaryText = formatPair(row, "total_awarded", "total_max");
        if ("-".equals(summaryText)) {
            // Fallback to first metric column
            for (FedenaHtmlParser.TableColumn col : columns) {
                if (!"subject".equals(col.key) && !"name".equals(col.key) && !"code".equals(col.key)) {
                    summaryLabel = col.label;
                    summaryText = safeGet(row, col.key);
                    if (summaryText.isEmpty()) summaryText = "-";
                    break;
                }
            }
        }
        holder.txtSummaryLabel.setText(isBrutalist ? summaryLabel.toUpperCase() : summaryLabel);
        holder.txtSummaryValue.setText(summaryText);

        boolean isExpanded = expandedPositions.contains(position);
        holder.txtExpandArrow.setText(isExpanded ? "▴" : "▾");
        holder.layoutDetails.setVisibility(isExpanded ? View.VISIBLE : View.GONE);

        if (isExpanded) {
            populateDetails(holder.containerDetailCols, row, ctx, isBrutalist);
        }

        holder.itemView.setOnClickListener(v -> {
            if (expandedPositions.contains(position)) {
                expandedPositions.remove(position);
            } else {
                expandedPositions.add(position);
            }
            notifyItemChanged(position);
        });
    }

    private void populateDetails(
            LinearLayout container,
            Map<String, String> row,
            Context ctx,
            boolean isBrutalist
    ) {
        container.removeAllViews();

        String[][] standardPairs = new String[][]{
                {"Internal", "internal_awarded", "internal_max"},
                {"External", "external_awarded", "external_max"},
                {"Total", "total_awarded", "total_max"}
        };

        boolean addedAnyPair = false;
        for (String[] pair : standardPairs) {
            if (row.containsKey(pair[1]) || row.containsKey(pair[2])) {
                addMetricColumn(container, pair[0], formatPair(row, pair[1], pair[2]), ctx, isBrutalist);
                addedAnyPair = true;
            }
        }

        if (!addedAnyPair) {
            for (FedenaHtmlParser.TableColumn col : columns) {
                if ("subject".equals(col.key) || "name".equals(col.key) || "code".equals(col.key)) {
                    continue;
                }
                String val = safeGet(row, col.key);
                addMetricColumn(container, col.label, val.isEmpty() ? "-" : val, ctx, isBrutalist);
            }
        }
    }

    private void addMetricColumn(
            LinearLayout container,
            String label,
            String value,
            Context ctx,
            boolean isBrutalist
    ) {
        LinearLayout colLayout = new LinearLayout(ctx);
        colLayout.setOrientation(LinearLayout.VERTICAL);
        colLayout.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        colLayout.setLayoutParams(params);

        TextView lbl = new TextView(ctx);
        lbl.setText(isBrutalist ? label.toUpperCase() : label);
        lbl.setTextSize(11f);
        lbl.setGravity(Gravity.CENTER);
        if (isBrutalist) {
            lbl.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            lbl.setTextColor(ContextCompat.getColor(ctx, R.color.neo_muted));
        } else {
            lbl.setTextColor(0xFF64748B);
        }

        TextView val = new TextView(ctx);
        val.setText(value);
        val.setTextSize(15f);
        val.setGravity(Gravity.CENTER);
        val.setPadding(0, 4, 0, 0);
        if (isBrutalist) {
            val.setTypeface(Typeface.DEFAULT_BOLD);
            val.setTextColor(ContextCompat.getColor(ctx, R.color.neo_ink));
        } else {
            val.setTypeface(Typeface.DEFAULT_BOLD);
        }

        colLayout.addView(lbl);
        colLayout.addView(val);
        container.addView(colLayout);
    }

    private static String formatPair(Map<String, String> row, String valKey, String maxKey) {
        String val = safeGet(row, valKey);
        String max = safeGet(row, maxKey);
        if (val.isEmpty() && max.isEmpty()) return "-";
        if (!val.isEmpty() && !max.isEmpty()) return val + " / " + max;
        return !val.isEmpty() ? val : "-";
    }

    private static String safeGet(Map<String, String> row, String key) {
        String v = row.get(key);
        return v != null ? v.trim() : "";
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView txtSubject;
        final TextView txtCode;
        final TextView txtExpandArrow;
        final TextView txtSummaryLabel;
        final TextView txtSummaryValue;
        final LinearLayout layoutDetails;
        final LinearLayout containerDetailCols;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            txtSubject = itemView.findViewById(R.id.txt_subject);
            txtCode = itemView.findViewById(R.id.txt_code);
            txtExpandArrow = itemView.findViewById(R.id.txt_expand_arrow);
            txtSummaryLabel = itemView.findViewById(R.id.txt_summary_label);
            txtSummaryValue = itemView.findViewById(R.id.txt_summary_value);
            layoutDetails = itemView.findViewById(R.id.layout_details);
            containerDetailCols = itemView.findViewById(R.id.container_detail_cols);
        }
    }
}
