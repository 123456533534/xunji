package com.xxxxy.pro;

import com.xxxxy.pro.model.RouteNode;
import com.xxxxy.pro.util.ElevationProfile;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** ElevationProfile 的 JVM 单测：里程累加、极值、爬升/下降及边界情况。 */
public class ElevationProfileTest {

    private static RouteNode node(int order, double lat, double lng, double alt) {
        return new RouteNode(order, "点" + order, order, lat, lng, alt);
    }

    @Test
    public void emptyAndNullReturnZeroStats() {
        ElevationProfile.Stats a = ElevationProfile.build(null);
        ElevationProfile.Stats b = ElevationProfile.build(new ArrayList<RouteNode>());
        assertTrue(a.points.isEmpty());
        assertTrue(b.points.isEmpty());
        assertEquals(0.0, a.totalMeters, 0.0);
        assertEquals(0.0, b.ascent, 0.0);
        assertEquals(0.0, b.descent, 0.0);
        assertEquals(0.0, a.avgAlt, 0.0);
        assertEquals(0.0, b.maxGrade, 0.0);
        assertEquals(0.0, b.startAlt, 0.0);
        assertEquals(0.0, b.endAlt, 0.0);
    }

    @Test
    public void singleNodeHasZeroDistanceAndItsOwnAltitude() {
        ElevationProfile.Stats s = ElevationProfile.build(
                Collections.singletonList(node(1, 39.9, 116.4, 100.0)));
        assertEquals(1, s.points.size());
        assertEquals(0.0, s.totalMeters, 0.0);
        assertEquals(100.0, s.maxAlt, 0.0);
        assertEquals(100.0, s.minAlt, 0.0);
        assertEquals(0.0, s.ascent, 0.0);
        assertEquals(0.0, s.descent, 0.0);
        assertEquals(100.0, s.avgAlt, 0.0);
        assertEquals(0.0, s.maxGrade, 0.0);
        assertEquals(100.0, s.startAlt, 0.0);
        assertEquals(100.0, s.endAlt, 0.0);
    }

    @Test
    public void accumulatesDistanceAndTracksExtremes() {
        // 纬度每差 0.001° ≈ 110.574m；海拔 100→150→120
        List<RouteNode> nodes = Arrays.asList(
                node(1, 39.900, 116.400, 100.0),
                node(2, 39.901, 116.400, 150.0),
                node(3, 39.902, 116.400, 120.0));
        ElevationProfile.Stats s = ElevationProfile.build(nodes);

        assertEquals(3, s.points.size());
        assertEquals(0.0, s.points.get(0).meters, 0.01);
        assertEquals(110.574, s.points.get(1).meters, 0.01);
        assertEquals(221.148, s.points.get(2).meters, 0.01);
        assertEquals(221.148, s.totalMeters, 0.01);
        assertEquals(150.0, s.maxAlt, 0.0);
        assertEquals(100.0, s.minAlt, 0.0);
        assertEquals(50.0, s.ascent, 0.01);
        assertEquals(30.0, s.descent, 0.01);
        assertEquals((100.0 + 150.0 + 120.0) / 3.0, s.avgAlt, 0.01);
        assertEquals(100.0, s.startAlt, 0.0);
        assertEquals(120.0, s.endAlt, 0.0);
        // 段1: 50m/110.574m ≈ 45.22%，段2: 30m/110.574m ≈ 27.13%，取大者
        assertEquals(50.0 / 110.574 * 100.0, s.maxGrade, 0.01);
    }

    @Test
    public void flatLineHasZeroAscentAndDescent() {
        List<RouteNode> nodes = Arrays.asList(
                node(1, 39.900, 116.400, 55.0),
                node(2, 39.901, 116.400, 55.0),
                node(3, 39.902, 116.400, 55.0));
        ElevationProfile.Stats s = ElevationProfile.build(nodes);
        assertEquals(0.0, s.ascent, 0.0);
        assertEquals(0.0, s.descent, 0.0);
        assertEquals(55.0, s.maxAlt, 0.0);
        assertEquals(55.0, s.minAlt, 0.0);
    }

    @Test
    public void nullNodesAreSkippedAndNanAltFallsBackToDefault() {
        List<RouteNode> nodes = Arrays.asList(
                node(1, 39.900, 116.400, 100.0),
                null,
                node(3, 39.901, 116.400, Double.NaN));
        ElevationProfile.Stats s = ElevationProfile.build(nodes);
        assertEquals(2, s.points.size());
        assertEquals(RouteNode.DEFAULT_ALT, s.points.get(1).altitude, 0.0);
        assertEquals(RouteNode.DEFAULT_ALT, s.minAlt, 0.0);
    }

    @Test
    public void coincidentNodesAreSkippedForGrade() {
        // 前两点重合（段长 0）但海拔差 10m：不能出现无穷大坡度，该段应跳过
        List<RouteNode> nodes = Arrays.asList(
                node(1, 39.900, 116.400, 100.0),
                node(2, 39.900, 116.400, 110.0),
                node(3, 39.901, 116.400, 120.0));
        ElevationProfile.Stats s = ElevationProfile.build(nodes);
        // 只有 39.900→39.901 这段有效：10m/110.574m ≈ 9.05%
        assertEquals(10.0 / 110.574 * 100.0, s.maxGrade, 0.01);
        assertTrue(!Double.isInfinite(s.maxGrade) && !Double.isNaN(s.maxGrade));
    }

    @Test
    public void flatLineAverageEqualsLevel() {
        List<RouteNode> nodes = Arrays.asList(
                node(1, 39.900, 116.400, 55.0),
                node(2, 39.901, 116.400, 55.0),
                node(3, 39.902, 116.400, 55.0));
        ElevationProfile.Stats s = ElevationProfile.build(nodes);
        assertEquals(55.0, s.avgAlt, 0.0);
        assertEquals(0.0, s.maxGrade, 0.0);
        assertEquals(55.0, s.startAlt, 0.0);
        assertEquals(55.0, s.endAlt, 0.0);
    }
}
