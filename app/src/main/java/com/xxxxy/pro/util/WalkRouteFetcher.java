package com.xxxxy.pro.util;

import android.os.Handler;
import android.os.Looper;

import com.baidu.mapapi.model.LatLng;
import com.baidu.mapapi.search.core.SearchResult;
import com.baidu.mapapi.search.route.BikingRouteResult;
import com.baidu.mapapi.search.route.DrivingRouteResult;
import com.baidu.mapapi.search.route.IndoorRouteResult;
import com.baidu.mapapi.search.route.IntegralRouteResult;
import com.baidu.mapapi.search.route.MassTransitRouteResult;
import com.baidu.mapapi.search.route.OnGetRoutePlanResultListener;
import com.baidu.mapapi.search.route.PlanNode;
import com.baidu.mapapi.search.route.RoutePlanSearch;
import com.baidu.mapapi.search.route.TransitRouteResult;
import com.baidu.mapapi.search.route.WalkingRouteLine;
import com.baidu.mapapi.search.route.WalkingRoutePlanOption;
import com.baidu.mapapi.search.route.WalkingRouteResult;

import java.util.ArrayList;
import java.util.List;

/**
 * 步行路径规划封装：发起百度 walkingSearch，把各 step 的 wayPoints 按间距抽稀后，
 * 在主线程以 {@code List<LatLng>}（BD09）回吐给调用方。
 *
 * <p>本类只负责算路，不触碰 RoutePlanner / 服务状态；销毁必须与宿主生命周期配对，
 * 避免 RoutePlanSearch 泄漏。</p>
 */
public class WalkRouteFetcher {

    /** 失败标识：未找到可行步行路线。 */
    public static final String FAIL_NO_ROUTE = "no_route";

    /** 相邻保留点的最小间距（米），用于抽稀，避免节点过密。 */
    private static final double MIN_POINT_GAP_METERS = 8.0D;
    /** 纬度 1 度约等于的米数，用于简单经纬度距离估算。 */
    private static final double METERS_PER_DEGREE = 111320.0D;

    /** 算路结果回调，保证在主线程执行。 */
    public interface WalkRouteCallback {
        void onSuccess(List<LatLng> points);

        void onFailure(String msg);
    }

    private final RoutePlanSearch mSearch;
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private volatile WalkRouteCallback mCallback;
    /** 请求代号：每次 request 递增，投递回调时比对以丢弃过期结果，防止连续点导航时旧结果覆盖新结果。 */
    private volatile int mRequestGeneration = 0;

    private WalkRouteFetcher() {
        mSearch = RoutePlanSearch.newInstance();
        // 监听器改为每次 request 绑定一个捕获当次 gen 的实例，见 request()。
        // 百度 SDK 在 walkingSearch() 调用时抓取当前 listener 存入请求对象，
        // 回调不携带请求代号；因此不能用单一 listener 在回调时刻读 mRequestGeneration。
    }

    /** @return 新的算路封装实例 */
    public static WalkRouteFetcher newInstance() {
        return new WalkRouteFetcher();
    }

    /**
     * 发起一次步行算路，结果/失败均在主线程回调。
     *
     * @param from     起点（BD09）
     * @param to       终点（BD09）
     * @param callback 结果回调，不可为 null
     */
    public void request(LatLng from, LatLng to, WalkRouteCallback callback) {
        mCallback = callback;
        final int gen = ++mRequestGeneration;
        if (from == null || to == null || callback == null) {
            notifyFailure(null, gen);
            return;
        }
        // 每次请求绑定独立监听器，捕获发起时代号 gen；
        // 旧请求的结果即使晚到，也会被 gen != mRequestGeneration 判定丢弃。
        mSearch.setOnGetRoutePlanResultListener(new WalkResultListener(gen));
        WalkingRoutePlanOption option = new WalkingRoutePlanOption()
                .from(PlanNode.withLocation(from))
                .to(PlanNode.withLocation(to));
        boolean requested = mSearch.walkingSearch(option);
        if (!requested) {
            notifyFailure(null, gen);
        }
    }

    /** 销毁百度搜索对象，必须与宿主 onDestroy 配对调用。 */
    public void destroy() {
        mCallback = null;
        mSearch.destroy();
    }

    /**
     * 单次请求绑定的结果监听器：捕获发起时的 gen。
     *
     * <p>原实现让本类实现 OnGetRoutePlanResultListener，并在回调里读取
     * mRequestGeneration（回调时刻的值），导致连点时 gen 恒等于当前值、过期判定失效。
     * 改为按请求实例化后，每个回调都携带自己发起时的代号。</p>
     */
    private final class WalkResultListener implements OnGetRoutePlanResultListener {
        private final int mGen;

        WalkResultListener(int gen) {
            mGen = gen;
        }

        @Override
        public void onGetWalkingRouteResult(WalkingRouteResult result) {
            handleWalkingResult(result, mGen);
        }

        @Override
        public void onGetTransitRouteResult(TransitRouteResult transitRouteResult) {
        }

        @Override
        public void onGetMassTransitRouteResult(MassTransitRouteResult massTransitRouteResult) {
        }

        @Override
        public void onGetDrivingRouteResult(DrivingRouteResult drivingRouteResult) {
        }

        @Override
        public void onGetIndoorRouteResult(IndoorRouteResult indoorRouteResult) {
        }

        @Override
        public void onGetBikingRouteResult(BikingRouteResult bikingRouteResult) {
        }

        @Override
        public void onGetIntegralRouteResult(IntegralRouteResult integralRouteResult) {
        }
    }

    /** 处理步行算路结果：gen 为发起时代号，过期结果直接丢弃。 */
    private void handleWalkingResult(WalkingRouteResult result, final int gen) {
        if (result == null || result.error != SearchResult.ERRORNO.NO_ERROR) {
            // 错误码透传：err_null / err_<ERRORNO>，调用方区别于「无可行路线」
            notifyFailure(result == null ? "err_null" : ("err_" + result.error), gen);
            return;
        }
        List<WalkingRouteLine> lines = result.getRouteLines();
        if (lines == null || lines.isEmpty()) {
            notifyFailure(FAIL_NO_ROUTE, gen);
            return;
        }
        WalkingRouteLine line = lines.get(0);
        List<WalkingRouteLine.WalkingStep> steps = line == null ? null : line.getAllStep();
        if (steps == null || steps.isEmpty()) {
            notifyFailure(FAIL_NO_ROUTE, gen);
            return;
        }

        List<LatLng> raw = new ArrayList<>();
        for (WalkingRouteLine.WalkingStep step : steps) {
            if (step == null) {
                continue;
            }
            List<LatLng> wayPoints = step.getWayPoints();
            if (wayPoints == null) {
                continue;
            }
            for (LatLng point : wayPoints) {
                if (point != null) {
                    raw.add(point);
                }
            }
        }
        if (raw.size() < 2) {
            notifyFailure(FAIL_NO_ROUTE, gen);
            return;
        }

        final List<LatLng> thinned = thin(raw);
        mMainHandler.post(new Runnable() {
            @Override
            public void run() {
                // 连续点导航时，旧请求的结果若晚于新请求到达则丢弃，避免覆盖
                if (gen != mRequestGeneration) {
                    return;
                }
                WalkRouteCallback callback = mCallback;
                if (callback != null) {
                    callback.onSuccess(thinned);
                }
            }
        });
    }

    /** 失败统一切回主线程回调；gen 不匹配说明已被新请求取代，直接丢弃。 */
    private void notifyFailure(final String msg, final int gen) {
        mMainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (gen != mRequestGeneration) {
                    return;
                }
                WalkRouteCallback callback = mCallback;
                if (callback != null) {
                    callback.onFailure(msg);
                }
            }
        });
    }

    /** 按 8 米间距抽稀，始终保留首点与终点。 */
    private static List<LatLng> thin(List<LatLng> points) {
        List<LatLng> out = new ArrayList<>();
        LatLng lastKept = null;
        for (LatLng point : points) {
            if (lastKept == null || distanceMeters(lastKept, point) >= MIN_POINT_GAP_METERS) {
                out.add(point);
                lastKept = point;
            }
        }
        LatLng destination = points.get(points.size() - 1);
        if (out.get(out.size() - 1) != destination) {
            out.add(destination);
        }
        return out;
    }

    /** 经纬度距离估算：纬度每度约 111320 米，经度按中纬度余弦修正。 */
    private static double distanceMeters(LatLng a, LatLng b) {
        double dLat = (b.latitude - a.latitude) * METERS_PER_DEGREE;
        double midLatRad = Math.toRadians((a.latitude + b.latitude) / 2.0D);
        double dLng = (b.longitude - a.longitude) * METERS_PER_DEGREE * Math.cos(midLatRad);
        return Math.sqrt(dLat * dLat + dLng * dLng);
    }
}
