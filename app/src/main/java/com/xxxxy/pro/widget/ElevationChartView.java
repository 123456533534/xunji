package com.xxxxy.pro.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import androidx.core.content.ContextCompat;

import com.xxxxy.pro.R;
import com.xxxxy.pro.util.ElevationProfile;

import java.util.List;

/**
 * 里程-海拔剖面图：用 Canvas 纯绘制折线 + 面积填充 + 坐标轴刻度 + 最高/最低点标注。
 * 数据来自 {@link ElevationProfile.Stats}，不依赖任何图表库。
 */
public class ElevationChartView extends View {

    private ElevationProfile.Stats stats;

    private final Paint axisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pointPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int accentColor;
    private int textSecondaryColor;
    private int borderColor;

    /** 绘图区内边距（像素），给坐标轴刻度文字留位。 */
    private final int padLeft;
    private final int padRight;
    private final int padTop;
    private final int padBottom;

    public ElevationChartView(Context context) {
        this(context, null);
    }

    public ElevationChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        accentColor = ContextCompat.getColor(context, R.color.dark_accent);
        textSecondaryColor = ContextCompat.getColor(context, R.color.text_secondary);
        borderColor = ContextCompat.getColor(context, R.color.dark_border);

        float density = getResources().getDisplayMetrics().density;
        padLeft = (int) (42 * density);
        padRight = (int) (14 * density);
        padTop = (int) (20 * density);
        padBottom = (int) (30 * density);

        axisPaint.setColor(borderColor);
        axisPaint.setStrokeWidth(1.5f * density);
        axisPaint.setStyle(Paint.Style.STROKE);

        gridPaint.setColor(borderColor);
        gridPaint.setStrokeWidth(1f * density);
        gridPaint.setStyle(Paint.Style.STROKE);

        labelPaint.setColor(textSecondaryColor);
        labelPaint.setTextSize(11 * density);

        linePaint.setColor(accentColor);
        linePaint.setStrokeWidth(2.5f * density);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeJoin(Paint.Join.ROUND);
        linePaint.setStrokeCap(Paint.Cap.ROUND);

        fillPaint.setStyle(Paint.Style.FILL);

        pointPaint.setColor(accentColor);
        pointPaint.setStyle(Paint.Style.FILL);
    }

    /** 设置剖面数据并刷新绘制。 */
    public void setStats(ElevationProfile.Stats stats) {
        this.stats = stats;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (stats == null || stats.points == null || stats.points.isEmpty() || w <= 0 || h <= 0) {
            return;
        }

        int left = padLeft;
        int right = w - padRight;
        int top = padTop;
        int bottom = h - padBottom;
        int chartW = right - left;
        int chartH = bottom - top;
        if (chartW <= 0 || chartH <= 0) {
            return;
        }

        List<ElevationProfile.Point> points = stats.points;
        double maxM = stats.totalMeters > 0 ? stats.totalMeters : 1.0;
        double span = stats.maxAlt - stats.minAlt;
        // 全平线时给一个最小跨度，避免除零、折线贴边
        double padAlt = span > 0 ? span * 0.15 : 5.0;
        double altMin = stats.minAlt - padAlt;
        double altMax = stats.maxAlt + padAlt;
        double altSpan = altMax - altMin;

        // 网格 + 纵轴刻度（海拔 3 档）
        for (int i = 0; i <= 3; i++) {
            double alt = altMin + altSpan * i / 3.0;
            float y = (float) (bottom - chartH * (alt - altMin) / altSpan);
            canvas.drawLine(left, y, right, y, gridPaint);
            String label = formatMeters(alt);
            float labelX = left - labelPaint.measureText(label) - 6;
            canvas.drawText(label, labelX, y + labelPaint.getTextSize() * 0.35f, labelPaint);
        }

        // 横轴（里程 0 与总长）
        canvas.drawLine(left, top, left, bottom, axisPaint);
        canvas.drawLine(left, bottom, right, bottom, axisPaint);
        canvas.drawText("0", left - labelPaint.measureText("0") / 2, bottom + labelPaint.getTextSize(), labelPaint);
        String totalLabel = formatDistance(maxM);
        canvas.drawText(totalLabel, right - labelPaint.measureText(totalLabel), bottom + labelPaint.getTextSize(), labelPaint);

        // 采样点像素坐标
        float[] xs = new float[points.size()];
        float[] ys = new float[points.size()];
        for (int i = 0; i < points.size(); i++) {
            ElevationProfile.Point p = points.get(i);
            xs[i] = (float) (left + chartW * (maxM > 0 ? p.meters / maxM : 0));
            ys[i] = (float) (bottom - chartH * (p.altitude - altMin) / altSpan);
        }

        // 面积填充（渐变：顶部半透明主色 → 底部透明）
        Path fill = new Path();
        fill.moveTo(xs[0], bottom);
        for (int i = 0; i < xs.length; i++) {
            fill.lineTo(xs[i], ys[i]);
        }
        fill.lineTo(xs[xs.length - 1], bottom);
        fill.close();
        fillPaint.setShader(new LinearGradient(0, top, 0, bottom,
                colorWithAlpha(accentColor, 90), colorWithAlpha(accentColor, 10), Shader.TileMode.CLAMP));
        canvas.drawPath(fill, fillPaint);

        // 折线
        Path line = new Path();
        line.moveTo(xs[0], ys[0]);
        for (int i = 1; i < xs.length; i++) {
            line.lineTo(xs[i], ys[i]);
        }
        canvas.drawPath(line, linePaint);

        // 最高 / 最低点标注（只在多于 1 个点时标）
        if (points.size() > 1) {
            int maxIdx = 0;
            int minIdx = 0;
            for (int i = 1; i < points.size(); i++) {
                if (points.get(i).altitude > points.get(maxIdx).altitude) {
                    maxIdx = i;
                }
                if (points.get(i).altitude < points.get(minIdx).altitude) {
                    minIdx = i;
                }
            }
            drawMark(canvas, xs[maxIdx], ys[maxIdx], "最高 " + formatMeters(points.get(maxIdx).altitude), left, right);
            drawMark(canvas, xs[minIdx], ys[minIdx], "最低 " + formatMeters(points.get(minIdx).altitude), left, right);
        }
    }

    /** 画一个圆点 + 贴近的标签，标签靠边时向内收，避免超出绘图区。 */
    private void drawMark(Canvas canvas, float x, float y, String text, int left, int right) {
        canvas.drawCircle(x, y, 4f * getResources().getDisplayMetrics().density, pointPaint);
        float tw = labelPaint.measureText(text);
        float tx = x + 8f;
        if (tx + tw > right) {
            tx = x - tw - 8f;
        }
        if (tx < left) {
            tx = left;
        }
        float ty = y - 8f;
        if (ty < labelPaint.getTextSize()) {
            ty = y + labelPaint.getTextSize() + 8f;
        }
        canvas.drawText(text, tx, ty, labelPaint);
    }

    private static int colorWithAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    /** 海拔刻度：整数米。 */
    private static String formatMeters(double value) {
        return String.valueOf((int) Math.round(value)) + "m";
    }

    /** 里程刻度：≥1000m 显示 km（1 位小数），否则显示整数米。 */
    private static String formatDistance(double meters) {
        return meters >= 1000.0 ? String.format(java.util.Locale.US, "%.1fkm", meters / 1000.0)
                : ((int) Math.round(meters)) + "m";
    }
}
