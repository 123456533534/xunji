package com.xxxxy.pro.util;

import com.xxxxy.pro.model.RouteNode;

import java.util.ArrayList;
import java.util.List;

/**
 * 由线路节点生成「里程-海拔」剖面数据的纯工具。
 *
 * <p>每个节点对应一个采样点：里程是沿节点序列用 {@link RouteInterpolator#distanceMeters}
 * 逐段累加的累计距离，海拔取自 {@link RouteNode#getAlt()}。另附最高/最低海拔与累计爬升/下降。
 * 纯静态、无 Android 依赖，便于 JVM 单测。</p>
 */
public final class ElevationProfile {

    /** 一个采样点：累计里程（米）+ 海拔（米）。 */
    public static final class Point {
        public final double meters;
        public final double altitude;

        public Point(double meters, double altitude) {
            this.meters = meters;
            this.altitude = altitude;
        }
    }

    /** 剖面统计结果。 */
    public static final class Stats {
        /** 采样点（与节点一一对应，跳过 null 节点）。 */
        public final List<Point> points;
        /** 总里程（米），取自末点累计里程。 */
        public final double totalMeters;
        /** 最高海拔（米）。 */
        public final double maxAlt;
        /** 最低海拔（米）。 */
        public final double minAlt;
        /** 平均海拔（米）：所有采样点海拔的算术平均。 */
        public final double avgAlt;
        /** 最大坡度（百分比，取绝对值）：相邻段 |海拔差|/水平距离×100%，重合段跳过。 */
        public final double maxGrade;
        /** 起点海拔（米）。 */
        public final double startAlt;
        /** 终点海拔（米）。 */
        public final double endAlt;
        /** 累计爬升（米）：相邻点海拔上升量之和。 */
        public final double ascent;
        /** 累计下降（米）：相邻点海拔下降量之和。 */
        public final double descent;

        Stats(List<Point> points, double totalMeters, double maxAlt,
              double minAlt, double avgAlt, double maxGrade, double startAlt,
              double endAlt, double ascent, double descent) {
            this.points = points;
            this.totalMeters = totalMeters;
            this.maxAlt = maxAlt;
            this.minAlt = minAlt;
            this.avgAlt = avgAlt;
            this.maxGrade = maxGrade;
            this.startAlt = startAlt;
            this.endAlt = endAlt;
            this.ascent = ascent;
            this.descent = descent;
        }
    }

    private ElevationProfile() {
        // 工具类禁止实例化
    }

    /**
     * 由有序节点生成剖面；节点为 null 或海拔非法（NaN/Inf）时该点按默认海拔处理。
     * 空线路返回空 points、全 0 统计。
     */
    public static Stats build(List<RouteNode> nodes) {
        List<Point> points = new ArrayList<>();
        if (nodes == null || nodes.isEmpty()) {
            return emptyStats(points);
        }

        double accumulated = 0.0D;
        RouteNode prev = null;
        double maxAlt = Double.NEGATIVE_INFINITY;
        double minAlt = Double.POSITIVE_INFINITY;
        double altSum = 0.0D;
        double maxGrade = 0.0D;
        double ascent = 0.0D;
        double descent = 0.0D;

        for (RouteNode node : nodes) {
            if (node == null) {
                continue;
            }
            double segMeters = 0.0D;
            if (prev != null) {
                segMeters = RouteInterpolator.distanceMeters(
                        prev.getLat(), prev.getLng(), node.getLat(), node.getLng());
                accumulated += segMeters;
            }
            double alt = node.getAlt();
            if (Double.isNaN(alt) || Double.isInfinite(alt)) {
                alt = RouteNode.DEFAULT_ALT;
            }
            points.add(new Point(accumulated, alt));

            maxAlt = Math.max(maxAlt, alt);
            minAlt = Math.min(minAlt, alt);
            altSum += alt;
            if (prev != null) {
                double prevAlt = prev.getAlt();
                if (Double.isNaN(prevAlt) || Double.isInfinite(prevAlt)) {
                    prevAlt = RouteNode.DEFAULT_ALT;
                }
                double delta = alt - prevAlt;
                if (delta > 0.0D) {
                    ascent += delta;
                } else if (delta < 0.0D) {
                    descent -= delta;
                }
                // 重合点（段长 0）跳过，避免除零得到无穷大坡度
                if (segMeters > 0.0D) {
                    maxGrade = Math.max(maxGrade, Math.abs(delta) / segMeters * 100.0D);
                }
            }
            prev = node;
        }

        if (points.isEmpty()) {
            return emptyStats(points);
        }
        return new Stats(points, points.get(points.size() - 1).meters,
                maxAlt, minAlt, altSum / points.size(), maxGrade,
                points.get(0).altitude, points.get(points.size() - 1).altitude,
                ascent, descent);
    }

    /** 空线路/全 null 的统一返回值，避免多处重复构造。 */
    private static Stats emptyStats(List<Point> points) {
        return new Stats(points, 0.0D, 0.0D, 0.0D,
                0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D);
    }
}
