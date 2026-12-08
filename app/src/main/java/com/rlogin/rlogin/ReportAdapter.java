package com.rlogin.rlogin;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import java.util.List;

public class ReportAdapter extends RecyclerView.Adapter<ReportAdapter.ViewHolder> {
    private final List<SubjectItem> items;
    private boolean showDutyLeave = true; // Default: With OD first!

    public ReportAdapter(List<SubjectItem> items) {
        this.items = items;
    }

    public void setShowDutyLeave(boolean showDutyLeave) {
        this.showDutyLeave = showDutyLeave;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        boolean isBrutalist = ThemeManager.isBrutalist(parent.getContext());
        int layoutId = isBrutalist ? R.layout.item_subject_brutalist : R.layout.item_subject;
        View v = LayoutInflater.from(parent.getContext()).inflate(layoutId, parent, false);
        return new ViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        SubjectItem item = items.get(position);
        holder.txtName.setText(item.name);
        holder.txtCode.setText(item.code);

        String pctVal;
        int activeHeld;
        double activeAttended;
        if (showDutyLeave) {
            activeHeld = item.dutyTotalHeld > 0 ? item.dutyTotalHeld : item.totalHeld;
            activeAttended = item.dutyAttended;
            holder.txtHeld.setText(activeHeld > 0 ? String.valueOf(activeHeld) : "-");
            holder.txtAttended.setText(String.valueOf((int) activeAttended));
            pctVal = item.dutyPct.isEmpty() ? "-" : (item.dutyPct.contains("%") ? item.dutyPct : item.dutyPct + "%");
        } else {
            activeHeld = item.totalHeld;
            activeAttended = item.attended;
            holder.txtHeld.setText(activeHeld > 0 ? String.valueOf(activeHeld) : "-");
            holder.txtAttended.setText(String.valueOf((int) activeAttended));
            pctVal = item.pct.isEmpty() ? "-" : (item.pct.contains("%") ? item.pct : item.pct + "%");
        }
        holder.txtPct.setText(pctVal);

        boolean isBrutalist = ThemeManager.isBrutalist(holder.itemView.getContext());
        String pctStr = pctVal.replace("%", "").trim();
        Double parsedPct = null;
        try {
            double p = Double.parseDouble(pctStr);
            parsedPct = p;
            if (isBrutalist) {
                holder.txtPct.setTextColor(p >= 75.0 ? 0xFF11A677 : 0xFFD52C36);
            } else {
                holder.txtPct.setTextColor(p >= 75.0 ? 0xFF4CAF50 : 0xFFF44336);
            }
        } catch (Exception e) {
            holder.txtPct.setTextColor(isBrutalist ? 0xFFCD5535 : 0xFF002868);
        }

        bindBunkerStatus(holder.txtBunker, activeHeld, activeAttended, parsedPct, isBrutalist);
    }

    public static String computeBunkerText(int held, double attended) {
        if (held <= 0) return "";
        if (attended * 4.0 < held * 3.0) {
            int needed = (int) Math.ceil(3.0 * held - 4.0 * attended);
            if (needed < 1) needed = 1;
            return "Attend next " + needed + (needed == 1 ? " class" : " classes") + " for 75%";
        }
        int bunkable = (int) Math.floor((4.0 * attended) / 3.0 - held);
        if (bunkable > 0) {
            return "Safe to cut " + bunkable + (bunkable == 1 ? " class" : " classes");
        }
        return "At 75% threshold — don't miss next class";
    }

    private void bindBunkerStatus(TextView txtBunker, int held, double attended, Double parsedPct, boolean isBrutalist) {
        if (txtBunker == null) return;
        if (held <= 0) {
            if (parsedPct != null && parsedPct < 75.0) {
                txtBunker.setVisibility(View.VISIBLE);
                String msg = "Below 75% — attend next classes";
                txtBunker.setText(isBrutalist ? msg.toUpperCase() : msg);
                if (isBrutalist) {
                    txtBunker.setBackgroundResource(R.drawable.bg_neo_pill_danger);
                    txtBunker.setTextColor(0xFFFFFFFF);
                } else {
                    txtBunker.setBackgroundColor(0x1AF44336);
                    txtBunker.setTextColor(0xFFD32F2F);
                }
            } else {
                txtBunker.setVisibility(View.GONE);
            }
            return;
        }
        txtBunker.setVisibility(View.VISIBLE);
        String msg = computeBunkerText(held, attended);
        txtBunker.setText(isBrutalist ? msg.toUpperCase() : msg);

        if (attended * 4.0 < held * 3.0) {
            // Below 75%: danger
            if (isBrutalist) {
                txtBunker.setBackgroundResource(R.drawable.bg_neo_pill_danger);
                txtBunker.setTextColor(0xFFFFFFFF);
            } else {
                txtBunker.setBackgroundColor(0x1AF44336);
                txtBunker.setTextColor(0xFFD32F2F);
            }
        } else {
            int bunkable = (int) Math.floor((4.0 * attended) / 3.0 - held);
            if (bunkable > 0) {
                // Above 75% with margin: mint/green
                if (isBrutalist) {
                    txtBunker.setBackgroundResource(R.drawable.bg_neo_pill_mint);
                    txtBunker.setTextColor(0xFF1A1616);
                } else {
                    txtBunker.setBackgroundColor(0x1A4CAF50);
                    txtBunker.setTextColor(0xFF2E7D32);
                }
            } else {
                // Exactly at 75% threshold: warning yellow/amber
                if (isBrutalist) {
                    txtBunker.setBackgroundResource(R.drawable.bg_neo_pill_yellow);
                    txtBunker.setTextColor(0xFF1A1616);
                } else {
                    txtBunker.setBackgroundColor(0x1AFF9800);
                    txtBunker.setTextColor(0xFFE65100);
                }
            }
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        TextView txtName, txtCode, txtHeld, txtAttended, txtPct, txtBunker;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            txtName = itemView.findViewById(R.id.txt_name);
            txtCode = itemView.findViewById(R.id.txt_code);
            txtHeld = itemView.findViewById(R.id.txt_held);
            txtAttended = itemView.findViewById(R.id.txt_attended);
            txtPct = itemView.findViewById(R.id.txt_pct);
            txtBunker = itemView.findViewById(R.id.txt_bunker);
        }
    }
}
