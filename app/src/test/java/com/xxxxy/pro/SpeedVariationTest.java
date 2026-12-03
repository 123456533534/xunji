package com.xxxxy.pro;

import com.xxxxy.pro.util.SpeedVariation;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** 平滑波动速度曲线的边界与可复现性验证。 */
public class SpeedVariationTest {

    private static final double EPS = 1e-9;

    @Test
    public void startAndPeriodPointsAreOne() {
        // 起点、周期整点（半周期也回到 1）系数必须是 1，保证起步与循环衔接平滑
        assertEquals(1.0D, SpeedVariation.factorAtMeters(0.0D, 0.3D, 200.0D), EPS);
        assertEquals(1.0D, SpeedVariation.factorAtMeters(200.0D, 0.3D, 200.0D), EPS);
        assertEquals(1.0D, SpeedVariation.factorAtMeters(100.0D, 0.3D, 200.0D), EPS);
        assertEquals(1.0D, SpeedVariation.factorAtMeters(600.0D, 0.3D, 200.0D), EPS);
    }

    @Test
    public void amplitudeZeroIsConstantSpeed() {
        // 幅度 0 = 关闭波动，任意里程都匀速
        for (double m = 0; m <= 1000; m += 37) {
            assertEquals(1.0D, SpeedVariation.factorAtMeters(m, 0.0D, 200.0D), EPS);
        }
    }

    @Test
    public void factorStaysWithinAmplitudeBound() {
        // 系数必须落在 [1-幅度, 1+幅度]，至少 0.6，不会出现负速度
        double amp = 0.4D;
        double period = 100.0D;
        for (double m = 0; m <= 500; m += 1.3D) {
            double f = SpeedVariation.factorAtMeters(m, amp, period);
            assertTrue("factor out of range at m=" + m + ": " + f,
                    f >= 1.0D - amp - EPS && f <= 1.0D + amp + EPS);
            assertTrue("factor must be positive", f > 0.0D);
        }
    }

    @Test
    public void parametersAreClampedToUserBounds() {
        // 幅度超 40% 钳到 40%，周期低于 100 米钳到 100 米——防止设置页旧值放开成过山车
        double over = SpeedVariation.factorAtMeters(25.0D, 0.8D, 20.0D);
        double clamped = SpeedVariation.factorAtMeters(25.0D,
                SpeedVariation.AMPLITUDE_MAX, SpeedVariation.PERIOD_MIN_METERS);
        assertEquals(clamped, over, EPS);
        assertTrue(over >= 0.6D - EPS);
    }

    @Test
    public void invalidNumbersAreSafe() {
        // NaN/Inf 入参不能把系数变成 NaN（否则回放里程会污染成 NaN 停摆）
        double f1 = SpeedVariation.factorAtMeters(Double.NaN, 0.3D, 200.0D);
        double f2 = SpeedVariation.factorAtMeters(50.0D, Double.NaN, Double.NaN);
        assertTrue(!Double.isNaN(f1) && f1 > 0.0D);
        assertTrue(!Double.isNaN(f2) && f2 > 0.0D);
    }

    @Test
    public void deterministicForSameInputs() {
        // 同一里程同一参数结果完全一致（可复现的核心保证）
        double a = SpeedVariation.factorAtMeters(137.5D, 0.25D, 300.0D);
        double b = SpeedVariation.factorAtMeters(137.5D, 0.25D, 300.0D);
        assertEquals(a, b, 0.0D);
    }
}
