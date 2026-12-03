package com.xxxxy.service;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.location.Criteria;
import android.location.Location;
import android.location.LocationManager;
import android.location.provider.ProviderProperties;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Process;
import android.os.SystemClock;
import android.widget.RemoteViews;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.preference.PreferenceManager;

import com.elvishew.xlog.XLog;
import com.xxxxy.pro.MainActivity;
import com.xxxxy.pro.R;
import com.xxxxy.pro.model.RouteNode;
import com.xxxxy.pro.util.GaitSpec;
import com.xxxxy.pro.util.RouteDraftStore;
import com.xxxxy.joystick.JoyStick;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ServiceGo extends Service {
    // 定位相关变量
    public static final double DEFAULT_LAT = 36.667662;
    public static final double DEFAULT_LNG = 117.027707;
    public static final double DEFAULT_ALT = 55.0D;
    public static final float DEFAULT_BEA = 0.0F;
    // 回放线程写入、定位线程读取，volatile 保证跨线程可见；原注入逻辑保持不变
    private volatile double mCurLat = DEFAULT_LAT;
    private volatile double mCurLng = DEFAULT_LNG;
    private volatile double mCurAlt = DEFAULT_ALT;
    private volatile float mCurBea = DEFAULT_BEA;

    // P1 增量 R-02：运动参数（服务每次模拟全新启动，onCreate 读取一次）
    private static final String KEY_MOVE_DIRECTION = "setting_move_direction";
    private static final String KEY_LOCATION_ACCURACY = "setting_location_accuracy";
    private static final String KEY_UPDATE_INTERVAL = "setting_update_interval";
    private static final String KEY_GPS_VERTICAL_ACCURACY = "setting_gps_vertical_accuracy";
    private static final String KEY_NETWORK_ACCURACY = "setting_network_accuracy";
    private static final String KEY_SATELLITES_RANGE = "setting_satellites_range";
    private static final String KEY_SPEED_ACCURACY = "setting_speed_accuracy";
    private static final float DEFAULT_ACCURACY_METERS = 5f;
    private static final long DEFAULT_UPDATE_INTERVAL_MS = 1000L;
    private static final long MIN_UPDATE_INTERVAL_MS = 50L;
    private static final long MAX_UPDATE_INTERVAL_MS = 60000L;
    private static final float DEFAULT_GPS_VERTICAL_ACCURACY = 5f;
    private static final float DEFAULT_NETWORK_ACCURACY = 50f;
    private static final float DEFAULT_SPEED_ACCURACY = 0.5f;
    private static final int DEFAULT_SATELLITES_MIN = 7;
    private static final int DEFAULT_SATELLITES_MAX = 10;
    private Float mFixedBearing = null;                       // null = auto（沿用摇杆 mCurBea）
    private float mAccuracyMeters = DEFAULT_ACCURACY_METERS;
    private long mIntervalMs = DEFAULT_UPDATE_INTERVAL_MS;
    // 定位高级参数（服务启动时读取一次）
    private float mGpsVerticalAccuracy = DEFAULT_GPS_VERTICAL_ACCURACY;
    private float mNetworkAccuracy = DEFAULT_NETWORK_ACCURACY;
    private int mSatellitesMin = DEFAULT_SATELLITES_MIN;
    private int mSatellitesMax = DEFAULT_SATELLITES_MAX;
    private float mSpeedAccuracy = DEFAULT_SPEED_ACCURACY;
    private final java.util.Random mSatellitesRandom = new java.util.Random();

    private volatile double mSpeed = 1.2;        /* 默认的速度，单位 m/s */
    private static final int HANDLER_MSG_ID = 0;
    private static final String SERVICE_GO_HANDLER_NAME = "ServiceGoLocation";
    private LocationManager mLocManager;
    private HandlerThread mLocHandlerThread;
    private Handler mLocHandler;
    private boolean isStop = false;
    // 通知栏消息：只保留前台服务常驻通知，显示/隐藏摇杆动作已移除
    /** 通知点击意图的 extra：置位表示「点通知弹回放进度框」，MainActivity.onNewIntent 识别。 */
    public static final String EXTRA_SHOW_PLAYBACK_PROGRESS = "extra_show_playback_progress";

    private static final int SERVICE_GO_NOTE_ID = 1;
    private static final String SERVICE_GO_NOTE_CHANNEL_ID = "SERVICE_GO_NOTE";
    private static final String SERVICE_GO_NOTE_CHANNEL_NAME = "SERVICE_GO_NOTE";
    /** 通知栏运行统计刷新间隔 */
    private static final long NOTIFY_TICK_MS = 1000L;
    /** 本次模拟的累计距离（米）与计时起点；定位 HandlerThread 写、Binder 线程写、主线程 ticker 读 */
    private volatile double mRunDistanceM = 0D;
    /** 当前路线总长（米），0 表示无路线（摇杆自由行走，剩余距离无意义）；setRoute() Binder 线程写 */
    private volatile double mRunRouteTotalM = 0D;
    private long mRunStartElapsedMs = 0L;
    /** 相邻注入点经纬度：定位 HandlerThread 写、主线程 ticker 读 */
    private volatile double mLastRunLat = 0D;
    private volatile double mLastRunLng = 0D;
    private PendingIntent mNotificationClickPI;
    private final Runnable mRunTicker = new Runnable() {
        @Override
        public void run() {
            if (isStop) {
                return;
            }
            updateRunNotification();
            mMainHandler.postDelayed(this, NOTIFY_TICK_MS);
        }
    };
    // 摇杆相关
    private JoyStick mJoyStick;

    // 线路回放相关：独立线程插值，不触碰 mLocHandler 消息队列
    private RoutePlaybackController mPlayback;
    private volatile boolean mPlaybackActive = false;
    /** 已归位到 1 号点、等待再次点开始才起步。回放线程与服务线程共享，需 volatile。 */
    private volatile boolean mArmedAtStart = false;
    /** 导航路线标记：下一次点「开始」直接从 1 号点走（单程），不走归位两步走。 */
    private volatile boolean mNavRouteOnceStart = false;
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private List<RouteNode> mRouteNodes = new ArrayList<>();
    // 位置页推送的闭环标记与回放圈数（仅闭环且圈数>1 时启用多圈）
    private volatile boolean mRouteClosed = false;
    private volatile int mRouteLoops = 1;
    private RouteDraftStore mDraftStore;
    private static final double DEFAULT_WALK_SPEED_MPS = 1.2D;
    // 悬浮窗当前速度档（<0 表示未选档，回退步行设置）
    private volatile double mSelectedSpeedMps = -1.0D;
    // 悬浮窗当前步态：非 null=走/跑按步推进；null=骑行连续。mSpeedModeSelected 区分"未选档"
    private volatile GaitSpec mSelectedGait = null;
    private volatile boolean mSpeedModeSelected = false;

    private final ServiceGoBinder mBinder = new ServiceGoBinder();

    @Override
    public IBinder onBind(Intent intent) {
        return mBinder;
    }

    @Override
    public void onCreate() {
        super.onCreate();

        mLocManager = (LocationManager) this.getSystemService(Context.LOCATION_SERVICE);

        removeTestProviderNetwork();
        addTestProviderNetwork();

        removeTestProviderGPS();
        addTestProviderGPS();

        // P1 R-02：必须在定位线程启动前读取方向/精度/间隔
        loadMotionParams();

        initGoLocation();

        initNotification();

        // 通知栏运行统计：从服务启动开始计时，每秒刷新一次
        mRunStartElapsedMs = SystemClock.elapsedRealtime();
        mMainHandler.removeCallbacks(mRunTicker);
        mMainHandler.postDelayed(mRunTicker, NOTIFY_TICK_MS);

        mDraftStore = new RouteDraftStore(this);

        initJoyStick();

        initPlayback();
    }

    /** 初始化回放控制器；帧落点只更新坐标字段，摇杆同步切回主线程执行。 */
    private void initPlayback() {
        mPlayback = new RoutePlaybackController(new RoutePlaybackController.FrameCallback() {
            @Override
            public void onFrame(double lng, double lat, double alt, double bearing) {
                applyPlaybackFrame(lng, lat, alt, bearing);
            }

            @Override
            public void onFinished() {
                mPlaybackActive = false;
                mArmedAtStart = false;
                mNavRouteOnceStart = false;
                syncPlaybackUi(false);
                XLog.i("ServiceGo: playback finished");
            }
        });
    }

    /** 兼容旧调用：两态映射到三态后统一走 {@link #syncPlaybackState(int)}。 */
    private void syncPlaybackUi(final boolean active) {
        syncPlaybackState(active ? JoyStick.PLAY_RUNNING : JoyStick.PLAY_IDLE);
    }

    /** 回放三态切回主线程同步到悬浮窗按钮（回放线程禁止直接操作 View）。 */
    private void syncPlaybackState(final int state) {
        mMainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (mJoyStick != null) {
                    mJoyStick.setPlaybackState(state);
                }
            }
        });
    }

    /**
     * 回放帧落点：只写坐标/方向/速度字段并同步摇杆位置。
     *
     * <p>严禁在此调用 setPosition —— 它会 removeMessages/sendEmptyMessage，
     * 打乱定位线程按 mIntervalMs 的独立注入节奏。</p>
     */
    public void applyPlaybackFrame(double lng, double lat, double alt, double bearing) {
        mCurLng = lng;
        mCurLat = lat;
        mCurAlt = alt;
        mCurBea = (float) bearing;
        if (mPlayback != null) {
            mSpeed = mPlayback.getSpeedMps();
        }
        if (mJoyStick != null) {
            mMainHandler.post(new Runnable() {
                @Override
                public void run() {
                    if (mJoyStick != null) {
                        mJoyStick.setCurrentPosition(lng, lat, alt);
                    }
                }
            });
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // 系统重建 Service 时 intent 可能为 null，不读取参数，保持默认值
        if (intent == null) {
            return START_STICKY;
        }
        mCurLng = intent.getDoubleExtra(MainActivity.LNG_MSG_ID, DEFAULT_LNG);
        mCurLat = intent.getDoubleExtra(MainActivity.LAT_MSG_ID, DEFAULT_LAT);
        mCurAlt = intent.getDoubleExtra(MainActivity.ALT_MSG_ID, DEFAULT_ALT);

        mJoyStick.setCurrentPosition(mCurLng, mCurLat, mCurAlt);

        return super.onStartCommand(intent, flags, startId);
    }

    @Override
    public void onDestroy() {
        isStop = true;
        if (mPlayback != null) {
            mPlayback.stop();
        }
        mPlaybackActive = false;
        mArmedAtStart = false;
        mNavRouteOnceStart = false;
        mMainHandler.removeCallbacks(mRunTicker);
        mMainHandler.removeCallbacksAndMessages(null);
        if (mLocHandler != null) {
            mLocHandler.removeMessages(HANDLER_MSG_ID);
        }
        if (mLocHandlerThread != null) {
            mLocHandlerThread.quit();
            // 唤醒 Thread.sleep(mIntervalMs)，让定位线程及时退出而不是等到超大间隔睡满
            mLocHandlerThread.interrupt();
        }

        if (mJoyStick != null) {
            mJoyStick.destroy();
        }

        removeTestProviderNetwork();
        removeTestProviderGPS();

        stopForeground(STOP_FOREGROUND_REMOVE);

        super.onDestroy();
    }

    /**
     * 从默认 SharedPreferences 读取运动参数。
     * 所有解析均在内部 try/catch，保证 NumberFormatException 不会冒泡到定位线程；
     * 仅记录一行脱敏日志（来源与数值），不打印任何 AK。
     */
    private void loadMotionParams() {
        try {
            SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(this);

            // 固定方向：仅白名单 0/90/180/270 生效；auto / 非法值 → null（跟随摇杆）
            mFixedBearing = null;
            String direction = sp.getString(KEY_MOVE_DIRECTION, "auto");
            if (direction != null) {
                String value = direction.trim();
                if ("0".equals(value) || "90".equals(value)
                        || "180".equals(value) || "270".equals(value)) {
                    mFixedBearing = Float.parseFloat(value);
                }
            }

            // 定位精度（米）：解析失败 / NaN / <=0 → 5f
            mAccuracyMeters = DEFAULT_ACCURACY_METERS;
            try {
                float accuracy = Float.parseFloat(
                        sp.getString(KEY_LOCATION_ACCURACY, String.valueOf(DEFAULT_ACCURACY_METERS)));
                if (!Float.isNaN(accuracy) && !Float.isInfinite(accuracy) && accuracy > 0f) {
                    mAccuracyMeters = accuracy;
                }
            } catch (NumberFormatException e) {
                mAccuracyMeters = DEFAULT_ACCURACY_METERS;
            }

            // 更新间隔（毫秒）：解析失败 → 50L；<50 → 50L；>60000 → 钳制到 60000L
            mIntervalMs = DEFAULT_UPDATE_INTERVAL_MS;
            try {
                long interval = Long.parseLong(
                        sp.getString(KEY_UPDATE_INTERVAL, String.valueOf(DEFAULT_UPDATE_INTERVAL_MS)));
                if (interval > MAX_UPDATE_INTERVAL_MS) {
                    mIntervalMs = MAX_UPDATE_INTERVAL_MS;
                } else {
                    mIntervalMs = interval >= MIN_UPDATE_INTERVAL_MS ? interval : MIN_UPDATE_INTERVAL_MS;
                }
            } catch (NumberFormatException e) {
                mIntervalMs = MIN_UPDATE_INTERVAL_MS;
            }

            // GPS 垂直精度（米）
            mGpsVerticalAccuracy = parsePositiveFloat(
                    sp.getString(KEY_GPS_VERTICAL_ACCURACY, String.valueOf(DEFAULT_GPS_VERTICAL_ACCURACY)),
                    DEFAULT_GPS_VERTICAL_ACCURACY);

            // 网络定位精度（米）：与 GPS 水平精度分开，网络 provider 单独使用
            mNetworkAccuracy = parsePositiveFloat(
                    sp.getString(KEY_NETWORK_ACCURACY, String.valueOf(DEFAULT_NETWORK_ACCURACY)),
                    DEFAULT_NETWORK_ACCURACY);

            // 速度精度因子（米/秒）
            mSpeedAccuracy = parsePositiveFloat(
                    sp.getString(KEY_SPEED_ACCURACY, String.valueOf(DEFAULT_SPEED_ACCURACY)),
                    DEFAULT_SPEED_ACCURACY);

            // 卫星数量范围：支持 "7-10" 或单个数字 "7"，非法值回退默认
            parseSatellitesRange(sp.getString(KEY_SATELLITES_RANGE,
                    DEFAULT_SATELLITES_MIN + "-" + DEFAULT_SATELLITES_MAX));
        } catch (Exception e) {
            // SP 不可用等极端情况：保持最小安全值，绝不让异常进入定位线程
            mFixedBearing = null;
            mAccuracyMeters = DEFAULT_ACCURACY_METERS;
            mIntervalMs = MIN_UPDATE_INTERVAL_MS;
            mGpsVerticalAccuracy = DEFAULT_GPS_VERTICAL_ACCURACY;
            mNetworkAccuracy = DEFAULT_NETWORK_ACCURACY;
            mSpeedAccuracy = DEFAULT_SPEED_ACCURACY;
            mSatellitesMin = DEFAULT_SATELLITES_MIN;
            mSatellitesMax = DEFAULT_SATELLITES_MAX;
        }
        XLog.i("ServiceGo motion params: bearing=" + (mFixedBearing == null ? "auto" : mFixedBearing)
                + ", accuracy=" + mAccuracyMeters + "m, interval=" + mIntervalMs + "ms"
                + ", vAccuracy=" + mGpsVerticalAccuracy + "m, netAccuracy=" + mNetworkAccuracy + "m"
                + ", satellites=" + mSatellitesMin + "-" + mSatellitesMax
                + ", speedAccuracy=" + mSpeedAccuracy);
    }

    /** 解析正数浮点设置：解析失败 / NaN / 无穷 / <=0 时使用默认值。 */
    private static float parsePositiveFloat(String raw, float fallback) {
        try {
            float value = Float.parseFloat(raw == null ? "" : raw.trim());
            return (!Float.isNaN(value) && !Float.isInfinite(value) && value > 0f) ? value : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** 解析卫星数量范围："min-max" 或单个数字；非法 / 倒置时回退默认 7-10。 */
    private void parseSatellitesRange(String raw) {
        try {
            String value = raw == null ? "" : raw.trim();
            if (value.contains("-")) {
                String[] parts = value.split("-", 2);
                int lo = Integer.parseInt(parts[0].trim());
                int hi = Integer.parseInt(parts[1].trim());
                if (lo > 0 && hi >= lo && hi <= 255) {
                    mSatellitesMin = lo;
                    mSatellitesMax = hi;
                    return;
                }
            } else {
                int only = Integer.parseInt(value);
                if (only > 0 && only <= 255) {
                    mSatellitesMin = mSatellitesMax = only;
                    return;
                }
            }
        } catch (NumberFormatException e) {
            // 落入下方回退
        }
        mSatellitesMin = DEFAULT_SATELLITES_MIN;
        mSatellitesMax = DEFAULT_SATELLITES_MAX;
    }

    /** 每次注入时按设置在 [min, max] 内取一个随机卫星数。 */
    private int nextSatellites() {
        if (mSatellitesMax <= mSatellitesMin) {
            return mSatellitesMin;
        }
        return mSatellitesMin + mSatellitesRandom.nextInt(mSatellitesMax - mSatellitesMin + 1);
    }

    private void initNotification() {
        NotificationChannel mChannel = new NotificationChannel(SERVICE_GO_NOTE_CHANNEL_ID, SERVICE_GO_NOTE_CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT);
        NotificationManager notificationManager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);

        if (notificationManager != null) {
            notificationManager.createNotificationChannel(mChannel);
        }

        // 点通知回位置页并弹回放进度框（MainActivity 识别 extra）；显示/隐藏摇杆广播与动作已移除
        Intent clickIntent = new Intent(this, MainActivity.class);
        clickIntent.putExtra(EXTRA_SHOW_PLAYBACK_PROGRESS, true);
        clickIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent clickPI = PendingIntent.getActivity(this, 1, clickIntent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        mNotificationClickPI = clickPI;

        startForeground(SERVICE_GO_NOTE_ID, buildRunNotification());
    }

    /**
     * 组装运行统计通知：收起态一行摘要，下拉展开态为三栏卡（距离 / 速度 / 时长）。
     *
     * @return 前台服务通知
     */
    private Notification buildRunNotification() {
        long elapsedMs = mRunStartElapsedMs > 0L
                ? SystemClock.elapsedRealtime() - mRunStartElapsedMs : 0L;
        // 回放期间（含暂停/自然结束）通知里程统一读回放快照，与进度弹窗同源；
        // 未启动过回放（摇杆自由行走）时才回退到定位注入累加的 mRunDistanceM。
        double distanceM = mRunDistanceM;
        double totalM = mRunRouteTotalM;
        if (mPlayback != null) {
            RoutePlaybackController.Progress p = mPlayback.getProgress();
            if (p != null && p.fullTotalMeters > 0D) {
                totalM = p.fullTotalMeters;
                // stop() 会把本圈里程归零，自然结束按满程显示，与弹窗口径一致
                distanceM = p.state == RoutePlaybackController.PlayState.STOPPED
                        ? p.fullTotalMeters : p.fullTraveledMeters;
            }
        }
        String distanceText = formatRunDistance(distanceM);
        String remainText = totalM > 0D
                ? formatRunDistance(Math.max(0D, totalM - distanceM)) : "—";
        String speedText = String.format(Locale.CHINA, "%.1f km/h", mSpeed * 3.6D);
        String timeText = formatRunDuration(elapsedMs);
        String loopText = buildRunLoopText();

        RemoteViews bigView = new RemoteViews(getPackageName(), R.layout.notification_run);
        bigView.setTextViewText(R.id.tv_run_distance, distanceText);
        bigView.setTextViewText(R.id.tv_run_remain, remainText);
        bigView.setTextViewText(R.id.tv_run_speed, speedText);
        bigView.setTextViewText(R.id.tv_run_time, timeText);
        bigView.setTextViewText(R.id.tv_run_loop, loopText);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, SERVICE_GO_NOTE_CHANNEL_ID)
                .setChannelId(SERVICE_GO_NOTE_CHANNEL_ID)
                .setContentTitle(getResources().getString(R.string.notification_run_title))
                .setContentText(getResources().getString(R.string.notification_run_compact_fmt,
                        distanceText, remainText, speedText, timeText))
                .setSmallIcon(R.mipmap.ic_launcher)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setCustomBigContentView(bigView);
        if (mNotificationClickPI != null) {
            builder.setContentIntent(mNotificationClickPI);
        }
        return builder.build();
    }

    /** 每秒把最新读数写回通知；通知已被系统收起时也照样更新内容文本。 */
    private void updateRunNotification() {
        NotificationManager notificationManager =
                (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (notificationManager == null) {
            return;
        }
        notificationManager.notify(SERVICE_GO_NOTE_ID, buildRunNotification());
    }

    /** 距离小于 1 km 用米，超过用 km，避免数字一直变得很长。 */
    private String formatRunDistance(double meters) {
        if (meters < 1000D) {
            return String.format(Locale.CHINA, "%.0f 米", meters);
        }
        return String.format(Locale.CHINA, "%.2f km", meters / 1000D);
    }

    /** 通知栏圈数文案：仅闭环多圈时显示「第 N/共 M 圈」，单程留空。 */
    private String buildRunLoopText() {
        if (mPlayback == null || !mPlaybackActive) {
            return "";
        }
        RoutePlaybackController.Progress p = mPlayback.getProgress();
        if (p == null || p.loopCount <= 1) {
            return "";
        }
        // completedLoops 是已跑满的圈数，当前处于第 completedLoops+1 圈；跑满全程后停在最后一圈
        int current = Math.min(p.loopCount, p.completedLoops + 1);
        return getResources().getString(R.string.notification_run_loop_fmt, current, p.loopCount);
    }

    /** 时长统一为 时:分:秒。 */
    private String formatRunDuration(long elapsedMs) {
        long totalSec = elapsedMs / 1000L;
        return String.format(Locale.CHINA, "%02d:%02d:%02d",
                totalSec / 3600L, (totalSec % 3600L) / 60L, totalSec % 60L);
    }

    /**
     * 用相邻两次注入点的实际位移累加距离，保证距离与地图上的移动一致。
     *
     * @param lat 当前纬度
     * @param lng 当前经度
     */
    private void accumulateRunDistance(double lat, double lng) {
        if (mLastRunLat != 0D || mLastRunLng != 0D) {
            double delta = distanceMeters(mLastRunLat, mLastRunLng, lat, lng);
            // 手动跳点、回放归位这类瞬移不算行走距离，单帧超过 30 米直接丢弃
            if (delta > 0D && delta <= 30D) {
                mRunDistanceM += delta;
            }
        }
        mLastRunLat = lat;
        mLastRunLng = lng;
    }

    /**
     * 折线总长（米）；闭环时把末点连回首点。
     *
     * @param nodes  节点列表
     * @param closed 是否闭环
     * @return 总长度（米）
     */
    private static double routeTotalMeters(List<RouteNode> nodes, boolean closed) {
        if (nodes == null || nodes.size() < 2) {
            return 0D;
        }
        double total = 0D;
        for (int i = 1; i < nodes.size(); i++) {
            RouteNode prev = nodes.get(i - 1);
            RouteNode cur = nodes.get(i);
            if (prev != null && cur != null) {
                total += distanceMeters(prev.getLat(), prev.getLng(), cur.getLat(), cur.getLng());
            }
        }
        if (closed) {
            RouteNode first = nodes.get(0);
            RouteNode last = nodes.get(nodes.size() - 1);
            if (first != null && last != null) {
                total += distanceMeters(last.getLat(), last.getLng(), first.getLat(), first.getLng());
            }
        }
        return total;
    }

    /** 两点间球面距离（米）。 */
    private static double distanceMeters(double lat1, double lng1, double lat2, double lng2) {
        double earthRadius = 6371000D;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2D) * Math.sin(dLat / 2D)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2D) * Math.sin(dLng / 2D);
        return 2D * earthRadius * Math.atan2(Math.sqrt(a), Math.sqrt(1D - a));
    }

    private void initJoyStick() {
        mJoyStick = new JoyStick(this);
        mJoyStick.setListener(new JoyStick.JoyStickClickListener() {
            @Override
            public void onMoveInfo(double speed, double disLng, double disLat, double angle) {
                if (mPlaybackActive) {
                    return;
                }
                mSpeed = speed;
                // 根据当前的经纬度和距离，计算下一个经纬度
                // Latitude: 1 deg = 110.574 km // 纬度的每度的距离大约为 110.574km
                // Longitude: 1 deg = 111.320*cos(latitude) km  // 经度的每度的距离从0km到111km不等
                // 具体见：http://wp.mlab.tw/?p=2200
                mCurLng += disLng / (111.320 * Math.cos(Math.abs(mCurLat) * Math.PI / 180));
                mCurLat += disLat / 110.574;
                mCurBea = (float) angle;
            }

            @Override
            public void onPositionInfo(double lng, double lat, double alt) {
                if (mPlaybackActive) {
                    return;
                }
                mCurLng = lng;
                mCurLat = lat;
                mCurAlt = alt;
            }

            @Override
            public void onStartPlaybackRequested() {
                startRoutePlayback();
            }

            @Override
            public void onStopPlaybackRequested() {
                stopRoutePlayback();
            }

            @Override
            public void onPausePlaybackRequested() {
                pauseRoutePlayback();
            }

            @Override
            public void onResumePlaybackRequested() {
                resumeRoutePlayback();
            }

            @Override
            public void onNavRequested() {
                // 悬浮窗跨应用，无法直接调 Activity：广播交给 MainActivity 算路。
                // 限定包名，避免其它 App 伪造同名 action 触发算路。
                sendBroadcast(new Intent("com.xxxxy.pro.NAV_REQUEST").setPackage(getPackageName()));
            }

            @Override
            public void onSpeedModeChanged(GaitSpec gait, double speedMps) {
                mSelectedSpeedMps = speedMps;
                mSelectedGait = gait;
                mSpeedModeSelected = true;
                // 回放中切档立即生效，不打断当前行程
                if (mPlayback != null) {
                    if (gait != null) {
                        mPlayback.setGait(gait);
                    } else {
                        mPlayback.setGait(null);
                        mPlayback.setSpeedMps(speedMps);
                    }
                }
            }
        });
        // 服务启动即显示悬浮窗，跨应用常驻
        mJoyStick.show();
    }

    /**
     * 从悬浮窗发起回放：节点取 Binder 推送的点集，为空时读 SP 草稿兜底。
     * 速度只在此刻读取一次，回放中由 RoutePlaybackController 自行插值。
     */
    public void startRoutePlayback() {
        // 导航路线：一次点「开始」直接从 1 号点走，单程到终点停住，不走归位两步走
        if (mNavRouteOnceStart) {
            mNavRouteOnceStart = false;
            mArmedAtStart = false;
            if (mRouteNodes == null || mRouteNodes.isEmpty()) {
                XLog.i("ServiceGo: nav route empty, playback ignored");
                return;
            }
            double speedMps = mSelectedSpeedMps > 0.0D ? mSelectedSpeedMps : readWalkSpeedMps();
            mPlaybackActive = true;
            if (mPlayback != null) {
                int loops = 1;   // 导航路线单程，忽略闭环多圈
                mPlayback.start(mRouteNodes, speedMps, loops);
                mPlayback.setGait(mSpeedModeSelected ? mSelectedGait : readWalkGait());
                applyWaveFromSettings();
                // 不 pause：一次点开始就从 1 号点直接走
            }
            syncPlaybackState(JoyStick.PLAY_RUNNING);
            XLog.i("ServiceGo: nav playback started once");
            return;
        }
        // 已归位到 1 号点并暂停：再次点「开始」才从起点起步，不重新加载路线
        if (mArmedAtStart) {
            mArmedAtStart = false;
            if (mPlayback != null && mPlayback.getState() == RoutePlaybackController.PlayState.PAUSED) {
                mPlayback.resume();
                mPlaybackActive = true;
                syncPlaybackState(JoyStick.PLAY_RUNNING);
                XLog.i("ServiceGo: playback resumed from start point");
            }
            return;
        }
        if (mRouteNodes == null || mRouteNodes.isEmpty()) {
            if (mDraftStore != null) {
                mRouteNodes = mDraftStore.load();
                // 服务重启后从草稿恢复闭环/圈数，保证多圈回放不丢设置
                mRouteClosed = mDraftStore.loadClosed();
                mRouteLoops = mDraftStore.loadLoops();
            }
        }
        if (mRouteNodes == null || mRouteNodes.isEmpty()) {
            XLog.i("ServiceGo: no route nodes, playback ignored");
            mPlaybackActive = false;
            mArmedAtStart = false;
            syncPlaybackUi(false);
            return;
        }

        double speedMps = mSelectedSpeedMps > 0.0D ? mSelectedSpeedMps : readWalkSpeedMps();
        mPlaybackActive = true;
        if (mPlayback != null) {
            // 仅闭环且用户设置圈数>1 时走多圈，否则保持单程行为
            int loops = (mRouteClosed ? mRouteLoops : 1);
            // start 内部先 stop 清状态，再 emitFrame(0) 立即回到 1 号点
            mPlayback.start(mRouteNodes, speedMps, loops);
            // 走/跑按步推进；未选档或骑行档为连续推进
            mPlayback.setGait(mSpeedModeSelected ? mSelectedGait : readWalkGait());
            applyWaveFromSettings();
            // 归位后立即冻结，不立即走；等待再次点「开始」才起步
            mPlayback.pause();
            mArmedAtStart = true;
        }
        syncPlaybackState(JoyStick.PLAY_PAUSED);
        XLog.i("ServiceGo: route homed to start, waiting for second start");
    }

    /** 手动结束回放：坐标停在最后一帧，恢复摇杆响应。 */
    public void stopRoutePlayback() {
        if (mPlayback != null) {
            mPlayback.stop();
        }
        mArmedAtStart = false;
        mPlaybackActive = false;
        mNavRouteOnceStart = false;
        syncPlaybackUi(false);
        XLog.i("ServiceGo: route playback stopped");
    }

    /** 暂停回放：冻结里程与坐标，摇杆门禁保持，UI 切暂停态。 */
    public void pauseRoutePlayback() {
        if (mPlayback != null && mPlayback.getState() == RoutePlaybackController.PlayState.RUNNING) {
            mPlayback.pause();
        }
        mArmedAtStart = false;
        syncPlaybackState(JoyStick.PLAY_PAUSED);
        XLog.i("ServiceGo: route playback paused");
    }

    /** 续播：从冻结里程继续，UI 切回放态。 */
    public void resumeRoutePlayback() {
        if (mPlayback != null && mPlayback.getState() == RoutePlaybackController.PlayState.PAUSED) {
            mPlayback.resume();
        }
        mArmedAtStart = false;
        syncPlaybackState(JoyStick.PLAY_RUNNING);
        XLog.i("ServiceGo: route playback resumed");
    }

    /** 读取设置页步行步频+步幅构造步态，非法值回退到步行默认（100 步/分 × 0.72 米）。 */
    private GaitSpec readWalkGait() {
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(this);
        return GaitSpec.fromStrings(
                sp.getString("setting_walk_cadence", getString(R.string.setting_walk_cadence_default)),
                sp.getString("setting_walk_stride", getString(R.string.setting_walk_stride_default)),
                GaitSpec.DEFAULT_WALK_CADENCE, GaitSpec.DEFAULT_WALK_STRIDE);
    }

    /** 读取步行步态的等效速度作为回放兜底速度。 */
    private double readWalkSpeedMps() {
        return readWalkGait().getSpeedMps();
    }

    /**
     * 从设置页读取速度平滑波动参数并注入回放控制器。
     * 总开关关闭或幅度为空时传 0（=匀速）；非法值由 SpeedVariation 内部钳制，不会放开 40%/100m 边界。
     */
    private void applyWaveFromSettings() {
        if (mPlayback == null) {
            return;
        }
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(this);
        boolean enabled = sp.getBoolean("setting_speed_wave_enabled", false);
        double amplitude = 0.0D;
        double period = 200.0D;
        if (enabled) {
            try {
                amplitude = Double.parseDouble(sp.getString("setting_speed_wave_amplitude", "20"));
                period = Double.parseDouble(sp.getString("setting_speed_wave_period", "200"));
            } catch (Exception e) {
                amplitude = 0.0D;
                period = 200.0D;
            }
        }
        mPlayback.setWaveVariation(amplitude, period);
    }

    /** 深拷贝点集，避免主线程列表变更影响回放。 */
    private static List<RouteNode> copyNodes(List<RouteNode> source) {
        List<RouteNode> copy = new ArrayList<>();
        if (source == null) {
            return copy;
        }
        for (RouteNode node : source) {
            if (node == null) {
                continue;
            }
            copy.add(new RouteNode(node.getId(), node.getName(), node.getOrder(),
                    node.getLat(), node.getLng(), node.getAlt()));
        }
        return copy;
    }

    private void initGoLocation() {
        // 创建 HandlerThread 实例，第一个参数是线程的名字
        mLocHandlerThread = new HandlerThread(SERVICE_GO_HANDLER_NAME, Process.THREAD_PRIORITY_FOREGROUND);
        // 启动 HandlerThread 线程
        mLocHandlerThread.start();
        // Handler 对象与 HandlerThread 的 Looper 对象的绑定
        mLocHandler = new Handler(mLocHandlerThread.getLooper()) {
            // 这里的Handler对象可以看作是绑定在HandlerThread子线程中，所以handlerMessage里的操作是在子线程中运行的
            @Override
            public void handleMessage(@NonNull Message msg) {
                // 退出后不再进入新的 sleep，配合 onDestroy 的 interrupt 及时中断
                if (isStop) {
                    return;
                }
                try {
                    Thread.sleep(mIntervalMs);

                    if (!isStop) {
                        // 每帧注入前累计一次位移，供通知栏距离统计使用
                        accumulateRunDistance(mCurLat, mCurLng);
                        setLocationNetwork();
                        setLocationGPS();

                        sendEmptyMessage(HANDLER_MSG_ID);
                    }
                } catch (InterruptedException e) {
                    XLog.e("SERVICEGO: ERROR - handleMessage");
                    Thread.currentThread().interrupt();
                }
            }
        };

        mLocHandler.sendEmptyMessage(HANDLER_MSG_ID);
    }

    private void removeTestProviderGPS() {
        try {
            if (mLocManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                mLocManager.setTestProviderEnabled(LocationManager.GPS_PROVIDER, false);
                mLocManager.removeTestProvider(LocationManager.GPS_PROVIDER);
            }
        } catch (Exception e) {
            XLog.e("SERVICEGO: ERROR - removeTestProviderGPS");
        }
    }

    // 注意下面临时添加 @SuppressLint("wrongconstant") 以处理 addTestProvider 参数值的 lint 错误
    @SuppressLint("wrongconstant")
    private void addTestProviderGPS() {
        try {
            // 注意，由于 android api 问题，下面的参数会提示错误(以下参数是通过相关API获取的真实GPS参数，不是随便写的)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                mLocManager.addTestProvider(LocationManager.GPS_PROVIDER, false, true, false,
                        false, true, true, true, ProviderProperties.POWER_USAGE_HIGH, ProviderProperties.ACCURACY_FINE);
            } else {
                mLocManager.addTestProvider(LocationManager.GPS_PROVIDER, false, true, false,
                        false, true, true, true, Criteria.POWER_HIGH, Criteria.ACCURACY_FINE);
            }
            if (!mLocManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                mLocManager.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true);
            }
        } catch (Exception e) {
            XLog.e("SERVICEGO: ERROR - addTestProviderGPS");
        }
    }

    private void setLocationGPS() {
        try {
            // 尽可能模拟真实的 GPS 数据
            Location loc = new Location(LocationManager.GPS_PROVIDER);
            loc.setAccuracy(mAccuracyMeters);           // 设定此位置的估计水平精度，以米为单位（P1 R-02 注入）
            loc.setAltitude(mCurAlt);                     // 设置高度，在 WGS 84 参考坐标系中的米
            loc.setBearing(mFixedBearing != null ? mFixedBearing : mCurBea);   // 方向（度）：固定值优先，auto 跟随摇杆
            loc.setLatitude(mCurLat);                   // 纬度（度）
            loc.setLongitude(mCurLng);                  // 经度（度）
            loc.setTime(System.currentTimeMillis());    // 本地时间
            loc.setSpeed((float) mSpeed);
            loc.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                loc.setVerticalAccuracyMeters(mGpsVerticalAccuracy);   // 垂直精度（米）
                loc.setSpeedAccuracyMetersPerSecond(mSpeedAccuracy);   // 速度精度因子（米/秒）
            }
            Bundle bundle = new Bundle();
            bundle.putInt("satellites", nextSatellites());             // 卫星数量：设置范围内随机
            loc.setExtras(bundle);

            mLocManager.setTestProviderLocation(LocationManager.GPS_PROVIDER, loc);
        } catch (Exception e) {
            XLog.e("SERVICEGO: ERROR - setLocationGPS");
        }
    }

    private void removeTestProviderNetwork() {
        try {
            if (mLocManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                mLocManager.setTestProviderEnabled(LocationManager.NETWORK_PROVIDER, false);
                mLocManager.removeTestProvider(LocationManager.NETWORK_PROVIDER);
            }
        } catch (Exception e) {
            XLog.e("SERVICEGO: ERROR - removeTestProviderNetwork");
        }
    }

    // 注意下面临时添加 @SuppressLint("wrongconstant") 以处理 addTestProvider 参数值的 lint 错误
    @SuppressLint("wrongconstant")
    private void addTestProviderNetwork() {
        try {
            // 注意，由于 android api 问题，下面的参数会提示错误(以下参数是通过相关API获取的真实NETWORK参数，不是随便写的)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                mLocManager.addTestProvider(LocationManager.NETWORK_PROVIDER, true, false,
                        true, true, true, true,
                        true, ProviderProperties.POWER_USAGE_LOW, ProviderProperties.ACCURACY_COARSE);
            } else {
                mLocManager.addTestProvider(LocationManager.NETWORK_PROVIDER, true, false,
                        true, true, true, true,
                        true, Criteria.POWER_LOW, Criteria.ACCURACY_COARSE);
            }
            if (!mLocManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                mLocManager.setTestProviderEnabled(LocationManager.NETWORK_PROVIDER, true);
            }
        } catch (SecurityException e) {
            XLog.e("SERVICEGO: ERROR - addTestProviderNetwork");
        }
    }

    private void setLocationNetwork() {
        try {
            // 尽可能模拟真实的 NETWORK 数据
            Location loc = new Location(LocationManager.NETWORK_PROVIDER);
            loc.setAccuracy(mNetworkAccuracy);          // 网络定位精度（米）：独立设置，不再与 GPS 共用
            loc.setAltitude(mCurAlt);                     // 设置高度，在 WGS 84 参考坐标系中的米
            loc.setBearing(mFixedBearing != null ? mFixedBearing : mCurBea);   // 方向（度）：固定值优先，auto 跟随摇杆
            loc.setLatitude(mCurLat);                   // 纬度（度）
            loc.setLongitude(mCurLng);                  // 经度（度）
            loc.setTime(System.currentTimeMillis());    // 本地时间
            loc.setSpeed((float) mSpeed);
            loc.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                loc.setSpeedAccuracyMetersPerSecond(mSpeedAccuracy);   // 速度精度因子（米/秒）
            }

            mLocManager.setTestProviderLocation(LocationManager.NETWORK_PROVIDER, loc);
        } catch (Exception e) {
            XLog.e("SERVICEGO: ERROR - setLocationNetwork");
        }
    }

    public class ServiceGoBinder extends Binder {
        public void setPosition(double lng, double lat, double alt) {
            mLocHandler.removeMessages(HANDLER_MSG_ID);
            mCurLng = lng;
            mCurLat = lat;
            mCurAlt = alt;
            mLocHandler.sendEmptyMessage(HANDLER_MSG_ID);
            mJoyStick.setCurrentPosition(mCurLng, mCurLat, mCurAlt);
        }

        /** 由位置页推送当前画布点集（WGS84），深拷贝保存供悬浮窗发起回放。 */
        public void setRoute(List<RouteNode> nodes) {
            setRoute(nodes, false, 1);
        }

        /** 推送点集 + 闭环/圈数，闭环且圈数>1 时回放走满多圈。 */
        public void setRoute(List<RouteNode> nodes, boolean closed, int loops) {
            // 路线被替换（手动画点覆盖 / 导航灌入）时清掉旧的导航「一次就走」标志。
            // 注意顺序：导航路径是本方法先清、MainActivity 随后才 setNavRouteOnceStart(true)，
            // 故不会误清新置位的标志；暂停/续播不再清该标志（否则 RUNNING 态算路会被误清）。
            mNavRouteOnceStart = false;
            mRouteNodes = copyNodes(nodes);
            mRouteClosed = closed;
            mRouteLoops = Math.max(1, Math.min(99, loops));
            mRunRouteTotalM = routeTotalMeters(mRouteNodes, mRouteClosed) * mRouteLoops;
            XLog.i("ServiceGo: setRoute nodes=" + mRouteNodes.size()
                    + ", closed=" + closed + ", loops=" + mRouteLoops);
        }

        /** 开始线路回放：开启摇杆门禁后交给独立 tick 线程插值。 */
        public void startPlayback(List<RouteNode> nodes, double speedMps) {
            mPlaybackActive = true;
            if (mPlayback != null) {
                mPlayback.start(nodes, speedMps);
                applyWaveFromSettings();
            }
            syncPlaybackUi(true);
        }

        /** 暂停回放：坐标冻结，摇杆门禁保持开启；同步悬浮窗三态，保证开始/续播按钮可用。 */
        public void pausePlayback() {
            if (mPlayback != null) {
                mPlayback.pause();
            }
            mArmedAtStart = false;
            syncPlaybackState(JoyStick.PLAY_PAUSED);
        }

        /** 继续回放：从暂停点继续推进；同步悬浮窗三态回到回放态。 */
        public void resumePlayback() {
            if (mPlayback != null) {
                mPlayback.resume();
            }
            mArmedAtStart = false;
            syncPlaybackState(JoyStick.PLAY_RUNNING);
        }

        /** 回放进度快照（跨圈全程里程 + 圈数 + 状态）；未在回放时 state=STOPPED。 */
        public RoutePlaybackController.Progress getPlaybackProgress() {
            return mPlayback != null ? mPlayback.getProgress() : null;
        }

        /** 跳转到全程指定里程（米）：暂停态也能跳，跳后保持暂停；未在回放时忽略。 */
        public boolean seekPlayback(double fullMeters) {
            return mPlayback != null && mPlayback.seekTo(fullMeters);
        }

        /** 停止回放：停 tick 并恢复摇杆响应，坐标停在最后一帧。 */
        public void stopPlayback() {
            if (mPlayback != null) {
                mPlayback.stop();
            }
            mArmedAtStart = false;
            mNavRouteOnceStart = false;
            mPlaybackActive = false;
            syncPlaybackUi(false);
        }

        /** 返回服务当前模拟位置（WGS84），顺序为 {lng, lat}，供导航算路取起点。 */
        public double[] getCurrentPositionWgs84() {
            return new double[]{mCurLng, mCurLat};
        }

        /** 置位/清除导航路线「一次就走」标记，由 MainActivity 算路成功后调用。 */
        public void setNavRouteOnceStart(boolean enable) {
            mNavRouteOnceStart = enable;
        }

        /** 回放中返回线路当前朝向（度），否则 null。供地图箭头自动走线时跟随线路方向。 */
        public Float getPlaybackBearing() {
            return mPlaybackActive ? Float.valueOf(mCurBea) : null;
        }
    }
}
