package com.xxxxy.service;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** RoutePlaybackController 纯计算部分的 JVM 单测：全程跳转拆圈与进度快照换算。 */
public class RoutePlaybackControllerTest {

    @Test
    public void resolveSeekSingleLoop() {
        // 单圈 1000m，圈数 1：全程里程直接等于本圈里程
        RoutePlaybackController.SeekTarget t = RoutePlaybackController.resolveSeek(400.0, 1000.0, 1);
        assertEquals(0, t.completedLoops);
        assertEquals(400.0, t.inLoopMeters, 0.0);
    }

    @Test
    public void resolveSeekMultiLoops() {
        // 单圈 1000m，3 圈：2500m → 完成 2 圈 + 本圈 500m
        RoutePlaybackController.SeekTarget t = RoutePlaybackController.resolveSeek(2500.0, 1000.0, 3);
        assertEquals(2, t.completedLoops);
        assertEquals(500.0, t.inLoopMeters, 0.0);
    }

    @Test
    public void resolveSeekClampsNegativeAndBeyondEnd() {
        // 负值钳到起点
        RoutePlaybackController.SeekTarget neg = RoutePlaybackController.resolveSeek(-50.0, 1000.0, 3);
        assertEquals(0, neg.completedLoops);
        assertEquals(0.0, neg.inLoopMeters, 0.0);

        // 超出全程终点：停在最后一圈末尾（completedLoops=圈数-1, 本圈=total），交给下一 tick 判完成
        RoutePlaybackController.SeekTarget over = RoutePlaybackController.resolveSeek(99999.0, 1000.0, 3);
        assertEquals(2, over.completedLoops);
        assertEquals(1000.0, over.inLoopMeters, 0.0);

        // 恰好全程终点
        RoutePlaybackController.SeekTarget exact = RoutePlaybackController.resolveSeek(3000.0, 1000.0, 3);
        assertEquals(2, exact.completedLoops);
        assertEquals(1000.0, exact.inLoopMeters, 0.0);
    }

    @Test
    public void resolveSeekBoundaryAtLoopEdge() {
        // 恰好 1 圈整点：算作完成 1 圈、本圈 0m（第 2 圈起点）
        RoutePlaybackController.SeekTarget edge = RoutePlaybackController.resolveSeek(1000.0, 1000.0, 3);
        assertEquals(1, edge.completedLoops);
        assertEquals(0.0, edge.inLoopMeters, 0.0);
    }

    @Test
    public void resolveSeekZeroTotalReturnsZero() {
        RoutePlaybackController.SeekTarget t = RoutePlaybackController.resolveSeek(500.0, 0.0, 3);
        assertEquals(0, t.completedLoops);
        assertEquals(0.0, t.inLoopMeters, 0.0);
    }

    @Test
    public void progressFullDistanceConversion() {
        // 快照：完成 2 圈 + 本圈 500m，单圈 1000m → 全程已跑 2500m / 总长 3000m
        RoutePlaybackController.Progress p = new RoutePlaybackController.Progress(
                500.0, 1000.0, 2, 3, RoutePlaybackController.PlayState.PAUSED);
        assertEquals(2500.0, p.fullTraveledMeters, 0.0);
        assertEquals(3000.0, p.fullTotalMeters, 0.0);
        assertEquals(RoutePlaybackController.PlayState.PAUSED, p.state);
    }
}
