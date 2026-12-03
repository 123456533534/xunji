package com.xxxxy.pro.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

import androidx.core.content.ContextCompat;

import com.xxxxy.pro.R;
import com.xxxxy.pro.model.RouteLine;
import com.xxxxy.pro.model.RouteNode;

import java.util.List;

/**
 * 收藏线路列表里的路线形状缩略图：把线路节点的经纬度等比缩放画进一个小方块，
 * 一眼看出路线走向。纯本地 Canvas 绘制，不联网、不用地图底图、不做坐标转换。
 */
public class RouteThumbView extends View {

    /** 一个点的投影坐标（View 内部像素坐标）。 */
    public static final class Projected {
        public final float x;
        public final float y;

        public Projected(float x, float y) {
            this.x = x;
            this.y = y;
        }
    }

    /** 投影结果：所有点的像素坐标。 */
    private Projected[] projected = new Projected[0];
    private boolean closed;

    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int accentColor;
    private int bgColor;

    public RouteThumbView(Context context) {
        super(context);
        init(context);
    }

    public RouteThumbView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public RouteThumbView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        accentColor = ContextCompat.getColor(context, R.color.v2_accent);
        bgColor = ContextCompat.getColor(context, R.color.v2_accent_8);
        linePaint.setColor(accentColor);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(dp(2.5f));
        linePaint.setStrokeJoin(Paint.Join.ROUND);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        bgPaint.setColor(bgColor);
        bgPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(accentColor);
        dotPaint.setStyle(Paint.Style.FILL);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    /** 设置要画的线路；空线路画一个占位圆点。 */
    public void setRouteLine(RouteLine line) {
        if (line == null || line.getNodes() == null) {
            projected = new Projected[0];
            closed = false;
        } else {
            closed = line.isClosed();
            projected = project(line.getNodes(), getWidth(), getHeight(), dp(7f));
        }
        invalidate();
    }

    /**
     * 把节点经纬度等比缩放投影到 [padding, size-padding] 的正方形区域内，保持形状比例（不变形）。
     * 纬度向下递增对应屏幕 y 向下（南在下）；经度用 cos(中位纬度) 校正，避免高纬度被横向拉长。
     * 纯函数，便于 JVM 单测。
     */
    public static Projected[] project(List<RouteNode> nodes, int width, int height, float padding) {
        if (nodes == null || nodes.isEmpty() || width <= 0 || height <= 0) {
            return new Projected[0];
        }
        int count = nodes.size();
        double minLat = Double.POSITIVE_INFINITY;
        double maxLat = Double.NEGATIVE_INFINITY;
        double minLng = Double.POSITIVE_INFINITY;
        double maxLng = Double.NEGATIVE_INFINITY;
        int valid = 0;
        for (RouteNode node : nodes) {
            if (node == null || Double.isNaN(node.getLat()) || Double.isNaN(node.getLng())
                    || Double.isInfinite(node.getLat()) || Double.isInfinite(node.getLng())) {
                continue;
            }
            minLat = Math.min(minLat, node.getLat());
            maxLat = Math.max(maxLat, node.getLat());
            minLng = Math.min(minLng, node.getLng());
            maxLng = Math.max(maxLng, node.getLng());
            valid++;
        }
        if (valid == 0) {
            return new Projected[0];
        }

        float size = Math.min(width, height);
        float inner = Math.max(1f, size - padding * 2f);
        float left = (width - size) / 2f + padding;
        float top = (height - size) / 2f + padding;

        double latSpan = maxLat - minLat;
        double midLat = (maxLat + minLat) / 2.0D;
        double cosLat = Math.cos(Math.toRadians(midLat));
        double lngSpan = (maxLng - minLng) * Math.max(0.01D, cosLat);

        // 全部点重合（或跨度极小）：统一画在中心，避免除零。
        if (latSpan <= 1e-12D && lngSpan <= 1e-12D) {
            Projected[] result = new Projected[count];
            float cx = left + inner / 2f;
            float cy = top + inner / 2f;
            for (int i = 0; i < count; i++) {
                result[i] = new Projected(cx, cy);
            }
            return result;
        }

        double scale = inner / Math.max(latSpan, lngSpan);
        double usedW = lngSpan * scale;
        double usedH = latSpan * scale;
        // x 以 midLng 为基准（点相对中位经度偏移，正负都有），故基准线落在区域正中；
        // y 以 maxLat 为基准（偏移恒为非负），故基准线落在区域上边并按 usedH 居中。
        float offsetX = left + inner / 2f;
        float offsetY = top + (inner - (float) usedH) / 2f;
        double midLng = (minLng + maxLng) / 2.0D;

        Projected[] result = new Projected[count];
        for (int i = 0; i < count; i++) {
            RouteNode node = nodes.get(i);
            if (node == null || Double.isNaN(node.getLat()) || Double.isNaN(node.getLng())
                    || Double.isInfinite(node.getLat()) || Double.isInfinite(node.getLng())) {
                result[i] = new Projected((float) (offsetX + usedW / 2.0D), (float) (offsetY + usedH / 2.0D));
                continue;
            }
            float x = (float) (offsetX + (node.getLng() - midLng) * cosLat * scale);
            float y = (float) (offsetY + (maxLat - node.getLat()) * scale);
            result[i] = new Projected(x, y);
        }
        return result;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        float radius = dp(10f);
        canvas.drawRoundRect(0f, 0f, w, h, radius, radius, bgPaint);

        if (projected.length == 0) {
            canvas.drawCircle(w / 2f, h / 2f, dp(4f), dotPaint);
            return;
        }
        if (projected.length == 1) {
            canvas.drawCircle(projected[0].x, projected[0].y, dp(4f), dotPaint);
            return;
        }

        Path path = new Path();
        path.moveTo(projected[0].x, projected[0].y);
        for (int i = 1; i < projected.length; i++) {
            path.lineTo(projected[i].x, projected[i].y);
        }
        if (closed) {
            path.close();
        }
        canvas.drawPath(path, linePaint);
    }
}
