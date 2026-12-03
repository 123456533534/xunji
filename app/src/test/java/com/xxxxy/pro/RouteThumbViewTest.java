package com.xxxxy.pro;

import com.xxxxy.pro.model.RouteNode;
import com.xxxxy.pro.widget.RouteThumbView;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** 路线缩略图投影的纯函数单测。 */
public class RouteThumbViewTest {

    private static RouteNode node(double lat, double lng) {
        RouteNode n = new RouteNode();
        n.setLat(lat);
        n.setLng(lng);
        return n;
    }

    @Test
    public void emptyAndNullReturnEmpty() {
        assertEquals(0, RouteThumbView.project(null, 48, 48, 4f).length);
        assertEquals(0, RouteThumbView.project(new ArrayList<RouteNode>(), 48, 48, 4f).length);
        assertEquals(0, RouteThumbView.project(Arrays.asList(node(39.9, 116.4)), 0, 48, 4f).length);
    }

    @Test
    public void allPointsInsideBoundsWithPadding() {
        List<RouteNode> nodes = Arrays.asList(
                node(39.90, 116.40), node(39.92, 116.42), node(39.91, 116.41));
        RouteThumbView.Projected[] p = RouteThumbView.project(nodes, 100, 100, 10f);
        assertEquals(3, p.length);
        for (RouteThumbView.Projected point : p) {
            assertTrue("x=" + point.x, point.x >= 10f - 0.01f && point.x <= 90f + 0.01f);
            assertTrue("y=" + point.y, point.y >= 10f - 0.01f && point.y <= 90f + 0.01f);
        }
    }

    @Test
    public void preservesAspectRatioNoStretch() {
        // 纬度跨度 0.02°、经度跨度 0.02° 在 40°N 处实际横向距离约为纵向的 cos(40°)≈0.766 倍。
        // 等比缩放应保留这个真实地理比例，而不是硬拉成正方形。
        List<RouteNode> nodes = Arrays.asList(
                node(39.99, 116.39), node(40.01, 116.41));
        RouteThumbView.Projected[] p = RouteThumbView.project(nodes, 100, 100, 10f);
        double w = Math.abs(p[0].x - p[1].x);
        double h = Math.abs(p[0].y - p[1].y);
        double expectedRatio = Math.cos(Math.toRadians(40.0));
        assertTrue("宽高比应≈cos(40°)=" + expectedRatio + ", w=" + w + " h=" + h,
                Math.abs(w / h - expectedRatio) < 0.02);
    }

    @Test
    public void northIsUp() {
        List<RouteNode> nodes = Arrays.asList(
                node(39.90, 116.40), node(39.92, 116.40));
        RouteThumbView.Projected[] p = RouteThumbView.project(nodes, 100, 100, 10f);
        assertTrue("纬度高的点 y 应更小（在上方）", p[1].y < p[0].y);
        assertEquals(p[0].x, p[1].x, 0.01f);
    }

    @Test
    public void coincidentPointsAllAtCenterNoNaN() {
        List<RouteNode> nodes = Arrays.asList(
                node(39.90, 116.40), node(39.90, 116.40), node(39.90, 116.40));
        RouteThumbView.Projected[] p = RouteThumbView.project(nodes, 100, 100, 10f);
        assertEquals(3, p.length);
        assertEquals(p[0].x, p[1].x, 0.0f);
        assertEquals(p[0].y, p[2].y, 0.0f);
        assertTrue(!Float.isNaN(p[0].x) && !Float.isNaN(p[0].y));
    }

    @Test
    public void badNodesFallBackToCenter() {
        List<RouteNode> nodes = Arrays.asList(
                node(39.90, 116.40), node(Double.NaN, Double.NaN), node(39.92, 116.42));
        RouteThumbView.Projected[] p = RouteThumbView.project(nodes, 100, 100, 10f);
        assertEquals(3, p.length);
        assertTrue(!Float.isNaN(p[1].x) && !Float.isNaN(p[1].y));
        assertTrue(p[1].x >= 0f && p[1].x <= 100f);
    }
}
