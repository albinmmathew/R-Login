package com.rlogin.rlogin;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class CourseSectionAdapter extends RecyclerView.Adapter<CourseSectionAdapter.ViewHolder> {

    public interface OnResourceActionListener {
        void onOpenOrDownload(MoodleApiClient.CourseResourceItem item);
        void onDeleteDownload(MoodleApiClient.CourseResourceItem item);
        File resolveLocalFile(MoodleApiClient.CourseResourceItem item);
    }

    private final List<MoodleApiClient.CourseSection> sections = new ArrayList<>();
    private final Set<Long> collapsedSectionIds = new HashSet<>();
    private final Set<String> downloadingItemIds = new HashSet<>();
    private final OnResourceActionListener listener;

    public CourseSectionAdapter(OnResourceActionListener listener) {
        this.listener = listener;
    }

    public void updateSections(List<MoodleApiClient.CourseSection> newSections) {
        sections.clear();
        collapsedSectionIds.clear();
        if (newSections != null) {
            sections.addAll(newSections);
        }
        notifyDataSetChanged();
    }

    public boolean isItemDownloading(String itemId) {
        return itemId != null && downloadingItemIds.contains(itemId);
    }

    public void setItemDownloading(String itemId, boolean downloading) {
        if (itemId == null) return;
        if (downloading) {
            downloadingItemIds.add(itemId);
        } else {
            downloadingItemIds.remove(itemId);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        boolean isBrutalist = ThemeManager.isBrutalist(parent.getContext());
        int layoutId = isBrutalist
                ? R.layout.item_course_section_brutalist
                : R.layout.item_course_section;
        View v = LayoutInflater.from(parent.getContext()).inflate(layoutId, parent, false);
        return new ViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        MoodleApiClient.CourseSection section = sections.get(position);
        Context ctx = holder.itemView.getContext();
        boolean isBrutalist = ThemeManager.isBrutalist(ctx);
        boolean isCollapsed = collapsedSectionIds.contains(section.id);

        holder.txtSectionName.setText(isBrutalist
                ? section.name.toUpperCase(Locale.ROOT)
                : section.name);
        holder.txtSectionToggle.setText(isCollapsed ? "▸" : "▾");
        holder.dividerHeader.setVisibility(isCollapsed ? View.GONE : View.VISIBLE);
        holder.containerItems.setVisibility(isCollapsed ? View.GONE : View.VISIBLE);

        holder.layoutSectionHeader.setOnClickListener(v -> {
            if (collapsedSectionIds.contains(section.id)) {
                collapsedSectionIds.remove(section.id);
            } else {
                collapsedSectionIds.add(section.id);
            }
            notifyItemChanged(holder.getBindingAdapterPosition());
        });

        holder.containerItems.removeAllViews();
        if (!isCollapsed) {
            LayoutInflater inflater = LayoutInflater.from(ctx);
            int resLayout = isBrutalist
                    ? R.layout.item_course_resource_brutalist
                    : R.layout.item_course_resource;

            for (int i = 0; i < section.items.size(); i++) {
                MoodleApiClient.CourseResourceItem item = section.items.get(i);
                View rowView = inflater.inflate(resLayout, holder.containerItems, false);

                TextView txtBadge = rowView.findViewById(R.id.txt_badge);
                TextView txtTitle = rowView.findViewById(R.id.txt_title);
                TextView txtMeta = rowView.findViewById(R.id.txt_meta);
                ProgressBar progressDownloading = rowView.findViewById(R.id.progress_item);
                View layoutActions = rowView.findViewById(R.id.layout_actions);
                TextView btnOpenOrDownload = rowView.findViewById(R.id.btn_primary_action);
                TextView btnDelete = rowView.findViewById(R.id.btn_delete_action);
                View rowMain = rowView.findViewById(R.id.row_main);
                View dividerItem = rowView.findViewById(R.id.divider_item);

                if (i == section.items.size() - 1 && dividerItem != null) {
                    dividerItem.setVisibility(View.GONE);
                }

                txtBadge.setText(getExtensionBadge(item));
                txtTitle.setText(item.title);

                boolean isLink = item.externalUrl != null && !item.externalUrl.isEmpty();
                File localFile = !isLink && listener != null ? listener.resolveLocalFile(item) : null;
                boolean isCached = localFile != null && localFile.exists() && localFile.length() > 0;
                boolean isDownloading = item.id != null && downloadingItemIds.contains(item.id);

                String sizeStr = formatFileSize(item.filesize);
                List<String> metaParts = new ArrayList<>();
                if (!sizeStr.isEmpty()) metaParts.add(sizeStr);
                if (isCached) metaParts.add(isBrutalist ? "DOWNLOADED" : "Downloaded");
                if (!metaParts.isEmpty()) {
                    txtMeta.setVisibility(View.VISIBLE);
                    txtMeta.setText(String.join(" • ", metaParts));
                } else {
                    txtMeta.setVisibility(View.GONE);
                }

                if (isDownloading) {
                    progressDownloading.setVisibility(View.VISIBLE);
                    layoutActions.setVisibility(View.GONE);
                    rowMain.setEnabled(false);
                } else {
                    progressDownloading.setVisibility(View.GONE);
                    layoutActions.setVisibility(View.VISIBLE);
                    rowMain.setEnabled(true);

                    String actionText;
                    if (isLink || isCached) {
                        actionText = isBrutalist ? "OPEN" : "Open";
                    } else {
                        actionText = isBrutalist ? "DOWNLOAD" : "Download";
                    }
                    btnOpenOrDownload.setText(actionText);
                    btnDelete.setVisibility(isCached ? View.VISIBLE : View.GONE);

                    View.OnClickListener openClick = v -> {
                        if (listener != null) listener.onOpenOrDownload(item);
                    };
                    rowMain.setOnClickListener(openClick);
                    btnOpenOrDownload.setOnClickListener(openClick);

                    btnDelete.setOnClickListener(v -> {
                        if (listener != null) listener.onDeleteDownload(item);
                    });
                }

                holder.containerItems.addView(rowView);
            }
        }
    }

    private static String getExtensionBadge(MoodleApiClient.CourseResourceItem item) {
        if ("url".equals(item.modname) || (item.externalUrl != null && !item.externalUrl.isEmpty())) {
            return "LINK";
        }
        String name = item.filename != null && !item.filename.isEmpty() ? item.filename : item.title;
        if (name != null) {
            int dot = name.lastIndexOf('.');
            if (dot != -1 && dot < name.length() - 1) {
                String ext = name.substring(dot + 1).toUpperCase(Locale.ROOT);
                return ext.length() > 5 ? ext.substring(0, 5) : ext;
            }
        }
        String mime = item.mimetype != null ? item.mimetype.toLowerCase(Locale.ROOT) : "";
        if (mime.contains("pdf")) return "PDF";
        if (mime.contains("word")) return "DOCX";
        if (mime.contains("presentation") || mime.contains("powerpoint")) return "PPTX";
        if (mime.contains("spreadsheet") || mime.contains("excel")) return "XLSX";
        return "FILE";
    }

    private static String formatFileSize(long bytes) {
        if (bytes <= 0) return "";
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    @Override
    public int getItemCount() {
        return sections.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final View layoutSectionHeader;
        final TextView txtSectionName;
        final TextView txtSectionToggle;
        final View dividerHeader;
        final LinearLayout containerItems;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            layoutSectionHeader = itemView.findViewById(R.id.section_header);
            txtSectionName = itemView.findViewById(R.id.txt_section_name);
            txtSectionToggle = itemView.findViewById(R.id.txt_section_toggle);
            dividerHeader = itemView.findViewById(R.id.section_divider);
            containerItems = itemView.findViewById(R.id.container_resources);
        }
    }
}
