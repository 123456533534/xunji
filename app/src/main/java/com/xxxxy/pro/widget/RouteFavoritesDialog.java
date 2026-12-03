package com.xxxxy.pro.widget;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import com.xxxxy.pro.R;
import com.xxxxy.pro.model.RouteLine;
import com.xxxxy.utils.GoUtils;
import com.xxxxy.pro.util.ElevationProfile;
import com.xxxxy.pro.util.RouteInterpolator;
import com.xxxxy.pro.util.RouteStore;

import java.util.ArrayList;
import java.util.List;

/**
 * 收藏线路列表弹窗：从首页路线栏「打开收藏」以 BottomSheet 弹出，地图留在弹窗下层；
 * 复用原收藏列表布局（dialog_route_favorites + route_favorite_item），单击载入、长按重命名/删除。
 */
public class RouteFavoritesDialog {

    /** 线路列表交互回调：载入、导入、导出全部、导出单条。后三个有默认实现，老调用方无需改动。 */
    public interface Callback {
        /**
         * @param line 用户点击的线路
         */
        void onPick(RouteLine line);

        /** 点击顶部「导入」。 */
        default void onImport() {
        }

        /** 点击顶部「导出」，导出全部收藏线路。 */
        default void onExportAll() {
        }

        /**
         * 长按某条线路后选择「导出这一条」。
         *
         * @param line 被选中的线路
         */
        default void onExport(RouteLine line) {
        }
    }

    /** 海拔图表高度的 SharedPreferences 键与默认/边界（单位 dp）。 */
    private static final String PREF_ELEV_CHART_HEIGHT_DP = "pref_elev_chart_height_dp";
    private static final int ELEV_CHART_HEIGHT_DEFAULT_DP = 220;
    private static final int ELEV_CHART_HEIGHT_MIN_DP = 120;
    private static final int ELEV_CHART_HEIGHT_MAX_DP = 480;

    private final Context context;
    private final RouteStore store;
    private final Callback callback;
    private final List<RouteLine> lines = new ArrayList<>();

    private BottomSheetDialog dialog;
    private FavoritesAdapter adapter;

    /**
     * @param context  上下文
     * @param store    收藏存储
     * @param callback 载入回调，可为 null
     */
    public RouteFavoritesDialog(Context context, RouteStore store, Callback callback) {
        this.context = context;
        this.store = store;
        this.callback = callback;
    }

    /** 构建并显示 BottomSheet 弹窗。 */
    public void show() {
        if (context == null || store == null) {
            return;
        }

        View content = LayoutInflater.from(context).inflate(R.layout.dialog_route_favorites, null);
        RecyclerView recyclerView = content.findViewById(R.id.rv_route_favorites);
        adapter = new FavoritesAdapter();
        recyclerView.setLayoutManager(new LinearLayoutManager(context));
        recyclerView.setAdapter(adapter);
        // 分隔线：沿用原 ListView 的 v2_line 一线分隔
        DividerItemDecoration divider = new DividerItemDecoration(context, DividerItemDecoration.VERTICAL);
        divider.setDrawable(new ColorDrawable(ContextCompat.getColor(context, R.color.v2_line)));
        recyclerView.addItemDecoration(divider);

        View importBtn = content.findViewById(R.id.btn_route_import);
        if (importBtn != null) {
            importBtn.setOnClickListener(v -> {
                if (callback != null) {
                    callback.onImport();
                }
            });
        }
        View exportAllBtn = content.findViewById(R.id.btn_route_export_all);
        if (exportAllBtn != null) {
            exportAllBtn.setOnClickListener(v -> {
                if (callback != null) {
                    callback.onExportAll();
                }
            });
        }
        View closeBtn = content.findViewById(R.id.btn_sheet_close);
        if (closeBtn != null) {
            closeBtn.setOnClickListener(v -> dismiss());
        }

        dialog = new BottomSheetDialog(context);
        dialog.setContentView(content);
        // 去掉 BottomSheet 自带矩形底，露出布局自身的圆角顶背景
        dialog.setOnShowListener(d -> {
            View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                sheet.setBackgroundColor(Color.TRANSPARENT);
                BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
                behavior.setSkipCollapsed(true);
            }
        });
        dialog.show();

        refresh();
    }

    /** 主动收起弹窗（取消/选中线路时调用）。 */
    public void dismiss() {
        if (dialog != null && dialog.isShowing()) {
            dialog.dismiss();
        }
    }

    /** @return 弹窗当前是否展示（导入完成后据此刷新列表）。 */
    public boolean isShowing() {
        return dialog != null && dialog.isShowing();
    }

    /** 从存储重新读取并刷新列表。 */
    public void refresh() {
        if (adapter == null) {
            return;
        }
        lines.clear();
        lines.addAll(store.listAll());
        adapter.notifyDataSetChanged();
        if (lines.isEmpty()) {
            GoUtils.DisplayToast(context, context.getString(R.string.route_fav_empty));
        }
    }

    /** 单击载入一条线路。 */
    private void onPick(int position) {
        if (position < 0 || position >= lines.size()) {
            return;
        }
        RouteLine picked = lines.get(position);
        if (callback != null) {
            callback.onPick(picked);
        }
        dismiss();
    }

    /** 长按弹出重命名/删除菜单。 */
    private void showItemMenu(View anchor, final int position) {
        if (position < 0 || position >= lines.size()) {
            return;
        }
        final RouteLine line = lines.get(position);

        PopupMenu menu = new PopupMenu(context, anchor);
        menu.setGravity(Gravity.END | Gravity.BOTTOM);
        menu.getMenu().add(context.getString(R.string.route_fav_elevation));
        menu.getMenu().add(context.getString(R.string.route_fav_rename));
        menu.getMenu().add(context.getString(R.string.route_fav_delete));
        menu.getMenu().add(context.getString(R.string.route_fav_export));
        menu.setOnMenuItemClickListener(item -> {
            String title = item.getTitle().toString();
            if (context.getString(R.string.route_fav_elevation).equals(title)) {
                showElevationDialog(line);
                return true;
            }
            if (context.getString(R.string.route_fav_rename).equals(title)) {
                showRenameDialog(line);
                return true;
            }
            if (context.getString(R.string.route_fav_delete).equals(title)) {
                showDeleteDialog(line);
                return true;
            }
            if (context.getString(R.string.route_fav_export).equals(title)) {
                menu.dismiss();
                if (callback != null) {
                    callback.onExport(line);
                }
                return true;
            }
            return false;
        });
        menu.show();
    }

    /** 重命名确认弹窗。 */
    private void showRenameDialog(final RouteLine line) {
        final EditText input = new EditText(context);
        input.setHint(R.string.route_save_name_hint);
        input.setText(line.getName());
        input.setSelection(input.getText().length());

        new AlertDialog.Builder(context)
                .setTitle(R.string.route_fav_rename)
                .setView(input)
                .setPositiveButton(android.R.string.ok, (dialog123, which) -> {
                    String name = input.getText().toString();
                    if (!name.trim().isEmpty()) {
                        store.rename(line.getId(), name);
                        refresh();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** 删除确认弹窗。 */
    private void showDeleteDialog(final RouteLine line) {
        new AlertDialog.Builder(context)
                .setTitle(R.string.route_fav_delete)
                .setMessage(R.string.route_fav_delete_confirm)
                .setPositiveButton(android.R.string.ok, (dialog12, which) -> {
                    store.delete(line.getId());
                    refresh();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** 海拔曲线弹窗：里程-海拔剖面图 + 总里程/最高/最低/爬升/下降统计。 */
    private void showElevationDialog(RouteLine line) {
        final ElevationProfile.Stats stats = ElevationProfile.build(line.getNodes());
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_elevation, null);

        TextView title = view.findViewById(R.id.tv_elevation_title);
        TextView statsView = view.findViewById(R.id.tv_elevation_stats);
        ElevationChartView chart = view.findViewById(R.id.elevation_chart);
        View dragHandle = view.findViewById(R.id.elevation_drag_handle);

        if (title != null) {
            title.setText(line.getName());
        }
        // 恢复上次记住的图表高度
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
        int heightDp = sp.getInt(PREF_ELEV_CHART_HEIGHT_DP, ELEV_CHART_HEIGHT_DEFAULT_DP);
        applyChartHeightDp(chart, heightDp);
        // 拖动把手：上下拖动改图表高度，松手后记住
        attachHeightDrag(dragHandle, chart, sp);

        if (stats != null && !stats.points.isEmpty()) {
            chart.setStats(stats);
            if (statsView != null) {
                statsView.setText(context.getString(R.string.route_elev_stats,
                        formatDistance(stats.totalMeters),
                        formatAlt(stats.maxAlt), formatAlt(stats.minAlt),
                        formatAlt(stats.ascent), formatAlt(stats.descent),
                        formatAlt(stats.avgAlt), formatGrade(stats.maxGrade),
                        formatAlt(stats.startAlt), formatAlt(stats.endAlt)));
            }
        } else if (statsView != null) {
            statsView.setText(R.string.route_elev_no_data);
        }

        new AlertDialog.Builder(context)
                .setView(view)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    /** 把 dp 高度（带边界钳制）应用到图表布局参数。 */
    private void applyChartHeightDp(ElevationChartView chart, int heightDp) {
        if (chart == null) {
            return;
        }
        int clamped = Math.max(ELEV_CHART_HEIGHT_MIN_DP,
                Math.min(ELEV_CHART_HEIGHT_MAX_DP, heightDp));
        float density = context.getResources().getDisplayMetrics().density;
        ViewGroup.LayoutParams lp = chart.getLayoutParams();
        if (lp != null) {
            lp.height = Math.round(clamped * density);
            chart.setLayoutParams(lp);
        }
    }

    /** 给把手绑上下拖动：记录按下时的高度，移动量换算成 dp 实时改高度，松手保存。 */
    private void attachHeightDrag(View handle, ElevationChartView chart, SharedPreferences sp) {
        if (handle == null || chart == null) {
            return;
        }
        handle.setOnTouchListener(new View.OnTouchListener() {
            float startY;
            int startHeightPx;
            int currentHeightPx;
            float density = context.getResources().getDisplayMetrics().density;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startY = event.getY();
                        ViewGroup.LayoutParams lp = chart.getLayoutParams();
                        startHeightPx = lp != null ? lp.height : chart.getHeight();
                        currentHeightPx = startHeightPx;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int deltaPx = Math.round(event.getY() - startY);
                        int newPx = startHeightPx + deltaPx;
                        int minPx = Math.round(ELEV_CHART_HEIGHT_MIN_DP * density);
                        int maxPx = Math.round(ELEV_CHART_HEIGHT_MAX_DP * density);
                        newPx = Math.max(minPx, Math.min(maxPx, newPx));
                        ViewGroup.LayoutParams cur = chart.getLayoutParams();
                        if (cur != null && cur.height != newPx) {
                            cur.height = newPx;
                            chart.setLayoutParams(cur);
                        }
                        currentHeightPx = newPx;
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        int finalDp = Math.round(currentHeightPx / density);
                        sp.edit().putInt(PREF_ELEV_CHART_HEIGHT_DP, finalDp).apply();
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    /** 里程文案：≥1000m 显示 km（1 位小数），否则整数米。 */
    private static String formatDistance(double meters) {
        return meters >= 1000.0
                ? String.format(java.util.Locale.US, "%.2f km", meters / 1000.0)
                : String.format(java.util.Locale.US, "%.0f m", meters);
    }

    /** 海拔文案：整数米。 */
    private static String formatAlt(double meters) {
        return String.format(java.util.Locale.US, "%.0f m", meters);
    }

    /** 坡度文案：百分比，1 位小数。 */
    private static String formatGrade(double percent) {
        return String.format(java.util.Locale.US, "%.1f%%", percent);
    }

    /** 收藏行 ViewHolder：缓存行内控件，点击/长按在此绑定，避免滚动时重复 findViewById。 */
    private class FavoritesHolder extends RecyclerView.ViewHolder {
        final TextView name;
        final TextView subtitle;
        final RouteThumbView thumb;

        FavoritesHolder(View itemView) {
            super(itemView);
            name = itemView.findViewById(R.id.tv_fav_name);
            subtitle = itemView.findViewById(R.id.tv_fav_subtitle);
            thumb = itemView.findViewById(R.id.iv_fav_thumb);
            itemView.setOnClickListener(v -> {
                int pos = getAdapterPosition();
                if (pos != RecyclerView.NO_POSITION) {
                    onPick(pos);
                }
            });
            itemView.setOnLongClickListener(v -> {
                int pos = getAdapterPosition();
                if (pos != RecyclerView.NO_POSITION) {
                    showItemMenu(v, pos);
                }
                return true;
            });
        }
    }

    /** 收藏行适配器：RecyclerView 版，原生嵌套滚动配合 BottomSheet 不抢滑动手势。 */
    private class FavoritesAdapter extends RecyclerView.Adapter<FavoritesHolder> {
        @Override
        public int getItemCount() {
            return lines.size();
        }

        @Override
        public FavoritesHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(context).inflate(R.layout.route_favorite_item, parent, false);
            return new FavoritesHolder(view);
        }

        @Override
        public void onBindViewHolder(FavoritesHolder holder, int position) {
            RouteLine line = lines.get(position);
            if (holder.name != null) {
                holder.name.setText(line.getName());
            }
            if (holder.subtitle != null) {
                int pointCount = line.getNodes() == null ? 0 : line.getNodes().size();
                holder.subtitle.setText(context.getString(R.string.route_fav_subtitle,
                        formatDistance(RouteInterpolator.totalMeters(line.getNodes())), pointCount));
            }
            if (holder.thumb != null) {
                holder.thumb.setRouteLine(line);
            }
        }
    }
}
