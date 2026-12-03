package com.xxxxy.pro;

import com.xxxxy.pro.model.RouteLine;
import com.xxxxy.pro.model.RouteNode;
import com.xxxxy.pro.util.RouteFileCodec;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** GPX / KML 导入导出 round-trip 校验，纯 JVM 运行，不依赖模拟器。 */
public class RouteFileCodecTest {

    @Test
    public void gpxRoundTripKeepsClosedLoopAltAndNames() {
        RouteLine source = sampleLine();
        String xml = RouteFileCodec.encodeGpx(listOf(source));
        assertTrue(xml.contains("<gpx"));

        RouteLine restored = RouteFileCodec.decode(xml).get(0);
        assertSameLine(source, restored);
    }

    @Test
    public void kmlRoundTripKeepsClosedLoopAltAndNames() {
        RouteLine source = sampleLine();
        String xml = RouteFileCodec.encodeKml(listOf(source));
        assertTrue(xml.contains("<kml"));

        RouteLine restored = RouteFileCodec.decode(xml).get(0);
        assertSameLine(source, restored);
    }

    @Test
    public void kmlLineStringOnlyStillImportsNodes() {
        String kml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<kml xmlns=\"http://www.opengis.net/kml/2.2\"><Document>"
                + "<Folder><name>外部路线</name>"
                + "<Placemark><LineString><coordinates>"
                + "116.397,39.908,55 121.47,31.23,12.5"
                + "</coordinates></LineString></Placemark>"
                + "</Folder></Document></kml>";

        List<RouteLine> lines = RouteFileCodec.decode(kml);
        assertEquals(1, lines.size());
        assertEquals("外部路线", lines.get(0).getName());
        assertEquals(2, lines.get(0).getNodes().size());
        assertEquals(116.397, lines.get(0).getNodes().get(0).getLng(), 1e-7);
        assertEquals(39.908, lines.get(0).getNodes().get(0).getLat(), 1e-7);
        assertEquals(55.0, lines.get(0).getNodes().get(0).getAlt(), 1e-7);
        assertEquals(121.47, lines.get(0).getNodes().get(1).getLng(), 1e-7);
        assertEquals(31.23, lines.get(0).getNodes().get(1).getLat(), 1e-7);
        assertEquals(12.5, lines.get(0).getNodes().get(1).getAlt(), 1e-7);
        assertFalse(lines.get(0).isClosed());
        assertEquals(1, lines.get(0).getLoopCount());
    }

    @Test
    public void gpxWithoutExtensionsUsesSafeDefaults() {
        String gpx = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<gpx version=\"1.1\" creator=\"other\" xmlns=\"http://www.topografix.com/GPX/1/1\">"
                + "<trk><name>第三方 GPX</name><trkseg>"
                + "<trkpt lat=\"39.908\" lon=\"116.397\"><ele>66.5</ele></trkpt>"
                + "<trkpt lat=\"31.23\" lon=\"121.47\"/></trkseg></trk></gpx>";

        List<RouteLine> lines = RouteFileCodec.decode(gpx);
        assertEquals(1, lines.size());
        assertEquals("第三方 GPX", lines.get(0).getName());
        assertEquals(2, lines.get(0).getNodes().size());
        assertEquals(66.5, lines.get(0).getNodes().get(0).getAlt(), 1e-7);
        assertEquals(RouteNode.DEFAULT_ALT, lines.get(0).getNodes().get(1).getAlt(), 1e-7);
        assertEquals(1, lines.get(0).getNodes().get(0).getOrder());
        assertEquals(2, lines.get(0).getNodes().get(1).getOrder());
    }

    @Test
    public void gpxRouteFormatFromVirtGoImportsAllPoints() {
        // VirtGO 等工具用 rte/rtept 而不是 trk/trkpt，且没有本项目扩展字段
        String gpx = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<gpx version=\"1.1\" creator=\"VirtGO\" xmlns=\"http://www.topografix.com/GPX/1/1\">"
                + "<rte><name>新线路</name>"
                + "<rtept lat=\"32.37498012391899\" lon=\"105.63213821048986\"><ele>55.0</ele></rtept>"
                + "<rtept lat=\"32.375339747235074\" lon=\"105.63331975888782\"><ele>55.0</ele></rtept>"
                + "</rte></gpx>";

        List<RouteLine> lines = RouteFileCodec.decode(gpx);
        assertEquals(1, lines.size());
        assertEquals("新线路", lines.get(0).getName());
        assertEquals(2, lines.get(0).getNodes().size());
        assertEquals(32.37498012391899, lines.get(0).getNodes().get(0).getLat(), 1e-12);
        assertEquals(105.63213821048986, lines.get(0).getNodes().get(0).getLng(), 1e-12);
        assertEquals(1, lines.get(0).getNodes().get(0).getOrder());
        assertEquals(2, lines.get(0).getNodes().get(1).getOrder());
    }

    @Test
    public void geoJsonFeatureCollectionImportsLineStrings() {
        String json = "{\"type\":\"FeatureCollection\",\"features\":["
                + "{\"type\":\"Feature\",\"properties\":{\"name\":\"公交路线\"},"
                + "\"geometry\":{\"type\":\"LineString\",\"coordinates\":["
                + "[116.397,39.908,55.0],[121.47,31.23,12.5]]}},"
                + "{\"type\":\"Feature\",\"properties\":{\"name\":\"步行\"},"
                + "\"geometry\":{\"type\":\"LineString\",\"coordinates\":["
                + "[116.5,39.9],[116.6,40.0]]}}]}";

        List<RouteLine> lines = RouteFileCodec.decode(json);
        assertEquals(2, lines.size());
        assertEquals("公交路线", lines.get(0).getName());
        assertEquals(2, lines.get(0).getNodes().size());
        assertEquals(39.908, lines.get(0).getNodes().get(0).getLat(), 1e-7);
        assertEquals(116.397, lines.get(0).getNodes().get(0).getLng(), 1e-7);
        assertEquals(55.0, lines.get(0).getNodes().get(0).getAlt(), 1e-7);
        assertEquals("步行", lines.get(1).getName());
    }

    @Test
    public void geoJsonMultiLineStringAndPointImport() {
        String json = "{\"type\":\"Feature\",\"properties\":{\"name\":\"多段\"},"
                + "\"geometry\":{\"type\":\"MultiLineString\",\"coordinates\":["
                + "[[116.1,39.1],[116.2,39.2]],[[117.1,40.1],[117.2,40.2]]]}}";
        List<RouteLine> lines = RouteFileCodec.decode(json);
        assertEquals(2, lines.size());
        assertEquals(2, lines.get(0).getNodes().size());
        assertEquals(2, lines.get(1).getNodes().size());

        String point = "{\"type\":\"Feature\",\"properties\":{\"name\":\"单点\"},"
                + "\"geometry\":{\"type\":\"Point\",\"coordinates\":[116.3,39.3,77.0]}}";
        List<RouteLine> pointLines = RouteFileCodec.decode(point);
        assertEquals(1, pointLines.size());
        assertEquals(1, pointLines.get(0).getNodes().size());
        assertEquals(77.0, pointLines.get(0).getNodes().get(0).getAlt(), 1e-7);
    }

    @Test
    public void geoJsonEscapedNameAndBadJson() {
        String json = "{\"type\":\"FeatureCollection\",\"features\":[{\"type\":\"Feature\","
                + "\"properties\":{\"name\":\"线路\\\"A\\nB\"},"
                + "\"geometry\":{\"type\":\"LineString\",\"coordinates\":[[116.4,39.4],[116.5,39.5]]}}]}";
        List<RouteLine> lines = RouteFileCodec.decode(json);
        assertEquals(1, lines.size());
        assertEquals("线路\"A\nB", lines.get(0).getName());
    }

    @Test(expected = IllegalArgumentException.class)
    public void malformedGeoJsonIsRejected() {
        RouteFileCodec.decode("{\"type\":\"FeatureCollection\",\"features\":[");
    }

    @Test
    public void kmlWithoutFolderImportsLineString() {
        // 网上常见写法：Placemark 直接挂在 Document 下，没有 Folder 包裹
        String kml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<kml xmlns=\"http://www.opengis.net/kml/2.2\"><Document>"
                + "<Placemark><name>Paris to Nice</name><LineString><coordinates>"
                + "2.3522,48.8566,0 4.8357,45.764,0 7.262,43.7102,0"
                + "</coordinates></LineString></Placemark></Document></kml>";

        List<RouteLine> lines = RouteFileCodec.decode(kml);
        assertEquals(1, lines.size());
        assertEquals("导入路线", lines.get(0).getName());
        assertEquals(3, lines.get(0).getNodes().size());
        assertEquals(48.8566, lines.get(0).getNodes().get(0).getLat(), 1e-7);
        assertEquals(2.3522, lines.get(0).getNodes().get(0).getLng(), 1e-7);
        assertEquals(43.7102, lines.get(0).getNodes().get(2).getLat(), 1e-7);
    }

    @Test
    public void kmlPointPlacemarksWithoutFolderImport() {
        String kml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<kml xmlns=\"http://www.opengis.net/kml/2.2\"><Document>"
                + "<Placemark><name>A</name><Point><coordinates>116.4,39.9,0</coordinates></Point></Placemark>"
                + "<Placemark><name>B</name><Point><coordinates>121.47,31.23,0</coordinates></Point></Placemark>"
                + "</Document></kml>";

        List<RouteLine> lines = RouteFileCodec.decode(kml);
        assertEquals(1, lines.size());
        assertEquals(2, lines.get(0).getNodes().size());
        assertEquals(39.9, lines.get(0).getNodes().get(0).getLat(), 1e-7);
        assertEquals("A", lines.get(0).getNodes().get(0).getName());
    }

    @Test(expected = IllegalArgumentException.class)
    public void unsupportedFormatIsRejected() {
        RouteFileCodec.decode("not an xml file");
    }

    private static RouteLine sampleLine() {
        RouteLine line = new RouteLine("r_test_1", "测试&A<B>\"'路线", 1700000000000L, new ArrayList<RouteNode>());
        line.setClosed(true);
        line.setLoopCount(3);
        line.getNodes().add(new RouteNode(1, "起点", 1, 39.908, 116.397, 55.0));
        line.getNodes().add(new RouteNode(4, "中途点&1", 2, 35.68, 139.76, 12.5));
        line.getNodes().add(new RouteNode(9, "终点<\"'>", 3, 31.23, 121.47, -3.25));
        return line;
    }

    private static List<RouteLine> listOf(RouteLine line) {
        List<RouteLine> list = new ArrayList<>();
        list.add(line);
        return list;
    }

    private static void assertSameLine(RouteLine expected, RouteLine actual) {
        assertEquals(expected.getId(), actual.getId());
        assertEquals(expected.getName(), actual.getName());
        assertEquals(expected.getUpdatedAt(), actual.getUpdatedAt());
        assertEquals(expected.isClosed(), actual.isClosed());
        assertEquals(expected.getLoopCount(), actual.getLoopCount());
        assertEquals(expected.getNodes().size(), actual.getNodes().size());
        for (int i = 0; i < expected.getNodes().size(); i++) {
            RouteNode a = expected.getNodes().get(i);
            RouteNode b = actual.getNodes().get(i);
            assertEquals(a.getId(), b.getId());
            assertEquals(a.getName(), b.getName());
            assertEquals(a.getOrder(), b.getOrder());
            assertEquals(a.getLat(), b.getLat(), 1e-7);
            assertEquals(a.getLng(), b.getLng(), 1e-7);
            assertEquals(a.getAlt(), b.getAlt(), 1e-7);
        }
    }
}
