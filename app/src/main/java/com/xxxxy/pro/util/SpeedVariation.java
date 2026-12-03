package com.xxxxy.pro.util;

/**
 * 回放速度的平滑波动（「基准速度 + 正弦波动」）。
 *
 * <p>不搞三档跳变、不用随机数：速度系数由当前里程直接算出，纯函数、天然可复现——
 * 同一条路线每次跑，快慢节奏完全一致，方便 LBS 调试对比。</p>
 *
 * <p>参数边界按用户 2026-11-30 定的体感卡死：幅度 0~40%、周期 100~500 米。
 * 幅度 80% + 周期 20 米跑出来像「坐过山车」，不是正常跑步；
 * 收窄后相当于普通人的连续跑配速波动。</p>
 */
public final class SpeedVariation {

    /** 幅度下限（0 = 匀速，等于关闭波动）。 */
    public static final double AMPLITUDE_MIN = 0.0D;
    /** 幅度上限：40%（即 0.4）。 */
    public static final double AMPLITUDE_MAX = 0.4D;
    /** 周期下限：100 米。 */
    public static final double PERIOD_MIN_METERS = 100.0D;
    /** 周期上限：500 米。 */
    public static final double PERIOD_MAX_METERS = 500.0D;

    private SpeedVariation() {
    }

    /**
     * 按里程算速度系数：{@code 1 + amplitude * sin(2π * meters / periodMeters)}。
     *
     * <p>起点（meters=0）系数为 1，起步平滑；周期整点处也回到 1。
     * 入参做钳制与非法值兜底，保证系数恒在 [1-amplitude, 1+amplitude] 内、不会出现负速度。</p>
     *
     * @param meters       当前已推进里程（米）
     * @param amplitude    波动幅度（0~0.4，传入 0.2 表示 ±20%）
     * @param periodMeters 波动周期（米，100~500）
     * @return 速度系数，恒为正
     */
    public static double factorAtMeters(double meters, double amplitude, double periodMeters) {
        double safeAmp = clamp(amplitude, AMPLITUDE_MIN, AMPLITUDE_MAX);
        double safePeriod = clamp(periodMeters, PERIOD_MIN_METERS, PERIOD_MAX_METERS);
        double safeMeters = Double.isNaN(meters) || Double.isInfinite(meters) ? 0.0D : meters;
        double phase = 2.0D * Math.PI * safeMeters / safePeriod;
        return 1.0D + safeAmp * Math.sin(phase);
    }

    /** 钳制到 [min,max]，NaN/Inf 回退到 min。 */
    private static double clamp(double value, double min, double max) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return min;
        }
        if (value < min) {
            return min;
        }
        if (value > max) {
            return max;
        }
        return value;
    }
}
