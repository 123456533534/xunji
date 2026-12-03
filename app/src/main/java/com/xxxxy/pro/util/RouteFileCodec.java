package com.xxxxy.pro.util;

import com.xxxxy.pro.model.RouteLine;
import com.xxxxy.pro.model.RouteNode;

import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;

/**
 * 收藏线路的 GPX / KML / GeoJSON 导入（GPX / KML 同时支持导出）。
 *
 * <p>只用 JDK / Android 内置能力（SAX + 极简 JSON 读取器）与字符串拼接，不新增任何依赖。
 * 三种格式规范坐标都是 WGS84，RouteNode 内部也是 WGS84，
 * 因此导入导出全程不调用 bd2wgs / wgs2bd09，转换只留在地图边界。</p>
 *
 * <p>闭环与圈数不是 GPX / KML 的标准字段，写入各自的扩展节点
 * （GPX extensions / KML ExtendedData），保证导出再导入不丢。</p>
 */
public final class RouteFileCodec {

    private static final String NS_GPX = "http://www.topografix.com/GPX/1/1";
    private static final String NS_KML = "http://www.opengis.net/kml/2.2";

    private RouteFileCodec() {
    }

    /*============================== 导出 ==============================*/

    /** 把多条线路编码为一个 GPX 1.1 文档（每条线路一个 trk）。 */
    public static String encodeGpx(List<RouteLine> lines) {
        StringBuilder sb = new StringBuilder(1024);
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<gpx version=\"1.1\" creator=\"GoGoGo\" xmlns=\"").append(NS_GPX).append("\">\n");
        if (lines != null) {
            for (RouteLine line : lines) {
                if (line == null) {
                    continue;
                }
                sb.append("  <trk>\n");
                sb.append("    <name>").append(esc(line.getName())).append("</name>\n");
                sb.append("    <extensions>\n");
                gpxExt(sb, "gogogoRouteId", line.getId(), 6);
                gpxExt(sb, "gogogoUpdatedAt", String.valueOf(line.getUpdatedAt()), 6);
                gpxExt(sb, "gogogoClosed", String.valueOf(line.isClosed()), 6);
                gpxExt(sb, "gogogoLoopCount", String.valueOf(line.getLoopCount()), 6);
                sb.append("    </extensions>\n");
                sb.append("    <trkseg>\n");
                for (RouteNode node : line.getNodes()) {
                    if (node == null) {
                        continue;
                    }
                    sb.append("      <trkpt lat=\"").append(num(node.getLat()))
                            .append("\" lon=\"").append(num(node.getLng())).append("\">\n");
                    sb.append("        <ele>").append(num(node.getAlt())).append("</ele>\n");
                    if (!node.getName().isEmpty()) {
                        sb.append("        <name>").append(esc(node.getName())).append("</name>\n");
                    }
                    sb.append("        <extensions>\n");
                    gpxExt(sb, "gogogoNodeId", String.valueOf(node.getId()), 8);
                    gpxExt(sb, "gogogoOrder", String.valueOf(node.getOrder()), 8);
                    sb.append("        </extensions>\n");
                    sb.append("      </trkpt>\n");
                }
                sb.append("    </trkseg>\n");
                sb.append("  </trk>\n");
            }
        }
        sb.append("</gpx>\n");
        return sb.toString();
    }

    /** 把多条线路编码为一个 KML 2.2 文档（每条线路一个 Folder）。 */
    public static String encodeKml(List<RouteLine> lines) {
        StringBuilder sb = new StringBuilder(1024);
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<kml xmlns=\"").append(NS_KML).append("\">\n<Document>\n");
        if (lines != null) {
            for (RouteLine line : lines) {
                if (line == null) {
                    continue;
                }
                sb.append("  <Folder>\n");
                sb.append("    <name>").append(esc(line.getName())).append("</name>\n");
                sb.append("    <ExtendedData>\n");
                kmlData(sb, "gogogoRouteId", line.getId(), 6);
                kmlData(sb, "gogogoUpdatedAt", String.valueOf(line.getUpdatedAt()), 6);
                kmlData(sb, "gogogoClosed", String.valueOf(line.isClosed()), 6);
                kmlData(sb, "gogogoLoopCount", String.valueOf(line.getLoopCount()), 6);
                sb.append("    </ExtendedData>\n");

                for (RouteNode node : line.getNodes()) {
                    if (node == null) {
                        continue;
                    }
                    sb.append("    <Placemark>\n");
                    sb.append("      <name>").append(esc(node.getName())).append("</name>\n");
                    sb.append("      <ExtendedData>\n");
                    kmlData(sb, "gogogoNodeId", String.valueOf(node.getId()), 8);
                    kmlData(sb, "gogogoOrder", String.valueOf(node.getOrder()), 8);
                    sb.append("      </ExtendedData>\n");
                    sb.append("      <Point><coordinates>")
                            .append(coord(node)).append("</coordinates></Point>\n");
                    sb.append("    </Placemark>\n");
                }

                // 额外的 LineString 便于在 Google Earth 里直接看到路线形状；
                // 导入时点 Placemark 优先，只有没有点时才用这里的坐标。
                sb.append("    <Placemark>\n");
                sb.append("      <name>").append(esc(line.getName())).append("</name>\n");
                sb.append("      <LineString><tessellate>1</tessellate><coordinates>");
                boolean first = true;
                for (RouteNode node : line.getNodes()) {
                    if (node == null) {
                        continue;
                    }
                    if (!first) {
                        sb.append(' ');
                    }
                    sb.append(coord(node));
                    first = false;
                }
                sb.append("</coordinates></LineString>\n");
                sb.append("    </Placemark>\n");
                sb.append("  </Folder>\n");
            }
        }
        sb.append("</Document>\n</kml>\n");
        return sb.toString();
    }

    /*============================== 导入 ==============================*/

    /**
     * 自动识别 GPX / KML / GeoJSON 并解码；坐标原样使用，不做坐标系换算。
     *
     * @param xml 文件文本内容
     * @return 线路列表，可能为空
     * @throws IllegalArgumentException 空文件、格式不支持或文件内容非法
     */
    public static List<RouteLine> decode(String xml) {
        if (xml == null || xml.trim().isEmpty()) {
            throw new IllegalArgumentException("Empty route file");
        }
        // GeoJSON 是 JSON 对象，以 { 开头，先于 XML 标签判断
        if (xml.trim().charAt(0) == '{') {
            return decodeGeoJson(xml);
        }
        String lower = xml.toLowerCase(Locale.US);
        boolean kml = lower.contains("<kml");
        boolean gpx = lower.contains("<gpx");
        if (!kml && !gpx) {
            throw new IllegalArgumentException("Unsupported route file format");
        }
        try {
            SAXParserFactory factory = SAXParserFactory.newInstance();
            factory.setNamespaceAware(true);
            SAXParser parser = factory.newSAXParser();
            if (kml) {
                KmlHandler handler = new KmlHandler();
                parser.parse(new InputSource(new StringReader(xml)), handler);
                return handler.result;
            }
            GpxHandler handler = new GpxHandler();
            parser.parse(new InputSource(new StringReader(xml)), handler);
            return handler.result;
        } catch (ParserConfigurationException | SAXException | IOException e) {
            throw new IllegalArgumentException("Invalid route file", e);
        }
    }

    /** GPX 解析：trk/rte = 线路，trkpt/rtept = 节点，ele = 海拔，extensions 补项目私有字段。兼容 VirtGO 等用 route 格式导出的工具。 */
    private static final class GpxHandler extends DefaultHandler {
        final List<RouteLine> result = new ArrayList<>();
        RouteLine line;
        RouteNode node;
        String textTag;
        final StringBuilder text = new StringBuilder();

        @Override
        public void startElement(String uri, String localName, String qName, Attributes attrs) {
            String tag = tag(localName, qName);
            switch (tag) {
                case "trk":
                case "rte":
                    line = new RouteLine();
                    line.setUpdatedAt(System.currentTimeMillis());
                    break;
                case "trkpt":
                case "rtept":
                    if (line != null) {
                        node = new RouteNode();
                        int seq = line.getNodes().size() + 1;
                        node.setId(seq);
                        node.setOrder(seq);
                        node.setLat(parseDouble(attrs.getValue("lat"), 0.0D));
                        node.setLng(parseDouble(attrs.getValue("lon"), 0.0D));
                        node.setAlt(RouteNode.DEFAULT_ALT);
                    }
                    break;
                case "name":
                case "ele":
                case "gogogoRouteId":
                case "gogogoUpdatedAt":
                case "gogogoClosed":
                case "gogogoLoopCount":
                case "gogogoNodeId":
                case "gogogoOrder":
                    textTag = tag;
                    text.setLength(0);
                    break;
                default:
                    break;
            }
        }

        @Override
        public void characters(char[] ch, int start, int length) {
            if (textTag != null) {
                text.append(ch, start, length);
            }
        }

        @Override
        public void endElement(String uri, String localName, String qName) {
            String tag = tag(localName, qName);
            if (textTag != null && tag.equals(textTag)) {
                applyText(tag, text.toString().trim());
                textTag = null;
            }
            if (("trkpt".equals(tag) || "rtept".equals(tag)) && line != null && node != null) {
                line.getNodes().add(node);
                node = null;
            } else if ("trk".equals(tag) || "rte".equals(tag)) {
                if (line != null && !line.getNodes().isEmpty()) {
                    result.add(line);
                }
                line = null;
                node = null;
            }
        }

        private void applyText(String key, String value) {
            if ("name".equals(key)) {
                if (node != null) {
                    node.setName(value);
                } else if (line != null) {
                    line.setName(value);
                }
            } else if ("ele".equals(key)) {
                if (node != null) {
                    node.setAlt(parseDouble(value, RouteNode.DEFAULT_ALT));
                }
            } else if ("gogogoRouteId".equals(key) && line != null) {
                line.setId(value);
            } else if ("gogogoUpdatedAt".equals(key) && line != null) {
                line.setUpdatedAt(parseLong(value, System.currentTimeMillis()));
            } else if ("gogogoClosed".equals(key) && line != null) {
                line.setClosed(Boolean.parseBoolean(value));
            } else if ("gogogoLoopCount".equals(key) && line != null) {
                line.setLoopCount(parseInt(value, 1));
            } else if ("gogogoNodeId".equals(key) && node != null) {
                node.setId(parseInt(value, 0));
            } else if ("gogogoOrder".equals(key) && node != null) {
                node.setOrder(parseInt(value, 1));
            }
        }
    }

    /** KML 解析：Folder = 线路，带 Point 的 Placemark = 节点，ExtendedData 补私有字段。 */
    private static final class KmlHandler extends DefaultHandler {
        final List<RouteLine> result = new ArrayList<>();
        final List<double[]> lineCoords = new ArrayList<>();
        RouteLine line;
        RouteNode node;
        boolean inPlacemark;
        boolean inPoint;
        boolean inLineString;
        boolean pointSeen;
        String dataName;
        String textTag;
        final StringBuilder text = new StringBuilder();

        @Override
        public void startElement(String uri, String localName, String qName, Attributes attrs) {
            String tag = tag(localName, qName);
            switch (tag) {
                case "Folder":
                    ensureLine();
                    break;
                case "Placemark":
                    // 外部 KML 常把 Placemark 直接放在 Document 下（没有 Folder），此时建一条兜底线路。
                    ensureLine();
                    node = new RouteNode();
                    int seq = line.getNodes().size() + 1;
                    node.setId(seq);
                    node.setOrder(seq);
                    node.setAlt(RouteNode.DEFAULT_ALT);
                    inPlacemark = true;
                    pointSeen = false;
                    break;
                case "Point":
                    inPoint = true;
                    pointSeen = true;
                    break;
                case "LineString":
                    inLineString = true;
                    break;
                case "Data":
                    dataName = attrs.getValue("name");
                    break;
                case "name":
                case "value":
                case "coordinates":
                    textTag = tag;
                    text.setLength(0);
                    break;
                default:
                    break;
            }
        }

        @Override
        public void characters(char[] ch, int start, int length) {
            if (textTag != null) {
                text.append(ch, start, length);
            }
        }

        @Override
        public void endElement(String uri, String localName, String qName) {
            String tag = tag(localName, qName);
            if (textTag != null && tag.equals(textTag)) {
                String value = text.toString().trim();
                if ("name".equals(tag)) {
                    if (inPlacemark && node != null) {
                        node.setName(value);
                    } else if (line != null) {
                        line.setName(value);
                    }
                } else if ("value".equals(tag)) {
                    applyMeta(value);
                } else if ("coordinates".equals(tag)) {
                    parseCoordinates(value);
                }
                textTag = null;
            }
            if ("Point".equals(tag)) {
                inPoint = false;
            } else if ("LineString".equals(tag)) {
                inLineString = false;
            } else if ("Placemark".equals(tag)) {
                if (pointSeen && node != null && line != null) {
                    line.getNodes().add(node);
                }
                node = null;
                inPlacemark = false;
                pointSeen = false;
            } else if ("Folder".equals(tag) || "Document".equals(tag) || "kml".equals(tag) || "Kml".equals(tag)) {
                // Folder 是一“条”线路的边界；没有 Folder 时在 Document/kml 收尾处提交兜底线路。
                finishFolder();
            }
        }

        /** 没有 Folder 时也允许解析：Placemark / LineString 出现时懒创建一条线路。 */
        private void ensureLine() {
            if (line == null) {
                line = new RouteLine();
                line.setUpdatedAt(System.currentTimeMillis());
                lineCoords.clear();
            }
        }

        private void applyMeta(String value) {
            if (line == null || dataName == null) {
                return;
            }
            switch (dataName) {
                case "gogogoRouteId":
                    line.setId(value);
                    break;
                case "gogogoUpdatedAt":
                    line.setUpdatedAt(parseLong(value, System.currentTimeMillis()));
                    break;
                case "gogogoClosed":
                    line.setClosed(Boolean.parseBoolean(value));
                    break;
                case "gogogoLoopCount":
                    line.setLoopCount(parseInt(value, 1));
                    break;
                case "gogogoNodeId":
                    if (node != null) {
                        node.setId(parseInt(value, 0));
                    }
                    break;
                case "gogogoOrder":
                    if (node != null) {
                        node.setOrder(parseInt(value, 1));
                    }
                    break;
                default:
                    break;
            }
            dataName = null;
        }

        private void parseCoordinates(String value) {
            if (value.isEmpty()) {
                return;
            }
            String[] triples = value.split("\\s+");
            for (String triple : triples) {
                String[] xyz = triple.split(",");
                if (xyz.length < 2) {
                    continue;
                }
                double lng = parseDouble(xyz[0].trim(), Double.NaN);
                double lat = parseDouble(xyz[1].trim(), Double.NaN);
                if (Double.isNaN(lng) || Double.isNaN(lat)) {
                    continue;
                }
                double alt = xyz.length >= 3
                        ? parseDouble(xyz[2].trim(), RouteNode.DEFAULT_ALT)
                        : RouteNode.DEFAULT_ALT;
                double[] coord = new double[]{lng, lat, alt};
                if (inLineString) {
                    lineCoords.add(coord);
                } else if (inPoint && node != null) {
                    node.setLng(lng);
                    node.setLat(lat);
                    node.setAlt(alt);
                    break;
                }
            }
        }

        private void finishFolder() {
            if (line == null) {
                return;
            }
            // 外部工具导出的 KML 常常只有 LineString，没有逐点 Placemark，这里兜底还原。
            if (line.getNodes().isEmpty()) {
                int order = 1;
                for (double[] c : lineCoords) {
                    RouteNode n = new RouteNode(order, "", order, c[1], c[0], c[2]);
                    line.getNodes().add(n);
                    order++;
                }
            }
            if (!line.getNodes().isEmpty()) {
                if (line.getName() == null || line.getName().trim().isEmpty()) {
                    line.setName("导入路线");
                }
                result.add(line);
            }
            line = null;
        }
    }

    /*============================== GeoJSON 解析 ==============================*/

    /** 解析标准 GeoJSON：FeatureCollection / Feature / 直接 geometry；坐标顺序 [经度,纬度,海拔]。 */
    private static List<RouteLine> decodeGeoJson(String json) {
        Object root;
        try {
            root = new JsonReader(json).readValue();
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Invalid GeoJSON file", e);
        }
        List<RouteLine> result = new ArrayList<>();
        collectGeoJson(root, result);
        return result;
    }

    private static void collectGeoJson(Object node, List<RouteLine> out) {
        if (node instanceof List) {
            for (Object child : (List<?>) node) {
                collectGeoJson(child, out);
            }
            return;
        }
        if (!(node instanceof Map)) {
            return;
        }
        Map<?, ?> obj = (Map<?, ?>) node;
        String type = str(obj.get("type"));
        if ("FeatureCollection".equals(type)) {
            Object features = obj.get("features");
            if (features instanceof List) {
                collectGeoJson(features, out);
            }
            return;
        }
        if ("Feature".equals(type)) {
            Object propsObj = obj.get("properties");
            Map<?, ?> props = propsObj instanceof Map ? (Map<?, ?>) propsObj : null;
            String name = props == null ? "" : str(props.get("name"));
            if (name.isEmpty() && props != null) {
                name = str(props.get("title"));
            }
            addGeoGeometry(obj.get("geometry"), name, props, out);
            return;
        }
        // 直接给出的 geometry 对象
        addGeoGeometry(obj, "", null, out);
    }

    private static void addGeoGeometry(Object geometry, String name, Map<?, ?> props, List<RouteLine> out) {
        if (!(geometry instanceof Map)) {
            return;
        }
        Map<?, ?> geo = (Map<?, ?>) geometry;
        String type = str(geo.get("type"));
        Object coords = geo.get("coordinates");
        if ("LineString".equals(type)) {
            RouteLine line = geoLine(name, props);
            addGeoPoints(line, coords);
            if (!line.getNodes().isEmpty()) {
                out.add(line);
            }
        } else if ("MultiLineString".equals(type)) {
            if (coords instanceof List) {
                for (Object part : (List<?>) coords) {
                    RouteLine line = geoLine(name, props);
                    addGeoPoints(line, part);
                    if (!line.getNodes().isEmpty()) {
                        out.add(line);
                    }
                }
            }
        } else if ("Point".equals(type) || "MultiPoint".equals(type)) {
            RouteLine line = geoLine(name, props);
            if ("Point".equals(type)) {
                addGeoPoint(line, coords);
            } else if (coords instanceof List) {
                for (Object point : (List<?>) coords) {
                    addGeoPoint(line, point);
                }
            }
            if (!line.getNodes().isEmpty()) {
                out.add(line);
            }
        }
    }

    private static RouteLine geoLine(String name, Map<?, ?> props) {
        RouteLine line = new RouteLine();
        line.setName(name == null || name.isEmpty() ? "导入路线" : name);
        line.setUpdatedAt(System.currentTimeMillis());
        if (props != null) {
            Object closed = props.get("closed");
            if (closed instanceof Boolean) {
                line.setClosed((Boolean) closed);
            }
            Object loops = props.get("loopCount");
            if (loops instanceof Number) {
                line.setLoopCount(((Number) loops).intValue());
            }
        }
        return line;
    }

    private static void addGeoPoints(RouteLine line, Object coords) {
        if (!(coords instanceof List)) {
            return;
        }
        for (Object point : (List<?>) coords) {
            addGeoPoint(line, point);
        }
    }

    private static void addGeoPoint(RouteLine line, Object point) {
        if (!(point instanceof List)) {
            return;
        }
        List<?> arr = (List<?>) point;
        if (arr.size() < 2) {
            return;
        }
        Object lo = arr.get(0);
        Object la = arr.get(1);
        if (!(lo instanceof Number) || !(la instanceof Number)) {
            return;
        }
        double lng = ((Number) lo).doubleValue();
        double lat = ((Number) la).doubleValue();
        if (Double.isNaN(lng) || Double.isNaN(lat) || Double.isInfinite(lng) || Double.isInfinite(lat)) {
            return;
        }
        double alt = RouteNode.DEFAULT_ALT;
        if (arr.size() >= 3 && arr.get(2) instanceof Number) {
            alt = ((Number) arr.get(2)).doubleValue();
        }
        int order = line.getNodes().size() + 1;
        line.getNodes().add(new RouteNode(order, "", order, lat, lng, alt));
    }

    private static String str(Object value) {
        return value instanceof String ? (String) value : "";
    }

    /** 极简 JSON 读取器：只产出 Map/List/String/Number/Boolean/null，不引入任何依赖。 */
    private static final class JsonReader {
        private final String src;
        private int pos;

        JsonReader(String src) {
            this.src = src;
        }

        Object readValue() {
            skipWs();
            if (pos >= src.length()) {
                throw new IllegalArgumentException("Unexpected end of JSON");
            }
            char c = src.charAt(pos);
            switch (c) {
                case '{':
                    return readObject();
                case '[':
                    return readArray();
                case '"':
                    return readString();
                case 't':
                    expect("true");
                    return Boolean.TRUE;
                case 'f':
                    expect("false");
                    return Boolean.FALSE;
                case 'n':
                    expect("null");
                    return null;
                default:
                    return readNumber();
            }
        }

        private void expect(String word) {
            if (!src.startsWith(word, pos)) {
                throw new IllegalArgumentException("Bad JSON at " + pos);
            }
            pos += word.length();
        }

        private void skipWs() {
            while (pos < src.length() && Character.isWhitespace(src.charAt(pos))) {
                pos++;
            }
        }

        private Map<String, Object> readObject() {
            Map<String, Object> map = new LinkedHashMap<>();
            pos++; // {
            skipWs();
            if (pos < src.length() && src.charAt(pos) == '}') {
                pos++;
                return map;
            }
            while (true) {
                skipWs();
                String key = readString();
                skipWs();
                if (pos >= src.length() || src.charAt(pos) != ':') {
                    throw new IllegalArgumentException("Expected ':' at " + pos);
                }
                pos++;
                map.put(key, readValue());
                skipWs();
                if (pos >= src.length()) {
                    throw new IllegalArgumentException("Unterminated object");
                }
                char c = src.charAt(pos++);
                if (c == '}') {
                    break;
                }
                if (c != ',') {
                    throw new IllegalArgumentException("Expected ',' at " + (pos - 1));
                }
            }
            return map;
        }

        private List<Object> readArray() {
            List<Object> list = new ArrayList<>();
            pos++; // [
            skipWs();
            if (pos < src.length() && src.charAt(pos) == ']') {
                pos++;
                return list;
            }
            while (true) {
                list.add(readValue());
                skipWs();
                if (pos >= src.length()) {
                    throw new IllegalArgumentException("Unterminated array");
                }
                char c = src.charAt(pos++);
                if (c == ']') {
                    break;
                }
                if (c != ',') {
                    throw new IllegalArgumentException("Expected ',' at " + (pos - 1));
                }
            }
            return list;
        }

        private String readString() {
            skipWs();
            if (pos >= src.length() || src.charAt(pos) != '"') {
                throw new IllegalArgumentException("Expected string at " + pos);
            }
            pos++;
            StringBuilder sb = new StringBuilder();
            while (pos < src.length()) {
                char c = src.charAt(pos++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c != '\\') {
                    sb.append(c);
                    continue;
                }
                if (pos >= src.length()) {
                    break;
                }
                char e = src.charAt(pos++);
                switch (e) {
                    case '"': sb.append('"'); break;
                    case '\\': sb.append('\\'); break;
                    case '/': sb.append('/'); break;
                    case 'b': sb.append('\b'); break;
                    case 'f': sb.append('\f'); break;
                    case 'n': sb.append('\n'); break;
                    case 'r': sb.append('\r'); break;
                    case 't': sb.append('\t'); break;
                    case 'u':
                        if (pos + 4 > src.length()) {
                            throw new IllegalArgumentException("Bad unicode escape");
                        }
                        sb.append((char) Integer.parseInt(src.substring(pos, pos + 4), 16));
                        pos += 4;
                        break;
                    default:
                        throw new IllegalArgumentException("Bad escape at " + (pos - 1));
                }
            }
            throw new IllegalArgumentException("Unterminated string");
        }

        private Double readNumber() {
            int start = pos;
            if (pos < src.length() && (src.charAt(pos) == '-' || src.charAt(pos) == '+')) {
                pos++;
            }
            while (pos < src.length()) {
                char c = src.charAt(pos);
                if ((c >= '0' && c <= '9') || c == '.' || c == 'e' || c == 'E' || c == '-' || c == '+') {
                    pos++;
                } else {
                    break;
                }
            }
            if (start == pos) {
                throw new IllegalArgumentException("Bad JSON at " + pos);
            }
            try {
                return Double.valueOf(src.substring(start, pos));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Bad number at " + start, e);
            }
        }
    }

    /*============================== 小工具 ==============================*/

    private static void gpxExt(StringBuilder sb, String key, String value, int indent) {
        spaces(sb, indent);
        sb.append('<').append(key).append('>').append(esc(value))
                .append("</").append(key).append(">\n");
    }

    private static void kmlData(StringBuilder sb, String key, String value, int indent) {
        spaces(sb, indent);
        sb.append("<Data name=\"").append(key).append("\"><value>")
                .append(esc(value)).append("</value></Data>\n");
    }

    private static void spaces(StringBuilder sb, int n) {
        for (int i = 0; i < n; i++) {
            sb.append(' ');
        }
    }

    /** KML coordinates 顺序是 经度,纬度,海拔。 */
    private static String coord(RouteNode node) {
        return num(node.getLng()) + "," + num(node.getLat()) + "," + num(node.getAlt());
    }

    private static String num(double v) {
        return Double.toString(Double.isNaN(v) || Double.isInfinite(v) ? 0.0D : v);
    }

    private static String esc(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&':
                    out.append("&amp;");
                    break;
                case '<':
                    out.append("&lt;");
                    break;
                case '>':
                    out.append("&gt;");
                    break;
                case '"':
                    out.append("&quot;");
                    break;
                case '\'':
                    out.append("&apos;");
                    break;
                default:
                    // XML 1.0 不接受除制表/换行/回车外的控制字符
                    if (c >= 0x20 || c == '\n' || c == '\r' || c == '\t') {
                        out.append(c);
                    }
                    break;
            }
        }
        return out.toString();
    }

    private static String tag(String localName, String qName) {
        return localName != null && !localName.isEmpty() ? localName : (qName == null ? "" : qName);
    }

    private static double parseDouble(String s, double fallback) {
        try {
            if (s == null || s.trim().isEmpty()) {
                return fallback;
            }
            double v = Double.parseDouble(s.trim());
            return Double.isNaN(v) || Double.isInfinite(v) ? fallback : v;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static long parseLong(String s, long fallback) {
        try {
            return s == null || s.trim().isEmpty() ? fallback : Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int parseInt(String s, int fallback) {
        try {
            return s == null || s.trim().isEmpty() ? fallback : Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
