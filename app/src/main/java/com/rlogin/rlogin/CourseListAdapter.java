package com.rlogin.rlogin;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import java.util.List;

public class CourseListAdapter extends RecyclerView.Adapter<CourseListAdapter.ViewHolder> {

    public interface OnCourseClickListener {
        void onCourseClick(MoodleApiClient.CourseSummary course);
    }

    private final List<MoodleApiClient.CourseSummary> items = new ArrayList<>();
    private final OnCourseClickListener listener;

    public CourseListAdapter(OnCourseClickListener listener) {
        this.listener = listener;
    }

    public void updateList(List<MoodleApiClient.CourseSummary> courses) {
        items.clear();
        if (courses != null) {
            items.addAll(courses);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        boolean isBrutalist = ThemeManager.isBrutalist(parent.getContext());
        int layoutId = isBrutalist
                ? R.layout.item_course_summary_brutalist
                : R.layout.item_course_summary;
        View v = LayoutInflater.from(parent.getContext()).inflate(layoutId, parent, false);
        return new ViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        MoodleApiClient.CourseSummary course = items.get(position);
        holder.txtTitle.setText(course.title);
        if (course.shortname != null && !course.shortname.isEmpty()) {
            holder.txtShort.setVisibility(View.VISIBLE);
            holder.txtShort.setText(course.shortname);
        } else {
            holder.txtShort.setVisibility(View.GONE);
        }
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onCourseClick(course);
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView txtTitle;
        final TextView txtShort;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            txtTitle = itemView.findViewById(R.id.txt_course_title);
            txtShort = itemView.findViewById(R.id.txt_course_short);
        }
    }
}
