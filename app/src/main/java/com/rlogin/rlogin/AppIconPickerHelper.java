package com.rlogin.rlogin;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import java.util.List;

/**
 * Binds and manages the horizontal App Icon preview carousel inside {@link SettingsActivity}.
 * Selection changes only the home-screen launcher icon and remains independent of {@link ThemeManager}.
 */
final class AppIconPickerHelper {

    private static final int CARD_WIDTH_DP = 132;
    private static final List<AppIconManager.IconSpec> OPTIONS = AppIconManager.getOrderedSpecs();

    private AppIconPickerHelper() {}

    static void setup(Activity activity) {
        RecyclerView carousel = activity.findViewById(R.id.recycler_icon_carousel);
        LinearLayout dotsLayout = activity.findViewById(R.id.layout_icon_dots);
        MaterialButton applyButton = activity.findViewById(R.id.btn_apply_app_icon);
        if (carousel == null || dotsLayout == null || applyButton == null) {
            return;
        }

        final float density = activity.getResources().getDisplayMetrics().density;
        final int cardWidthPx = Math.round(CARD_WIDTH_DP * density);
        final int activeColor = resolveThemeColor(activity, androidx.appcompat.R.attr.colorPrimary, 0xFF002868);
        final int inactiveTextColor = resolveThemeColor(
                activity, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF666666);

        final State state = new State();
        state.activeKey = AppIconManager.getSavedIcon(activity);
        state.focusedIndex = findIndexForKey(state.activeKey);

        LinearLayoutManager lm = new LinearLayoutManager(activity, LinearLayoutManager.HORIZONTAL, false);
        carousel.setLayoutManager(lm);

        PagerSnapHelper snapHelper = new PagerSnapHelper();
        snapHelper.attachToRecyclerView(carousel);

        final CarouselAdapter adapter = new CarouselAdapter(activity, state, activeColor, inactiveTextColor, pos -> {
            if (pos != state.focusedIndex) {
                View targetView = lm.findViewByPosition(pos);
                int[] snapDist = targetView != null ? snapHelper.calculateDistanceToFinalSnap(lm, targetView) : null;
                if (snapDist != null && (snapDist[0] != 0 || snapDist[1] != 0)) {
                    carousel.smoothScrollBy(snapDist[0], snapDist[1]);
                } else {
                    carousel.smoothScrollToPosition(pos);
                }
            } else {
                applyOption(activity, carousel.getAdapter(), dotsLayout, applyButton, state, pos, activeColor);
            }
        });
        carousel.setAdapter(adapter);

        carousel.addOnLayoutChangeListener((v, left, top, right, bottom, oL, oT, oR, oB) -> {
            int width = right - left;
            int expectedPad = Math.max(0, (width - cardWidthPx) / 2);
            if (carousel.getPaddingStart() != expectedPad) {
                carousel.post(() -> {
                    carousel.setPaddingRelative(expectedPad, 0, expectedPad, 0);
                    lm.scrollToPositionWithOffset(state.focusedIndex, 0);
                    carousel.post(() -> {
                        View focused = lm.findViewByPosition(state.focusedIndex);
                        if (focused != null) {
                            int[] d = snapHelper.calculateDistanceToFinalSnap(lm, focused);
                            if (d != null && (d[0] != 0 || d[1] != 0)) {
                                carousel.scrollBy(d[0], d[1]);
                            }
                        }
                        applyCenterTransforms(carousel);
                    });
                });
            }
        });

        carousel.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                applyCenterTransforms(rv);
                View snapView = snapHelper.findSnapView(lm);
                if (snapView != null) {
                    int pos = rv.getChildAdapterPosition(snapView);
                    if (pos != RecyclerView.NO_POSITION && pos != state.focusedIndex) {
                        state.focusedIndex = pos;
                        updateDots(dotsLayout, OPTIONS.size(), pos, activeColor, density);
                        updateApplyButton(applyButton, state);
                    }
                }
            }
        });

        applyButton.setOnClickListener(v ->
                applyOption(activity, adapter, dotsLayout, applyButton, state, state.focusedIndex, activeColor));

        lm.scrollToPositionWithOffset(state.focusedIndex, 0);
        updateDots(dotsLayout, OPTIONS.size(), state.focusedIndex, activeColor, density);
        updateApplyButton(applyButton, state);
        carousel.post(() -> applyCenterTransforms(carousel));
    }

    private static void applyOption(
            Activity activity,
            RecyclerView.Adapter<?> adapter,
            LinearLayout dotsLayout,
            MaterialButton applyButton,
            State state,
            int index,
            int activeColor) {
        if (index < 0 || index >= OPTIONS.size()) return;
        AppIconManager.IconSpec option = OPTIONS.get(index);
        boolean changed = AppIconManager.setAppIcon(activity, option.key);
        state.activeKey = option.key;
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
        updateDots(dotsLayout, OPTIONS.size(), state.focusedIndex, activeColor,
                activity.getResources().getDisplayMetrics().density);
        updateApplyButton(applyButton, state);
        if (changed) {
            AppSnackbar.showShort(
                    activity,
                    "App icon set to " + AppIconManager.getVariantDisplayName(option.key)
            );
        }
    }

    private static void applyCenterTransforms(RecyclerView recycler) {
        int width = recycler.getWidth();
        if (width <= 0) return;
        float center = width / 2f;
        for (int i = 0; i < recycler.getChildCount(); i++) {
            View child = recycler.getChildAt(i);
            float childCenter = (child.getLeft() + child.getRight()) / 2f;
            float normDist = Math.min(1f, Math.abs(center - childCenter) / (center * 0.85f));
            float scale = 1.0f - (normDist * 0.14f);
            float alpha = 1.0f - (normDist * 0.34f);
            child.setScaleX(scale);
            child.setScaleY(scale);
            child.setAlpha(alpha);
        }
    }

    private static void updateDots(
            LinearLayout dotsLayout, int count, int activeIdx, int activeColor, float density) {
        if (dotsLayout.getChildCount() != count) {
            dotsLayout.removeAllViews();
            int gapPx = Math.round(6 * density);
            for (int i = 0; i < count; i++) {
                View dot = new View(dotsLayout.getContext());
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        Math.round(7 * density), Math.round(7 * density));
                lp.setMargins(gapPx / 2, 0, gapPx / 2, 0);
                dot.setLayoutParams(lp);
                dotsLayout.addView(dot);
            }
        }
        int heightPx = Math.round(7 * density);
        for (int i = 0; i < count; i++) {
            View dot = dotsLayout.getChildAt(i);
            boolean focused = (i == activeIdx);
            ViewGroup.LayoutParams lp = dot.getLayoutParams();
            lp.width = Math.round((focused ? 20 : 7) * density);
            lp.height = heightPx;
            dot.setLayoutParams(lp);

            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(heightPx / 2f);
            bg.setColor(focused ? activeColor : 0x44888888);
            dot.setBackground(bg);
        }
    }

    private static void updateApplyButton(MaterialButton button, State state) {
        AppIconManager.IconSpec focusedOption = OPTIONS.get(state.focusedIndex);
        boolean isAlreadyActive = focusedOption.key.equals(state.activeKey);
        if (isAlreadyActive) {
            button.setEnabled(false);
            button.setAlpha(0.65f);
            button.setText("Active Home Icon \u2713");
        } else {
            button.setEnabled(true);
            button.setAlpha(1.0f);
            button.setText("Apply " + focusedOption.shortTitle);
        }
    }

    private static int findIndexForKey(String key) {
        for (int i = 0; i < OPTIONS.size(); i++) {
            if (OPTIONS.get(i).key.equals(key)) {
                return i;
            }
        }
        return 0;
    }

    private static int resolveThemeColor(Context context, int attrResId, int fallbackColor) {
        TypedValue outValue = new TypedValue();
        if (context.getTheme().resolveAttribute(attrResId, outValue, true)) {
            return outValue.data;
        }
        return fallbackColor;
    }

    private static final class State {
        String activeKey = AppIconManager.ICON_CLASSIC_LIGHT;
        int focusedIndex = 0;
    }

    private interface OnCardTapListener {
        void onTap(int position);
    }

    private static final class CarouselAdapter extends RecyclerView.Adapter<CarouselAdapter.VH> {
        private final Context context;
        private final State state;
        private final int activeColor;
        private final int inactiveTextColor;
        private final OnCardTapListener listener;

        CarouselAdapter(Context context, State state, int activeColor,
                        int inactiveTextColor, OnCardTapListener listener) {
            this.context = context;
            this.state = state;
            this.activeColor = activeColor;
            this.inactiveTextColor = inactiveTextColor;
            this.listener = listener;
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(context).inflate(R.layout.item_icon_carousel, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            AppIconManager.IconSpec opt = OPTIONS.get(position);
            float density = context.getResources().getDisplayMetrics().density;
            boolean isActive = opt.key.equals(state.activeKey);

            AppIconManager.bindIconPreview(holder.cardPreview, holder.imgIcon, opt.key, 0x33888888);

            holder.txtTitle.setText(opt.shortTitle);

            holder.cardItem.setStrokeColor(isActive ? activeColor : 0x33888888);
            holder.cardItem.setStrokeWidth(Math.round((isActive ? 2f : 1f) * density));

            holder.txtStatus.setText(isActive ? "Active \u2713" : opt.subtitle);
            holder.txtStatus.setTextColor(isActive ? activeColor : inactiveTextColor);

            holder.cardItem.setOnClickListener(v -> {
                int adapterPos = holder.getAdapterPosition();
                if (adapterPos != RecyclerView.NO_POSITION) {
                    listener.onTap(adapterPos);
                }
            });
        }

        @Override
        public int getItemCount() {
            return OPTIONS.size();
        }

        static final class VH extends RecyclerView.ViewHolder {
            final MaterialCardView cardItem;
            final MaterialCardView cardPreview;
            final ImageView imgIcon;
            final TextView txtTitle;
            final TextView txtStatus;

            VH(@NonNull View itemView) {
                super(itemView);
                cardItem = itemView.findViewById(R.id.card_carousel_item);
                cardPreview = itemView.findViewById(R.id.card_carousel_preview);
                imgIcon = itemView.findViewById(R.id.img_carousel_icon);
                txtTitle = itemView.findViewById(R.id.txt_carousel_title);
                txtStatus = itemView.findViewById(R.id.txt_carousel_status);
            }
        }
    }
}
