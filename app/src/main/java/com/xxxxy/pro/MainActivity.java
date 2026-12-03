package com.xxxxy.pro;

import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Point;
import android.database.sqlite.SQLiteDatabase;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.SimpleAdapter;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBarDrawerToggle;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SearchView;
import androidx.appcompat.widget.Toolbar;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.preference.PreferenceManager;

import com.baidu.location.BDAbstractLocationListener;
import com.baidu.location.BDLocation;
import com.baidu.location.LocationClient;
import com.baidu.location.LocationClientOption;
import com.baidu.mapapi.SDKInitializer;
import com.baidu.mapapi.map.BaiduMap;
import com.baidu.mapapi.map.BitmapDescriptor;
import com.baidu.mapapi.map.BitmapDescriptorFactory;
import com.baidu.mapapi.map.CustomMapStyleCallBack;
import com.baidu.mapapi.map.InfoWindow;
import com.baidu.mapapi.map.MapPoi;
import com.baidu.mapapi.map.MapStatus;
import com.baidu.mapapi.map.MapStatusUpdate;
import com.baidu.mapapi.map.MapCustomStyleOptions;
import com.baidu.mapapi.map.MapStatusUpdateFactory;
import com.baidu.mapapi.map.MapView;
import com.baidu.mapapi.map.MarkerOptions;
import com.baidu.mapapi.map.MyLocationConfiguration;
import com.baidu.mapapi.map.MyLocationData;
import com.baidu.mapapi.map.Overlay;
import com.baidu.mapapi.map.Projection;
import com.baidu.mapapi.map.UiSettings;
import com.baidu.mapapi.model.LatLng;
import com.baidu.mapapi.model.LatLngBounds;
import com.baidu.mapapi.search.core.SearchResult;
import com.baidu.mapapi.search.geocode.GeoCodeResult;
import com.baidu.mapapi.search.geocode.GeoCoder;
import com.baidu.mapapi.search.geocode.OnGetGeoCoderResultListener;
import com.baidu.mapapi.search.geocode.ReverseGeoCodeOption;
import com.baidu.mapapi.search.geocode.ReverseGeoCodeResult;
import com.baidu.mapapi.search.sug.SuggestionResult;
import com.baidu.mapapi.search.sug.SuggestionSearch;
import com.baidu.mapapi.search.sug.SuggestionSearchOption;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.navigation.NavigationView;
import com.google.android.material.snackbar.Snackbar;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.xxxxy.service.ServiceGo;
import com.xxxxy.database.DataBaseHistoryLocation;
import com.xxxxy.database.DataBaseHistorySearch;
import com.xxxxy.utils.ShareUtils;
import com.xxxxy.utils.GoUtils;
import com.xxxxy.utils.MapUtils;
// ==== 深色化改造新增引用（原有 import 一行未删） ====
import com.xxxxy.pro.widget.BottomNavView;
import com.xxxxy.pro.widget.NavConstants;
// ==== 多点路线改造新增引用（既有百度相关 import 一行未动） ====
import com.xxxxy.pro.model.RouteLine;
import com.xxxxy.pro.model.RouteNode;
import com.xxxxy.pro.util.DiagnosticState;
import com.xxxxy.pro.util.RouteDraftStore;
import com.xxxxy.pro.util.RouteFileCodec;
import com.xxxxy.pro.util.RouteMapOverlay;
import com.xxxxy.pro.util.RoutePlanner;
import com.xxxxy.pro.util.RouteStore;
import com.xxxxy.pro.util.WalkRouteFetcher;
import com.xxxxy.pro.widget.RouteFavoritesDialog;

import com.elvishew.xlog.XLog;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Response;
import okhttp3.ResponseBody;

public class MainActivity extends BaseActivity implements SensorEventListener {
    /* 对外 */
    public static final String LAT_MSG_ID = "LAT_VALUE";
    public static final String LNG_MSG_ID = "LNG_VALUE";
    public static final String ALT_MSG_ID = "ALT_VALUE";

    public static final String POI_NAME = "POI_NAME";
    public static final String POI_ADDRESS = "POI_ADDRESS";
    public static final String POI_LONGITUDE = "POI_LONGITUDE";
    public static final String POI_LATITUDE = "POI_LATITUDE";

    // 画模式：相邻采样点与闭环首尾的距离阈值（米），小于 3 米忽略
    private static final double DRAW_MIN_METERS = 3.0D;
    private static final double CLOSE_LOOP_MAX_METERS = 10.0D;
    // 悬浮窗「导航」按钮通过广播请求算路（悬浮窗跨应用，无法直接调 Activity 方法）
    private static final String ACTION_NAV_REQUEST = "com.xxxxy.pro.NAV_REQUEST";

    // 百度地图个性化样式 ID（夜间底图）：默认值，实际值从设置页读取，可随时更换
    private static final String NIGHT_MAP_STYLE_ID_DEFAULT = "fd0bb059fe89a45c8711c1e20c3e5f08";
    private static final String KEY_NIGHT_STYLE_ID = "setting_night_style_id";
    private static final String KEY_NIGHT_STYLE_FILE = "setting_night_style_file";
    private String mAppliedNightStyleId = null;   // 当前已应用的样式 ID，用于检测更换
    private String mAppliedNightStyleFile = null; // 当前已应用的本地样式文件路径，用于检测更换

    private OkHttpClient mOkHttpClient;
    private SharedPreferences sharedPreferences;

    /*============================== 主界面地图 相关 ==============================*/
    /************** 地图 *****************/
    public final static BitmapDescriptor mMapIndicator = BitmapDescriptorFactory.fromResource(R.drawable.icon_gcoding);
    public static String mCurrentCity = null;

    /**
     * 返回 Sug 检索可用的城市名。百度 SDK 要求 city 非 null，定位未就绪时回退到“全国”。
     *
     * @return 非 null 且非空白的城市名
     */
    private static String getSuggestionCity() {
        return (mCurrentCity == null || mCurrentCity.trim().isEmpty()) ? "全国" : mCurrentCity;
    }

    private MapView mMapView;
    private static BaiduMap mBaiduMap = null;
    private static LatLng mMarkLatLngMap = new LatLng(36.547743718042415, 117.07018449827267); // 当前标记的地图点
    // 当前针脚覆盖物：与 mBaiduMap/mMarkLatLngMap 同为静态，供静态 showLocation() 同步状态
    private static Overlay mMarkOverlay = null;
    // 静态 showLocation() 需要触发实例方法 refreshRouteOverlay() 重绘路线；onCreate 置位、onDestroy 清空
    private static MainActivity sActiveInstance = null;
    private static String mMarkName = null;
    private GeoCoder mGeoCoder;
    private SensorManager mSensorManager;
    private Sensor mSensorAccelerometer;
    private Sensor mSensorMagnetic;
    private float[] mAccValues = new float[3];//加速度传感器数据
    private float[] mMagValues = new float[3];//地磁传感器数据
    private final float[] mR = new float[9];//旋转矩阵，用来保存磁场和加速度的数据
    private final float[] mDirectionValues = new float[3];//模拟方向传感器的数据（原始数据为弧度）
    /************** 定位 *****************/
    private LocationClient mLocClient = null;
    private double mCurrentLat = 0.0;       // 当前位置的百度纬度
    private double mCurrentLon = 0.0;       // 当前位置的百度经度
    private float mCurrentDirection = 0.0f;
    private boolean isFirstLoc = true; // 是否首次定位
    private boolean isMockServStart = false;
    private ServiceGo.ServiceGoBinder mServiceBinder;
    private ServiceConnection mConnection;
    /** 点通知请求弹回放进度框：binder 可能尚未连接，先记标志，连上后再弹。 */
    private boolean mPendingShowPlaybackProgress = false;
    /*==== 回放进度弹窗轮询：只读 binder 状态刷新 UI，绝不改服务状态/导航标志 ====*/
    private static final long PLAYBACK_PROGRESS_POLL_MS = 700L;
    /** STOPPED 只做视觉处理；不改 strings.xml，与弹窗内既有中文硬编码风格一致。 */
    private static final String PLAYBACK_STATE_FINISHED_TEXT = "已完成";
    private Handler mPlaybackProgressHandler = null;          // 主线程 Handler，懒加载
    private AlertDialog mPlaybackProgressDialog = null;       // 弹窗引用，dismiss 时释放
    private Runnable mPlaybackProgressPoll = null;            // 当前轮询任务，便于 removeCallbacks
    private FloatingActionButton mButtonStart;
    /*============================== 搜索导航（只增不删） ==============================*/
    private LatLng mNavDestination = null;          // 导航目的地（BD09），单击标点/搜索选中/长按「导航到这」时设置，结束模拟不清
    private LatLng mInfoWindowLatLng = null;        // 当前信息窗对应的长按点（BD09），避免单击改点后导航到错误位置
    private WalkRouteFetcher mWalkRouteFetcher;     // 步行算路封装，onDestroy 必须 destroy
    private boolean mNavRouteOncePending = false;   // 服务尚未绑定时暂存「一次就走」标志
    private final BroadcastReceiver mNavRequestReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent != null && ACTION_NAV_REQUEST.equals(intent.getAction())) {
                requestWalkRoute();
            }
        }
    };
    /*============================== 深色化改造：新增 UI 绑定（只增不删） ==============================*/
    /*============================== 多点路线：编排 / 渲染 / 草稿 / 收藏（只增不删） ==============================*/
    private RoutePlanner mPlanner;
    private RouteMapOverlay mRouteOverlay;
    private RouteDraftStore mDraftStore;
    private RouteStore mRouteStore;
    /*============================== 收藏线路 GPX/KML 导入导出（只增不删） ==============================*/
    private RouteFavoritesDialog mRouteFavoritesDialog;
    private List<RouteLine> mPendingExportLines;
    private boolean mPendingExportGpx = true;

    // 系统文件选择器：系统临时授权 URI 读写，不需要存储权限
    private final ActivityResultLauncher<String[]> mRouteImportLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    importRouteFile(uri);
                }
            });
    private final ActivityResultLauncher<String> mRouteExportLauncher = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/octet-stream"), uri -> {
                if (uri != null) {
                    exportRouteFile(uri);
                }
            });

    private final RouteFavoritesDialog.Callback mRouteFavCallback = new RouteFavoritesDialog.Callback() {
        @Override
        public void onPick(RouteLine line) {
            applyLoadedRoute(line);
        }

        @Override
        public void onImport() {
            mRouteImportLauncher.launch(new String[]{"*/*"});
        }

        @Override
        public void onExportAll() {
            showExportFormatDialog(mRouteStore == null ? null : mRouteStore.listAll());
        }

        @Override
        public void onExport(RouteLine line) {
            List<RouteLine> one = new ArrayList<>();
            one.add(line);
            showExportFormatDialog(one);
        }
    };
    private TextView mRouteInfoText;
    private TextView mRouteDistanceText;
    private TextView mRouteUndoBtn;
    private TextView mRouteClearBtn;
    private TextView mRouteFavoriteBtn;
    private TextView mRouteNavBtn;
    /*============================== 点/画模式 + 闭环（只增不删） ==============================*/
    // false=点模式（默认，行为零改动）；true=画模式（沿手指轨迹采样落点）
    private boolean mDrawMode = false;
    private boolean mDrawing = false;             // 一次连续落笔中
    private long mLastDrawSampleMs = 0L;          // 采样节流，避免高密度 MOVE 事件
    private View mRouteLoopsRow;
    private EditText mRouteLoopsEdit;
    private TextView mRouteClosedHint;
    /*============================== 历史记录 相关 ==============================*/
    private SQLiteDatabase mLocationHistoryDB;
    private SQLiteDatabase mSearchHistoryDB;
    /*============================== SearchView 相关 ==============================*/
    private SearchView searchView;
    private ListView mSearchList;
    private LinearLayout mSearchLayout;
    private ListView mSearchHistoryList;
    private LinearLayout mHistoryLayout;
    private MenuItem searchItem;
    private SuggestionSearch mSuggestionSearch;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        sActiveInstance = this;

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        // 顶部只留汉堡 + 搜索栏：隐藏「影梭」标题
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayShowTitleEnabled(false);
        }
        toolbar.setTitle("");

        DrawerLayout drawer = findViewById(R.id.drawer_layout);
        ActionBarDrawerToggle toggle = new ActionBarDrawerToggle(
                this, drawer, toolbar, R.string.nav_drawer_open, R.string.nav_drawer_close);
        drawer.addDrawerListener(toggle);
        toggle.syncState();

        XLog.i("MainActivity: onCreate");

        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(this);
        mOkHttpClient = new OkHttpClient();

        initNavigationView();

        initMap();

        initMapLocation();

        initMapButton();

        initGoBtn();

        mConnection = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder service) {
                mServiceBinder = (ServiceGo.ServiceGoBinder)service;
                // 补推当前画布点集，覆盖“先布点后启动服务”的顺序
                if (mPlanner != null) {
                    mServiceBinder.setRoute(mPlanner.copyNodes(), mPlanner.isClosed(), mPlanner.getLoopCount());
                }
                // 导航算路发起时服务尚未绑定：此处补发「一次就走」标志。
                // 必须带 isMockServStart 守卫：仅当导航确实拉起了模拟才补发，
                // 避免陈旧的 pending 标志污染后续普通「开始模拟」的两步走。
                if (mNavRouteOncePending && isMockServStart) {
                    mServiceBinder.setNavRouteOnceStart(true);
                    mNavRouteOncePending = false;
                }
                // 点通知时 binder 可能尚未连上，连上后补弹回放进度框
                tryShowPlaybackProgress();
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
                // 留给自检页：系统只通知「断了」，不提供具体原因，记时间即可，不自造原因
                DiagnosticState.recordServiceDisconnect(
                        new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
                                .format(new java.util.Date()) + " 服务意外断开");
                // 服务进程意外断开时清除引用，防止陈旧 Binder 接收导航标志后静默失效
                mServiceBinder = null;
                // 服务断开后没人消费待补发的「一次就走」标志：必须清掉，避免下次普通模拟误补发
                mNavRouteOncePending = false;
                // 服务已断开：同步模拟状态并复位首页按钮，避免后续传送分支用到空 binder 或状态错乱
                isMockServStart = false;
                if (mButtonStart != null) {
                    mButtonStart.setImageResource(R.drawable.ic_position);
                }
            }
        };

        initStoreHistory();

        initSearchView();

        // ==== 深色化改造：仅新增 UI 绑定，地图/定位/密钥读取逻辑一行未改 ====
        initNightChip();
        initInfoCard();
        initTopSearchBar();
        initRoutePlanner();
        initDrawMode();

        // 悬浮窗导航请求广播：onCreate 注册 / onDestroy 反注册，严格配对
        registerReceiver(mNavRequestReceiver, new IntentFilter(ACTION_NAV_REQUEST));

        // 通知点击进来（冷启动场景）：识别「弹进度」标记
        handleNotificationIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        // singleInstance：服务运行时点通知走这里，识别「弹进度」标记
        handleNotificationIntent(intent);
    }

    /** 识别通知点击带来的「弹回放进度框」标记；binder 未就绪时先记标志，等连上再弹。 */
    private void handleNotificationIntent(Intent intent) {
        if (intent == null || !intent.getBooleanExtra(ServiceGo.EXTRA_SHOW_PLAYBACK_PROGRESS, false)) {
            return;
        }
        mPendingShowPlaybackProgress = true;
        tryShowPlaybackProgress();
    }

    /** binder 就绪且未回放结束（state!=STOPPED）时弹进度框；否则清标志/提示。 */
    private void tryShowPlaybackProgress() {
        if (!mPendingShowPlaybackProgress || isFinishing() || isDestroyed()) {
            return;
        }
        if (mServiceBinder == null) {
            return; // 等 onServiceConnected 再试
        }
        com.xxxxy.service.RoutePlaybackController.Progress progress =
                mServiceBinder.getPlaybackProgress();
        if (progress == null
                || progress.state == com.xxxxy.service.RoutePlaybackController.PlayState.STOPPED
                || progress.fullTotalMeters <= 0.0D) {
            mPendingShowPlaybackProgress = false;
            GoUtils.DisplayToast(this, getString(R.string.playback_progress_not_running));
            return;
        }
        mPendingShowPlaybackProgress = false;
        showPlaybackProgressDialog(mServiceBinder);
    }

    /** 回放进度弹窗：全程里程 SeekBar + 进度文字；拖动调 seekPlayback，跳后保持暂停。 */
    private void showPlaybackProgressDialog(final ServiceGo.ServiceGoBinder binder) {
        if (mPlaybackProgressDialog != null && mPlaybackProgressDialog.isShowing()) {
            return; // 已有一个进度弹窗在显示，避免重复打开
        }
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_playback_progress, null);
        final TextView detail = view.findViewById(R.id.tv_playback_progress_detail);
        SeekBar seek = view.findViewById(R.id.seek_playback_progress);
        if (detail == null || seek == null) {
            return;
        }
        final TextView runUnit = view.findViewById(R.id.tv_pb_run_unit);
        final TextView totalNum = view.findViewById(R.id.tv_pb_total);
        final TextView totalUnit = view.findViewById(R.id.tv_pb_total_unit);
        final TextView loopChip = view.findViewById(R.id.tv_pb_loop);
        final TextView stateChip = view.findViewById(R.id.tv_pb_state);

        final com.xxxxy.service.RoutePlaybackController.Progress initial = binder.getPlaybackProgress();
        if (initial == null || initial.fullTotalMeters <= 0.0D) {
            GoUtils.DisplayToast(this, getString(R.string.playback_progress_not_running));
            return;
        }
        final int max = (int) Math.ceil(initial.fullTotalMeters);
        seek.setMax(max);
        final int[] currentFull = {(int) Math.round(initial.fullTraveledMeters)};
        seek.setProgress(currentFull[0]);

        final double total = initial.totalMeters;
        final int loops = initial.loopCount;
        final boolean useKm = initial.fullTotalMeters >= 1000.0D;
        // 拖动标记：拖动中轮询只刷新状态胶囊，不覆盖里程文字与 SeekBar 进度
        final boolean[] isDragging = {false};
        // 展示状态：由轮询/拖动主动更新；STOPPED 表示自然结束，只做视觉处理
        final com.xxxxy.service.RoutePlaybackController.PlayState[] displayState = {initial.state};

        // 文案更新：只读 displayState + currentFull，不再每次反查 binder
        final Runnable updateDetail = () -> {
            double full = currentFull[0];
            int completed = total > 0.0D ? Math.min(loops - 1, (int) (full / total)) : 0;
            int currentLoop = Math.min(loops, completed + 1);
            com.xxxxy.service.RoutePlaybackController.PlayState st = displayState[0];
            boolean finished = st == com.xxxxy.service.RoutePlaybackController.PlayState.STOPPED;
            boolean running = st == com.xxxxy.service.RoutePlaybackController.PlayState.RUNNING;
            String stateText = finished
                    ? PLAYBACK_STATE_FINISHED_TEXT
                    : getString(running ? R.string.playback_state_running : R.string.playback_state_paused);
            // 大字：已跑（32sp）/ 总里程（22sp），单位与圈数胶囊走小字
            detail.setText(useKm
                    ? String.format(java.util.Locale.CHINA, "%.2f", full / 1000.0D)
                    : String.format(java.util.Locale.CHINA, "%.0f", full));
            if (runUnit != null) {
                runUnit.setText(useKm ? R.string.playback_run_unit_km : R.string.playback_run_unit_m);
            }
            if (totalNum != null) {
                totalNum.setText(useKm
                        ? String.format(java.util.Locale.CHINA, "%.2f", initial.fullTotalMeters / 1000.0D)
                        : String.format(java.util.Locale.CHINA, "%.0f", initial.fullTotalMeters));
            }
            if (totalUnit != null) {
                totalUnit.setText(useKm ? R.string.playback_total_unit_km : R.string.playback_total_unit_m);
            }
            if (loopChip != null) {
                loopChip.setText(getString(R.string.playback_loop_fmt, currentLoop, loops));
            }
            if (stateChip != null) {
                stateChip.setText("● " + stateText);
                stateChip.setTextColor(getColor(running ? R.color.v2_accent : R.color.v2_text_secondary));
                stateChip.setBackgroundResource(
                        running ? R.drawable.v2_bg_chip_teal : R.drawable.v2_bg_chip_gray);
            }
        };
        updateDetail.run();

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    currentFull[0] = progress;
                    updateDetail.run();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                isDragging[0] = true;
                // 开始拖动即暂停，避免边走边跳（用户主动操作，行为照旧）
                com.xxxxy.service.RoutePlaybackController.Progress p = binder.getPlaybackProgress();
                if (p != null
                        && p.state == com.xxxxy.service.RoutePlaybackController.PlayState.RUNNING) {
                    binder.pausePlayback();
                    displayState[0] = com.xxxxy.service.RoutePlaybackController.PlayState.PAUSED;
                    updateDetail.run();
                }
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                isDragging[0] = false;
                binder.seekPlayback(currentFull[0]);
                // seekPlayback 成功后保持暂停，立即同步状态胶囊，不必等下一次轮询
                if (displayState[0] != com.xxxxy.service.RoutePlaybackController.PlayState.STOPPED) {
                    displayState[0] = com.xxxxy.service.RoutePlaybackController.PlayState.PAUSED;
                }
                seek.setEnabled(true);
                updateDetail.run();
            }
        });

        // 主线程轮询：周期只读 getPlaybackProgress，绝不调用任何会改状态的 binder 方法，
        // 也不清 mNavRouteOnceStart / mArmedAtStart（HANDOFF §4/§10 红线）。
        final Runnable poll = new Runnable() {
            @Override
            public void run() {
                if (mPlaybackProgressDialog == null || !mPlaybackProgressDialog.isShowing()) {
                    return; // 弹窗已关闭，自然停止轮询
                }
                if (binder == null) {
                    if (mPlaybackProgressHandler != null) {
                        mPlaybackProgressHandler.postDelayed(this, PLAYBACK_PROGRESS_POLL_MS);
                    }
                    return;
                }
                com.xxxxy.service.RoutePlaybackController.Progress snap = binder.getPlaybackProgress();
                if (snap != null) {
                    com.xxxxy.service.RoutePlaybackController.PlayState st = snap.state;
                    displayState[0] = st;
                    if (st == com.xxxxy.service.RoutePlaybackController.PlayState.STOPPED) {
                        // 自然结束：stop() 把 traveledMeters 归零，这里绝不显示 0，
                        // 里程固定用打开弹窗时的全程，SeekBar 置底并禁用（只做视觉处理，不碰 binder）
                        if (!isDragging[0]) {
                            currentFull[0] = (int) Math.round(initial.fullTotalMeters);
                            seek.setProgress(currentFull[0]);
                            seek.setEnabled(false);
                        }
                    } else {
                        if (!isDragging[0]) {
                            currentFull[0] = (int) Math.round(snap.fullTraveledMeters);
                            seek.setProgress(currentFull[0]);
                            seek.setEnabled(true);
                        }
                    }
                    updateDetail.run(); // 拖动中也刷新状态胶囊文字，但不覆盖里程/进度
                }
                if (mPlaybackProgressHandler != null) {
                    mPlaybackProgressHandler.postDelayed(this, PLAYBACK_PROGRESS_POLL_MS);
                }
            }
        };

        if (mPlaybackProgressHandler == null) {
            mPlaybackProgressHandler = new Handler(Looper.getMainLooper());
        }
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(view)
                .setPositiveButton(android.R.string.ok, null)
                .create();
        mPlaybackProgressDialog = dialog;
        mPlaybackProgressPoll = poll;
        dialog.setOnDismissListener(d -> clearPlaybackProgressPolling());
        dialog.show();
        mPlaybackProgressHandler.removeCallbacks(poll);
        mPlaybackProgressHandler.postDelayed(poll, PLAYBACK_PROGRESS_POLL_MS);
    }

    /** 停止回放进度弹窗轮询并释放引用；只清理 UI，不改服务状态或导航标志。 */
    private void clearPlaybackProgressPolling() {
        if (mPlaybackProgressHandler != null && mPlaybackProgressPoll != null) {
            mPlaybackProgressHandler.removeCallbacks(mPlaybackProgressPoll);
        }
        mPlaybackProgressPoll = null;
        AlertDialog dialog = mPlaybackProgressDialog;
        mPlaybackProgressDialog = null; // 先置空，避免 dismiss 回调重入
        if (dialog != null && dialog.isShowing()) {
            dialog.dismiss();
        }
    }

    /** 距离文案：≥1000m 显示 km（1 位小数），否则整数米。 */
    private static String formatRunDistance(double meters) {
        return meters >= 1000.0D
                ? String.format(java.util.Locale.CHINA, "%.2f km", meters / 1000.0D)
                : String.format(java.util.Locale.CHINA, "%.0f m", meters);
    }

    @Override
    protected void onPause() {
        XLog.i("MainActivity: onPause");
        mMapView.onPause();
        mSensorManager.unregisterListener(this);
        super.onPause();
    }

    @Override
    protected void onResume() {
        XLog.i("MainActivity: onResume");
        mMapView.onResume();
        if (mSensorManager != null) {
            if (mSensorAccelerometer != null) {
                mSensorManager.registerListener(this, mSensorAccelerometer, SensorManager.SENSOR_DELAY_UI);
            }
            if (mSensorMagnetic != null) {
                mSensorManager.registerListener(this, mSensorMagnetic, SensorManager.SENSOR_DELAY_UI);
            }
        }
        super.onResume();
        // 夜间样式 ID 可在设置页随时更换：回到地图时若 ID 变了，自动重新加载新样式
        RadioGroup typeGroup = findViewById(R.id.RadioGroupMapType);
        if (typeGroup != null && typeGroup.getCheckedRadioButtonId() == R.id.chip_map_night) {
            String currentId = getNightStyleId();
            String currentPath = sharedPreferences == null ? null : sharedPreferences.getString(KEY_NIGHT_STYLE_FILE, "");
            if (currentPath != null && currentPath.isEmpty()) {
                currentPath = null;
            }
            if (!currentId.equals(mAppliedNightStyleId)
                    || (currentPath == null ? mAppliedNightStyleFile != null : !currentPath.equals(mAppliedNightStyleFile))) {
                applyNightMapStyle(true);
            }
        }
    }

    @Override
    protected void onStop() {
        XLog.i("MainActivity: onStop");
        //取消注册传感器监听
        mSensorManager.unregisterListener(this);
        clearPlaybackProgressPolling(); // 停回放进度轮询 + 关闭弹窗，避免窗口泄漏/后台空转
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        XLog.i("MainActivity: onDestroy");

        clearPlaybackProgressPolling(); // 停回放进度轮询 + 关闭弹窗，避免后台空转/窗口泄漏

        if (isMockServStart) {
            unbindService(mConnection); // 解绑服务，服务要记得解绑，不要造成内存泄漏
            Intent serviceGoIntent = new Intent(MainActivity.this, ServiceGo.class);
            stopService(serviceGoIntent);
        }
        // 销毁时清除导航状态，避免任何残留标志影响下一次启动
        mServiceBinder = null;
        mNavRouteOncePending = false;
        sActiveInstance = null;

        if (mSensorManager != null) {
            mSensorManager.unregisterListener(this);
        }

        // 退出时销毁定位（DB/定位/地图/建议搜索均可能因初始化失败为 null，逐个判空）
        if (mLocClient != null) {
            mLocClient.stop();
        }
        // 关闭定位图层
        if (mBaiduMap != null) {
            mBaiduMap.setMyLocationEnabled(false);
        }
        if (mMapView != null) {
            mMapView.onDestroy();
        }

        //poi search destroy
        if (mSuggestionSearch != null) {
            mSuggestionSearch.destroy();
        }

        // 搜索导航资源释放：算路封装 + 广播注册严格配对
        if (mWalkRouteFetcher != null) {
            mWalkRouteFetcher.destroy();
            mWalkRouteFetcher = null;
        }
        unregisterReceiver(mNavRequestReceiver);

        //close db
        if (mLocationHistoryDB != null) {
            mLocationHistoryDB.close();
        }
        if (mSearchHistoryDB != null) {
            mSearchHistoryDB.close();
        }

        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        moveTaskToBack(false);
    }

    @Override
    public boolean onCreateOptionsMenu(final Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present.
        getMenuInflater().inflate(R.menu.menu_main, menu);
        //找到searchView
        searchItem = menu.findItem(R.id.action_search);
        // 顶部白胶囊已覆盖到原图标位，菜单图标不再单独占 48dp；代理展开仍走 expandActionView
        searchItem.setVisible(false);
        searchItem.setOnActionExpandListener(new  MenuItem.OnActionExpandListener() {
            @Override
            public boolean onMenuItemActionCollapse(MenuItem item) {
                mSearchLayout.setVisibility(View.INVISIBLE);
                mHistoryLayout.setVisibility(View.INVISIBLE);
                setSearchOverlayVisible(true);
                applySearchChrome(false);
                return true;  // Return true to collapse action view
            }
            @Override
            public boolean onMenuItemActionExpand(MenuItem item) {
                mSearchLayout.setVisibility(View.INVISIBLE);
                // 搜索展开：让出顶部胶囊 + 地图上的控件层，避免挡住 SearchView 与结果列表
                setSearchOverlayVisible(false);
                // 铺上搜索模式的白色底与紧接顶栏的结果列表
                applySearchChrome(true);
                //展示搜索历史
                List<Map<String, Object>> data = getSearchHistory();
                SimpleAdapter simAdapt = new SimpleAdapter(
                        MainActivity.this,
                        data,
                        R.layout.search_item,
                        new String[] {DataBaseHistorySearch.DB_COLUMN_KEY,
                                DataBaseHistorySearch.DB_COLUMN_DESCRIPTION,
                                DataBaseHistorySearch.DB_COLUMN_TIMESTAMP,
                                DataBaseHistorySearch.DB_COLUMN_IS_LOCATION,
                                DataBaseHistorySearch.DB_COLUMN_LONGITUDE_CUSTOM,
                                DataBaseHistorySearch.DB_COLUMN_LATITUDE_CUSTOM},
                        new int[] {R.id.search_key,
                                R.id.search_description,
                                R.id.search_timestamp,
                                R.id.search_isLoc,
                                R.id.search_longitude,
                                R.id.search_latitude});
                mSearchHistoryList.setAdapter(simAdapt);
                // 空历史也要换掉旧 adapter 并隐藏列表，避免残留已删项；按现有约定不新增空态文案
                mHistoryLayout.setVisibility(data.isEmpty() ? View.INVISIBLE : View.VISIBLE);

                return true;  // Return true to expand action view
            }
        });

        searchView = (SearchView) searchItem.getActionView();
        searchView.setIconified(false);// 设置searchView处于展开状态
        searchView.onActionViewExpanded();// 当展开无输入内容的时候，没有关闭的图标
        searchView.setIconifiedByDefault(true);//默认为true在框内，设置false则在框外
        searchView.setSubmitButtonEnabled(false);//显示提交按钮
        searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) {
                try {
                    mSuggestionSearch.requestSuggestion((new SuggestionSearchOption())
                            .keyword(query)
                            .city(getSuggestionCity())
                    );
                    //搜索历史 插表参数
                    ContentValues contentValues = new ContentValues();
                    contentValues.put(DataBaseHistorySearch.DB_COLUMN_KEY, query);
                    contentValues.put(DataBaseHistorySearch.DB_COLUMN_DESCRIPTION, "搜索关键字");
                    contentValues.put(DataBaseHistorySearch.DB_COLUMN_IS_LOCATION, DataBaseHistorySearch.DB_SEARCH_TYPE_KEY);
                    contentValues.put(DataBaseHistorySearch.DB_COLUMN_TIMESTAMP, System.currentTimeMillis() / 1000);

                    DataBaseHistorySearch.saveHistorySearch(mSearchHistoryDB, contentValues);
                    mBaiduMap.clear();
                    mMarkOverlay = null;
                    // clear 清掉了编号标记与折线，重绘路线（redraw 内部亦 clear，针脚字段同步置空）
                    refreshRouteOverlay();
                    mSearchLayout.setVisibility(View.INVISIBLE);
                } catch (Exception e) {
                    GoUtils.DisplayToast(MainActivity.this, getResources().getString(R.string.app_error_search));
                    XLog.e("suggestion request failed", e);
                }

                return true;
            }

            @Override
            public boolean onQueryTextChange(String newText) {
                //当输入框内容改变的时候回调
                //搜索历史置为不可见
                mHistoryLayout.setVisibility(View.INVISIBLE);

                if (newText != null && !newText.isEmpty()) {
                    try {
                        mSuggestionSearch.requestSuggestion((new SuggestionSearchOption())
                                .keyword(newText)
                                .city(getSuggestionCity())
                        );
                    } catch (Exception e) {
                        GoUtils.DisplayToast(MainActivity.this, getResources().getString(R.string.app_error_search));
                        XLog.e("suggestion request failed", e);
                    }
                }

                return true;
            }
        });

        // 搜索框的清除按钮(该按钮属于安卓系统图标)
        ImageView closeButton = searchView.findViewById(androidx.appcompat.R.id.search_close_btn);
        closeButton.setOnClickListener(v -> {
            EditText et = findViewById(androidx.appcompat.R.id.search_src_text);
            et.setText("");
            searchView.setQuery("", false);
            mSearchLayout.setVisibility(View.INVISIBLE);
            mHistoryLayout.setVisibility(View.VISIBLE);
        });

        return true;
    }

    @Override
    public void onSensorChanged(SensorEvent sensorEvent) {
        if(sensorEvent.sensor.getType() == Sensor.TYPE_ACCELEROMETER){
            mAccValues = sensorEvent.values;
        }
        else if(sensorEvent.sensor.getType() == Sensor.TYPE_MAGNETIC_FIELD){
            mMagValues = sensorEvent.values;
        }

        SensorManager.getRotationMatrix(mR, null, mAccValues, mMagValues);
        SensorManager.getOrientation(mR, mDirectionValues);
        mCurrentDirection = (float) Math.toDegrees(mDirectionValues[0]);    // 弧度转角度
        if (mCurrentDirection < 0) {    // 由 -180 ~ + 180 转为 0 ~ 360
            mCurrentDirection += 360;
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int i) {

    }

    /*============================== 深色化改造：新增 UI 绑定方法 ==============================*/
    /** 读取当前设置的夜间样式 ID：空值回退到内置默认。 */
    private String getNightStyleId() {
        String id = sharedPreferences == null ? null : sharedPreferences.getString(KEY_NIGHT_STYLE_ID, NIGHT_MAP_STYLE_ID_DEFAULT);
        return (id == null || id.trim().isEmpty()) ? NIGHT_MAP_STYLE_ID_DEFAULT : id.trim();
    }

    /** 应用百度个性化夜间样式：enable=true 加载并启用样式ID，false 关闭样式恢复标准底图。 */
    private void applyNightMapStyle(boolean enable) {
        if (mMapView == null) {
            return;
        }
        if (!enable) {
            // 切回标准/卫星底图时关闭个性化样式
            try {
                mMapView.setMapCustomStyleEnable(false);
            } catch (Exception e) {
                XLog.e("disable night map style failed: " + e.getMessage());
            }
            mAppliedNightStyleId = null;
            mAppliedNightStyleFile = null;
            return;
        }
        String styleId = getNightStyleId();
        mAppliedNightStyleId = styleId;
        MapCustomStyleOptions options = new MapCustomStyleOptions();
        // 本地样式文件优先：存在则用它（可覆盖所有缩放级别，避免在线样式缩小时变色）
        String localPath = sharedPreferences == null ? null : sharedPreferences.getString(KEY_NIGHT_STYLE_FILE, "");
        File localFile = (localPath == null || localPath.isEmpty()) ? null : new File(localPath);
        if (localFile != null && localFile.exists()) {
            mAppliedNightStyleFile = localPath;
            options.localCustomStylePath(localPath);
            XLog.i("night map style: use local file " + localPath);
        } else {
            mAppliedNightStyleFile = null;
            options.customStyleId(styleId);
            XLog.i("night map style: use online id " + styleId);
        }
        mMapView.setMapCustomStyle(options, new CustomMapStyleCallBack() {
            @Override
            public boolean onPreLoadLastCustomMapStyle(String s) {
                return false;
            }

            @Override
            public boolean onCustomMapStyleLoadSuccess(boolean isPreLoad, String s) {
                XLog.i("night map style loaded, source=" + (mAppliedNightStyleFile != null ? "local" : "online")
                        + ", isPreLoad=" + isPreLoad);
                return false;
            }

            @Override
            public boolean onCustomMapStyleLoadFailed(int i, String s, String s2) {
                // 样式下载失败（网络/AK 不匹配等）：提示并保留标准地图，不让用户面对黑屏
                XLog.e("night map style load failed: id=" + styleId + ", " + i + ", " + s + ", " + s2);
                GoUtils.DisplayToast(MainActivity.this, getResources().getString(R.string.map_night_tips));
                return false;
            }
        });
        mMapView.setMapCustomStyleEnable(true);
    }

    private void initNightChip() {
        // 夜间 chip 与标准/卫星同属 RadioGroupMapType，切换统一在该 RadioGroup 的
        // OnCheckedChangeListener（initMapButton）里处理，这里不再单独绑定监听，
        // 避免覆盖 RadioGroup 的互斥选中逻辑。
    }

    /**
     * 原「当前选中位置」信息卡已按需求删除（含状态徽标、经纬度输入、地址、收藏当前位置、开始模拟按钮）。
     * 开始模拟入口保留在左侧 faBtnStart，收藏入口保留在路线栏「收藏整条路线」。
     * 方法签名保留以维持 onCreate 调用链不变。
     */
    private void initInfoCard() {
        // 原卡片控件已移除，无需绑定；此处不再持有已删除的 id 引用。
    }

    private void initTopSearchBar() {
        View searchBar = findViewById(R.id.top_search_bar);
        if (searchBar != null) {
            searchBar.setOnClickListener(v -> {
                if (searchItem != null) {
                    searchItem.expandActionView();
                }
            });
        }
    }

    /**
     * 搜索模式的“底”：展开时把 Toolbar 铺成白色并把结果/历史列表贴到顶栏下面（56dp），
     * 收起时恢复成透明 Toolbar 与原来的 168dp 上边距。
     */
    private void applySearchChrome(boolean searchMode) {
        int dp = (int) getResources().getDisplayMetrics().density;
        View toolbar = findViewById(R.id.toolbar);
        if (toolbar != null) {
            toolbar.setBackgroundColor(searchMode
                    ? getResources().getColor(R.color.dark_bg)
                    : android.graphics.Color.TRANSPARENT);
        }
        int topMargin = (searchMode ? 56 : 168) * dp;
        int[] ids = {R.id.search_linear, R.id.search_history_linear};
        for (int id : ids) {
            View view = findViewById(id);
            if (view == null) {
                continue;
            }
            android.view.ViewGroup.MarginLayoutParams lp =
                    (android.view.ViewGroup.MarginLayoutParams) view.getLayoutParams();
            lp.topMargin = topMargin;
            view.setLayoutParams(lp);
        }
    }

    /**
     * 搜索展开/收起时统一切换地图上的悬浮控件：顶部一体化卡（含搜索行与点/画分段）、
     * 路线栏、开始按钮、右侧工具列容器。
     * 一起切换是为了避免 route_info_bar 变成 GONE 后锚在它上面的控件按 RelativeLayout 规则跳位。
     * 方案2 起工具列改成单个容器 v2_map_tools，只切容器：切子控件会留下空胶囊。
     */
    private void setSearchOverlayVisible(boolean visible) {
        int state = visible ? View.VISIBLE : View.GONE;
        int[] ids = {
                R.id.v2_top_card,
                R.id.route_info_bar,
                R.id.faBtnStart,
                R.id.v2_map_tools
        };
        for (int id : ids) {
            View view = findViewById(id);
            if (view != null) {
                view.setVisibility(state);
            }
        }
    }

    /*============================== 多点路线：编排闭环（只增不改既有回调） ==============================*/
    /** 初始化路线编排层、渲染层、草稿与收藏入口，并绑定信息条与三个操作按钮。 */
    private void initRoutePlanner() {
        double defaultAlt = RouteNode.DEFAULT_ALT;
        try {
            defaultAlt = Double.parseDouble(sharedPreferences.getString(
                    "setting_altitude", getString(R.string.setting_altitude_default)));
        } catch (Exception e) {
            defaultAlt = RouteNode.DEFAULT_ALT;
        }
        // parseDouble 会接受 "NaN"/"Infinity"，不能作为海拔注入
        if (Double.isNaN(defaultAlt) || Double.isInfinite(defaultAlt)) {
            defaultAlt = RouteNode.DEFAULT_ALT;
        }

        mPlanner = new RoutePlanner(defaultAlt);
        mRouteOverlay = new RouteMapOverlay(this);
        mDraftStore = new RouteDraftStore(this);
        mRouteStore = new RouteStore(this);

        mRouteInfoText = findViewById(R.id.tv_route_info);
        mRouteDistanceText = findViewById(R.id.tv_route_distance);
        mRouteUndoBtn = findViewById(R.id.btn_route_undo);
        mRouteClearBtn = findViewById(R.id.btn_route_clear);
        mRouteFavoriteBtn = findViewById(R.id.btn_route_favorite);
        mRouteNavBtn = findViewById(R.id.btn_route_nav);

        if (mRouteNavBtn != null) {
            mRouteNavBtn.setOnClickListener(v -> requestWalkRoute());
        }
        if (mRouteUndoBtn != null) {
            mRouteUndoBtn.setOnClickListener(v -> {
                if (mPlanner.undo()) {
                    refreshRouteOverlay();
                }
            });
        }
        if (mRouteClearBtn != null) {
            mRouteClearBtn.setOnClickListener(v -> {
                mPlanner.clear();
                refreshRouteOverlay();
            });
        }
        if (mRouteFavoriteBtn != null) {
            mRouteFavoriteBtn.setOnClickListener(v -> showSaveRouteDialog());
        }

        View openFavorites = findViewById(R.id.btn_route_open_favorites);
        if (openFavorites != null) {
            openFavorites.setOnClickListener(v -> openRouteFavorites());
        }

        updateRouteInfo();
    }

    /*============================== 点/画模式 + 闭环回放（新增，点模式默认零改动） ==============================*/

    /** 绑定点/画切换、圈数输入；默认点模式。 */
    private void initDrawMode() {
        RadioGroup modeGroup = findViewById(R.id.RadioGroupDrawMode);
        mRouteLoopsRow = findViewById(R.id.route_loops_row);
        mRouteLoopsEdit = findViewById(R.id.et_route_loops);
        mRouteClosedHint = findViewById(R.id.tv_route_closed_hint);

        if (modeGroup != null) {
            modeGroup.check(R.id.mode_point);
            modeGroup.setOnCheckedChangeListener((group, checkedId) ->
                    applyDrawMode(checkedId == R.id.mode_draw));
        }

        if (mRouteLoopsEdit != null) {
            mRouteLoopsEdit.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                }

                @Override
                public void afterTextChanged(Editable s) {
                    if (mPlanner == null) {
                        return;
                    }
                    int loops = 1;
                    boolean parsed = true;
                    try {
                        loops = Integer.parseInt(s.toString().trim());
                    } catch (Exception ignored) {
                        // 非法输入回退 1 圈，不做 Toast 打断输入
                        parsed = false;
                    }
                    mPlanner.setLoopCount(loops);
                    // 仅解析成功时回写钳制后的值（1~99）；删空/输入中不做回写，避免打断输入
                    if (parsed && mRouteLoopsEdit != null) {
                        String current = s.toString().trim();
                        String normalized = String.valueOf(mPlanner.getLoopCount());
                        if (!current.equals(normalized)) {
                            mRouteLoopsEdit.setText(normalized);
                            mRouteLoopsEdit.setSelection(normalized.length());
                        }
                    }
                    if (mRouteClosedHint != null && mPlanner.isClosed()) {
                        mRouteClosedHint.setText(getString(R.string.route_closed_hint, mPlanner.getLoopCount()));
                    }
                    // 圈数变化实时同步服务，悬浮窗回放立即使用
                    syncRouteToService();
                }
            });
        }
        applyDrawMode(false);
    }

    /** 切换模式：画模式锁住地图手势（位置/缩放不动），点模式恢复百度默认手势。 */
    private void applyDrawMode(boolean draw) {
        mDrawMode = draw;
        mDrawing = false;
        if (mBaiduMap == null) {
            return;
        }
        UiSettings ui = mBaiduMap.getUiSettings();
        if (ui != null) {
            // 点模式恢复系统默认全部手势，保证原有交互零回归
            ui.setAllGesturesEnabled(!draw);
            ui.setScrollGesturesEnabled(!draw);
            ui.setZoomGesturesEnabled(!draw);
            ui.setDoubleClickZoomEnabled(!draw);
            ui.setTwoTouchClickZoomEnabled(!draw);
            ui.setRotateGesturesEnabled(!draw);
            ui.setOverlookingGesturesEnabled(!draw);
        }
        if (draw) {
            GoUtils.DisplayToast(this, getString(R.string.route_draw_tips));
        }
    }

    /**
     * 画模式触摸采样：DOWN 起笔、MOVE 连续采样（按 3 米阈值去重）、UP 收笔判定闭环。
     * 触摸事件坐标相对 MapView，经投影反算为 BD09 经纬度，再交 RoutePlanner 转 WGS84 入库。
     */
    private void handleDrawTouch(MotionEvent event) {
        if (mPlanner == null || mBaiduMap == null || event == null) {
            return;
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            mDrawing = true;
            mLastDrawSampleMs = 0L;
            sampleDrawPoint(event);
        } else if (action == MotionEvent.ACTION_MOVE) {
            if (!mDrawing) {
                return;
            }
            // 轻量节流：16ms 内不做重复投影，避免高频 MOVE 拖慢主线程
            long now = System.currentTimeMillis();
            if (now - mLastDrawSampleMs < 16L) {
                return;
            }
            mLastDrawSampleMs = now;
            sampleDrawPoint(event);
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (!mDrawing) {
                return;
            }
            mDrawing = false;
            finishDraw();
        }
    }

    /** 将一次触摸位置投影为 BD09 点，按最小间距入库；新点加入会取消既有闭环标记。 */
    private void sampleDrawPoint(MotionEvent event) {
        Projection projection = mBaiduMap.getProjection();
        if (projection == null) {
            return;
        }
        LatLng bd = projection.fromScreenLocation(new Point((int) event.getX(), (int) event.getY()));
        if (bd == null) {
            return;
        }
        String name = getString(R.string.route_node_count) + " " + (mPlanner.size() + 1);
        mPlanner.addBd09PointIfFarEnough(bd.latitude, bd.longitude, name, DRAW_MIN_METERS);
    }

    /** 收笔：首尾 10 米内自动闭环，一次性刷新渲染/信息条/服务同步。 */
    private void finishDraw() {
        if (mPlanner == null) {
            return;
        }
        mPlanner.setClosed(mPlanner.isCloseLoopWithin(CLOSE_LOOP_MAX_METERS));
        refreshRouteOverlay();
        if (mPlanner.isClosed()) {
            GoUtils.DisplayToast(this, getString(R.string.route_closed_hint, mPlanner.getLoopCount()));
        }
    }

    /** 单击地图落点：BD09 经 Planner 转 WGS84 后统一刷新。 */
    private void addRoutePoint(LatLng point) {
        if (point == null || mPlanner == null) {
            return;
        }
        String name = TextUtils.isEmpty(mMarkName)
                ? getString(R.string.route_node_count) + " " + (mPlanner.size() + 1)
                : mMarkName;
        mPlanner.addBd09Point(point.latitude, point.longitude, name);
        refreshRouteOverlay();
    }

    /** 统一刷新：编号标记 + 绿色折线 + 信息条 + 服务同步。 */
    private void refreshRouteOverlay() {
        if (mPlanner == null || mRouteOverlay == null || mBaiduMap == null) {
            return;
        }
        mRouteOverlay.redraw(mBaiduMap, mPlanner.getNodes(), mPlanner.isClosed());
        // redraw() 内部会 map.clear()：针脚已被清掉，同步字段避免持有失效对象
        mMarkOverlay = null;
        updateRouteInfo();
        syncRouteToService();
    }

    /** 刷新“已添加 N 个点 | xxx m”与按钮启用态。 */
    private void updateRouteInfo() {
        int count = mPlanner == null ? 0 : mPlanner.size();
        long meters = mPlanner == null ? 0L : Math.round(mPlanner.totalMeters());
        if (mRouteInfoText != null) {
            mRouteInfoText.setText(String.valueOf(count));
        }
        if (mRouteDistanceText != null) {
            mRouteDistanceText.setText(String.valueOf(meters));
        }
        if (mRouteUndoBtn != null) {
            mRouteUndoBtn.setEnabled(count > 0);
        }
        if (mRouteClearBtn != null) {
            mRouteClearBtn.setEnabled(count > 0);
        }
        if (mRouteFavoriteBtn != null) {
            mRouteFavoriteBtn.setEnabled(count >= 2);
        }

        boolean closed = mPlanner != null && mPlanner.isClosed();
        if (mRouteLoopsRow != null) {
            mRouteLoopsRow.setVisibility(closed ? View.VISIBLE : View.GONE);
        }
        if (mRouteClosedHint != null) {
            if (closed) {
                mRouteClosedHint.setText(getString(R.string.route_closed_hint, mPlanner.getLoopCount()));
            }
            mRouteClosedHint.setVisibility(closed ? View.VISIBLE : View.GONE);
        }
    }

    /** 点集三通道同步：SP 草稿 + Binder 实时推送（服务已绑定时）。 */
    private void syncRouteToService() {
        if (mPlanner == null) {
            return;
        }
        List<RouteNode> nodes = mPlanner.copyNodes();
        if (mDraftStore != null) {
            mDraftStore.save(nodes);
            mDraftStore.saveLoopInfo(mPlanner.isClosed(), mPlanner.getLoopCount());
        }
        if (mServiceBinder != null) {
            mServiceBinder.setRoute(nodes, mPlanner.isClosed(), mPlanner.getLoopCount());
        }
    }

    /** 命名并收藏整条路线，复用 RouteStore / RouteLine。 */
    private void showSaveRouteDialog() {
        if (mPlanner == null || mPlanner.size() < 2 || mRouteStore == null) {
            GoUtils.DisplayToast(this, getString(R.string.route_too_few_points));
            return;
        }

        final EditText input = new EditText(this);
        input.setHint(R.string.route_save_name_hint);
        new AlertDialog.Builder(this)
                .setTitle(R.string.route_save_name_title)
                .setView(input)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    String name = input.getText().toString().trim();
                    if (TextUtils.isEmpty(name)) {
                        name = getString(R.string.route_title) + " " + System.currentTimeMillis();
                    }
                    RouteLine line = new RouteLine(mRouteStore.newId(), name,
                            System.currentTimeMillis(), mPlanner.copyNodes());
                    line.setClosed(mPlanner.isClosed());
                    line.setLoopCount(mPlanner.getLoopCount());
                    mRouteStore.saveOrUpdate(line);
                    GoUtils.DisplayToast(MainActivity.this, getString(R.string.route_saved_tips));
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** 位置页收藏入口：打开收藏列表，选中后直接回填本页画布。 */
    private void openRouteFavorites() {
        if (mRouteStore == null) {
            return;
        }
        mRouteFavoritesDialog = new RouteFavoritesDialog(this, mRouteStore, mRouteFavCallback);
        mRouteFavoritesDialog.show();
    }

    /** 回填收藏线路：Planner 深拷贝后走统一刷新，可交给悬浮窗回放。 */
    private void applyLoadedRoute(RouteLine line) {
        if (line == null || mPlanner == null) {
            return;
        }
        mPlanner.load(line);
        mPlanner.setClosed(line.isClosed());
        mPlanner.setLoopCount(line.getLoopCount());
        if (mRouteLoopsEdit != null) {
            mRouteLoopsEdit.setText(String.valueOf(mPlanner.getLoopCount()));
        }
        refreshRouteOverlay();
        GoUtils.DisplayToast(this, getString(R.string.route_fav_loaded));
    }

    /*============================== 收藏线路 GPX/KML 导入导出 ==============================*/

    /** 弹出格式选择，然后交给系统「保存到文件」选择器决定文件名与位置。 */
    private void showExportFormatDialog(final List<RouteLine> lines) {
        if (lines == null || lines.isEmpty()) {
            GoUtils.DisplayToast(this, getString(R.string.route_fav_empty));
            return;
        }
        mPendingExportLines = lines;
        new AlertDialog.Builder(this)
                .setTitle(R.string.route_export_format_title)
                .setItems(new CharSequence[]{
                        getString(R.string.route_fmt_gpx), getString(R.string.route_fmt_kml)
                }, (dialog, which) -> {
                    mPendingExportGpx = which == 0;
                    String name = "gogogo-routes." + (mPendingExportGpx ? "gpx" : "kml");
                    try {
                        mRouteExportLauncher.launch(name);
                    } catch (Exception e) {
                        mPendingExportLines = null;
                        GoUtils.DisplayToast(this, getString(R.string.route_export_fail));
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** 把待导出的线路写入用户选中的 URI。 */
    private void exportRouteFile(Uri uri) {
        List<RouteLine> lines = mPendingExportLines;
        mPendingExportLines = null;
        if (lines == null || lines.isEmpty()) {
            return;
        }
        try {
            String xml = mPendingExportGpx
                    ? RouteFileCodec.encodeGpx(lines)
                    : RouteFileCodec.encodeKml(lines);
            OutputStream os = getContentResolver().openOutputStream(uri, "w");
            if (os == null) {
                throw new IOException("Cannot open output stream");
            }
            try (OutputStream out = os) {
                out.write(xml.getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
            GoUtils.DisplayToast(this, getString(R.string.route_export_success, lines.size()));
        } catch (Exception e) {
            XLog.e("route export failed: " + e.getMessage());
            GoUtils.DisplayToast(this, getString(R.string.route_export_fail));
        }
    }

    /** 读取用户选中的 GPX/KML，解码后作为新收藏写入；内部坐标已是 WGS84，不做换算。 */
    private void importRouteFile(Uri uri) {
        try {
            InputStream is = getContentResolver().openInputStream(uri);
            if (is == null) {
                throw new IOException("Cannot open input stream");
            }
            String xml;
            try (InputStream in = is; ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    bos.write(buffer, 0, read);
                }
                xml = new String(bos.toByteArray(), StandardCharsets.UTF_8);
            }

            List<RouteLine> imported = RouteFileCodec.decode(xml);
            if (imported.isEmpty()) {
                GoUtils.DisplayToast(this, getString(R.string.route_import_empty));
                return;
            }
            long now = System.currentTimeMillis();
            int count = 0;
            for (RouteLine line : imported) {
                // 每次导入都生成新 id，避免覆盖已有收藏
                line.setId(mRouteStore.newId());
                line.setUpdatedAt(now + count);
                mRouteStore.saveOrUpdate(line);
                count++;
            }
            GoUtils.DisplayToast(this, getString(R.string.route_import_success, count));
            if (mRouteFavoritesDialog != null && mRouteFavoritesDialog.isShowing()) {
                mRouteFavoritesDialog.refresh();
            }
        } catch (Exception e) {
            XLog.e("route import failed: " + e.getMessage());
            GoUtils.DisplayToast(this, getString(R.string.route_import_fail));
        }
    }

    /*============================== 侧边栏 相关 ==============================*/
    private void initNavigationView() {
        int[] rows = {
                R.id.drawer_history, R.id.drawer_diagnostic, R.id.drawer_settings,
                R.id.drawer_dev, R.id.drawer_feedback, R.id.drawer_contact
        };
        for (int id : rows) {
            View row = findViewById(id);
            if (row != null) {
                row.setOnClickListener(this::onDrawerItemClick);
            }
        }
        TextView app_version = findViewById(R.id.app_version);
        if (app_version != null) {
            app_version.setText(GoUtils.getVersionName(this));
        }
    }

    /** 自绘侧边栏一行的点击分发：行为与原 NavigationView 菜单一致。 */
    private void onDrawerItemClick(View v) {
        int id = v.getId();

        if (id == R.id.drawer_history) {
            startActivity(new Intent(MainActivity.this, HistoryActivity.class));
        } else if (id == R.id.drawer_diagnostic) {
            startActivity(new Intent(MainActivity.this, DiagnosticActivity.class));
        } else if (id == R.id.drawer_settings) {
            startActivity(new Intent(MainActivity.this, SettingsActivity.class));
        } else if (id == R.id.drawer_dev) {
            if (!GoUtils.isDeveloperOptionsEnabled(this)) {
                GoUtils.DisplayToast(this, getResources().getString(R.string.app_error_dev));
            } else {
                try {
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
                } catch (Exception e) {
                    GoUtils.DisplayToast(this, getResources().getString(R.string.app_error_dev));
                }
            }
        } else if (id == R.id.drawer_feedback) {
            TextView title = v.findViewById(R.id.drawer_item_title);
            String name = title == null ? "" : title.getText().toString();
            File file = new File(getExternalFilesDir("Logs"), GoApplication.LOG_FILE_NAME);
            ShareUtils.shareFile(this, file, name);
        } else if (id == R.id.drawer_contact) {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://gitee.com/itexp/gogogo/issues")));
        }

        DrawerLayout drawer = findViewById(R.id.drawer_layout);
        drawer.closeDrawer(GravityCompat.START);
    }

    /*============================== 主界面地图 相关 ==============================*/
    private void initMap() {
        // 地图初始化
        mMapView = findViewById(R.id.bdMapView);
        mMapView.showZoomControls(false);
        mBaiduMap = mMapView.getMap();
        mBaiduMap.setMapType(BaiduMap.MAP_TYPE_NORMAL);
        mBaiduMap.setMyLocationEnabled(true);
        mBaiduMap.setOnMapTouchListener(event -> {
            // 画模式：锁住地图手势，沿手指轨迹按实际地理坐标采样落点；点模式此回调保持空逻辑
            if (mDrawMode) {
                handleDrawTouch(event);
            }
        });
        mBaiduMap.setOnMapClickListener(new BaiduMap.OnMapClickListener() {
            /**
             * 单击地图
             */
            @Override
            public void onMapClick(LatLng point) {
                // 画模式：落点由触摸轨迹负责，忽略单击避免与绘制重复
                if (mDrawMode) {
                    return;
                }
                mMarkLatLngMap = point;
                // 单击标点同步设为导航目的地，主页「导航」按钮据此算路（与搜索选中/长按信息窗同源）
                mNavDestination = point;
                markMap();
                addRoutePoint(point);
            }
            /**
             * 单击地图中的POI点：按需求不再自动标点，保留空实现以维持接口契约。
             */
            @Override
            public void onMapPoiClick(MapPoi poi) {
                // 点击地名/POI 不落点、不改标记，避免误触把路线点加进来
            }
        });
        mBaiduMap.setOnMapLongClickListener(new BaiduMap.OnMapLongClickListener() {
            /**
             * 长按地图
             */
            @Override
            public void onMapLongClick(LatLng point) {
                mMarkLatLngMap = point;
                markMap();
                mGeoCoder.reverseGeoCode(new ReverseGeoCodeOption().location(point));
            }
        });
        mBaiduMap.setOnMapDoubleClickListener(new BaiduMap.OnMapDoubleClickListener() {
            /**
             * 双击地图
             */
            @Override
            public void onMapDoubleClick(LatLng point) {
                mBaiduMap.animateMapStatus(MapStatusUpdateFactory.zoomIn());
            }
        });

        View poiView = View.inflate(MainActivity.this, R.layout.location_poi_info, null);
        TextView poiAddress = poiView.findViewById(R.id.poi_address);
        TextView poiLongitude = poiView.findViewById(R.id.poi_longitude);
        TextView poiLatitude = poiView.findViewById(R.id.poi_latitude);
        ImageButton ibSave = poiView.findViewById(R.id.poi_save);
        ibSave.setOnClickListener(v -> {
            recordCurrentLocation(mMarkLatLngMap.longitude, mMarkLatLngMap.latitude);
            GoUtils.DisplayToast(this, getResources().getString(R.string.app_location_save));
        });
        ImageButton ibCopy = poiView.findViewById(R.id.poi_copy);
        ibCopy.setOnClickListener(v -> {
            //获取剪贴板管理器：
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            // 创建普通字符型ClipData
            ClipData mClipData = ClipData.newPlainText("Label", mMarkLatLngMap.toString());
            // 将 ClipData内容放到系统剪贴板里。
            cm.setPrimaryClip(mClipData);

            GoUtils.DisplayToast(this,  getResources().getString(R.string.app_location_copy));
        });
        ImageButton ibShare = poiView.findViewById(R.id.poi_share);
        ibShare.setOnClickListener(v -> ShareUtils.shareText(MainActivity.this, "分享位置", poiLongitude.getText()+","+poiLatitude.getText()));
        ImageButton ibFly = poiView.findViewById(R.id.poi_fly);
        ibFly.setOnClickListener(this::doGoLocation);
        // 长按地图点 → 设为导航目的地并算路；与搜索选点共用同一目的地和算路入口
        ImageButton ibNav = poiView.findViewById(R.id.poi_nav);
        ibNav.setOnClickListener(v -> {
            if (mMarkLatLngMap == null) {
                return;
            }
            LatLng target = mInfoWindowLatLng != null ? mInfoWindowLatLng : mMarkLatLngMap;
            mNavDestination = target;
            mBaiduMap.hideInfoWindow();
            requestWalkRoute();
        });
        mGeoCoder = GeoCoder.newInstance();
        mGeoCoder.setOnGetGeoCodeResultListener(new OnGetGeoCoderResultListener() {
            @Override
            public void onGetGeoCodeResult(GeoCodeResult geoCodeResult) {
            }

            @Override
            public void onGetReverseGeoCodeResult(ReverseGeoCodeResult reverseGeoCodeResult) {
                boolean ok = reverseGeoCodeResult != null
                        && reverseGeoCodeResult.error == SearchResult.ERRORNO.NO_ERROR;
                // 未收录地点逆地理常失败：仍用长按坐标弹信息窗，保证「导航到这」可用
                LatLng target = ok ? reverseGeoCodeResult.getLocation() : mMarkLatLngMap;
                if (target == null) {
                    XLog.i("逆地理位置失败且无坐标!");
                    return;
                }
                mInfoWindowLatLng = target;
                if (ok) {
                    mMarkName = String.valueOf(reverseGeoCodeResult.getAddress());
                    poiAddress.setText(reverseGeoCodeResult.getAddress());
                } else {
                    XLog.i("逆地理位置失败，按坐标显示");
                    mMarkName = "";
                    poiAddress.setText(R.string.poi_address_unknown);
                }
                poiLatitude.setText(String.valueOf(target.latitude));
                poiLongitude.setText(String.valueOf(target.longitude));
                final InfoWindow mInfoWindow = new InfoWindow(poiView, target, -100);
                mBaiduMap.showInfoWindow(mInfoWindow);
            }
        });

        mSensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);// 获取传感器管理服务
        if (mSensorManager != null) {
            mSensorAccelerometer = mSensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            if (mSensorAccelerometer != null) {
                mSensorManager.registerListener(this, mSensorAccelerometer, SensorManager.SENSOR_DELAY_UI);
            }
            mSensorMagnetic = mSensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
            if (mSensorMagnetic != null) {
                mSensorManager.registerListener(this, mSensorMagnetic, SensorManager.SENSOR_DELAY_UI);
            }
        }
    }

    //开启地图的定位图层
    private void initMapLocation() {
        try {
            // 定位初始化
            mLocClient = new LocationClient(this);
            mLocClient.registerLocationListener(new BDAbstractLocationListener() {
                @Override
                public void onReceiveLocation(BDLocation bdLocation) {
                    if (bdLocation == null || mMapView == null) {// mapview 销毁后不在处理新接收的位置
                        return;
                    }

                    mCurrentCity = bdLocation.getCity();
                    mCurrentLat = bdLocation.getLatitude();
                    mCurrentLon = bdLocation.getLongitude();
                    // 自动走线路时，地图朝向跟随线路走向；其余时间维持手机传感器方向
                    float mapDirection = mCurrentDirection;
                    if (mServiceBinder != null) {
                        Float playbackBearing = mServiceBinder.getPlaybackBearing();
                        if (playbackBearing != null) {
                            mapDirection = playbackBearing;
                        }
                    }
                    MyLocationData locData = new MyLocationData.Builder()
                            .accuracy(bdLocation.getRadius())
                            .direction(mapDirection)// 此处设置开发者获取到的方向信息，顺时针0-360
                            .latitude(bdLocation.getLatitude())
                            .longitude(bdLocation.getLongitude()).build();
                    mBaiduMap.setMyLocationData(locData);
                    MyLocationConfiguration configuration = new MyLocationConfiguration(MyLocationConfiguration.LocationMode.NORMAL, true, null);
                    mBaiduMap.setMyLocationConfiguration(configuration);

                    /* 如果出现错误，则需要重新请求位置 */
                    int err = bdLocation.getLocType();
                    if (err == BDLocation.TypeCriteriaException || err == BDLocation.TypeNetWorkException) {
                        mLocClient.requestLocation();   /* 请求位置 */
                    } else {
                        if (isFirstLoc) {
                            isFirstLoc = false;
                            // 这里记录百度地图返回的位置
                            mMarkLatLngMap = new LatLng(bdLocation.getLatitude(), bdLocation.getLongitude());
                            MapStatus.Builder builder = new MapStatus.Builder();
                            builder.target(mMarkLatLngMap).zoom(18.0f);
                            mBaiduMap.animateMapStatus(MapStatusUpdateFactory.newMapStatus(builder.build()));
                        }
                    }
                }
                /**
                 * 错误的状态码
                 * <a><a href="http://lbsyun.baidu.com/index.php?title=android-locsdk/guide/addition-func/error-code">...</a></a>
                 * <p>
                 * 回调定位诊断信息，开发者可以根据相关信息解决定位遇到的一些问题
                 *
                 * @param locType      当前定位类型
                 * @param diagnosticType  诊断类型（1~9）
                 * @param diagnosticMessage 具体的诊断信息释义
                 */
                @Override
                public void onLocDiagnosticMessage(int locType, int diagnosticType, String diagnosticMessage) {
                    XLog.i("Baidu ERROR: " + locType + "-" + diagnosticType + "-" + diagnosticMessage);
                    // 留给自检页：缓存 SDK 原始诊断文字，不自己推断 AK 是否填对
                    DiagnosticState.recordBaiduDiagnostic(locType, diagnosticType, diagnosticMessage);
                }
            });
            LocationClientOption locationOption = getLocationClientOption();
            //需将配置好的LocationClientOption对象，通过setLocOption方法传递给LocationClient对象使用
            mLocClient.setLocOption(locationOption);
            //开始定位
            mLocClient.start();
        } catch (Exception e) {
            XLog.e("ERROR: initMapLocation");
        }
    }

    @NonNull
    private static LocationClientOption getLocationClientOption() {
        LocationClientOption locationOption = new LocationClientOption();
        //可选，默认高精度，设置定位模式，高精度，低功耗，仅设备
        locationOption.setLocationMode(LocationClientOption.LocationMode.Hight_Accuracy);
        //可选，默认gcj02，设置返回的定位结果坐标系，如果配合百度地图使用，建议设置为bd09ll;
        locationOption.setCoorType("bd09ll");
        //可选，默认0，即仅定位一次，设置发起连续定位请求的间隔需要大于等于1000ms才是有效的
        locationOption.setScanSpan(1000);
        //可选，设置是否需要地址信息，默认不需要
        locationOption.setIsNeedAddress(true);
        //可选，设置是否需要设备方向结果
        locationOption.setNeedDeviceDirect(false);
        //可选，默认false，设置是否当gps有效时按照1S1次频率输出GPS结果
        locationOption.setLocationNotify(true);
        //可选，默认true，定位SDK内部是一个SERVICE，并放到了独立进程，设置是否在stop的时候杀死这个进程，默认不杀死
        locationOption.setIgnoreKillProcess(true);
        //可选，默认false，设置是否需要位置语义化结果，可以在BDLocation.getLocationDescribe里得到，结果类似于“在北京天安门附近”
        locationOption.setIsNeedLocationDescribe(false);
        //可选，默认false，设置是否需要POI结果，可以在BDLocation.getPoiList里得到
        locationOption.setIsNeedLocationPoiList(false);
        //可选，默认false，设置是否收集CRASH信息，默认收集
        locationOption.SetIgnoreCacheException(true);
        //可选，默认false，设置是否开启Gps定位
        //locationOption.setOpenGps(true);
        locationOption.setOpenGnss(true);
        //可选，默认false，设置定位时是否需要海拔信息，默认不需要，除基础定位版本都可用
        locationOption.setIsNeedAltitude(false);
        return locationOption;
    }

    //地图上各按键的监听
    private void initMapButton() {
        RadioGroup mGroupMapType = this.findViewById(R.id.RadioGroupMapType);
        mGroupMapType.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == R.id.mapNormal) {
                mBaiduMap.setMapType(BaiduMap.MAP_TYPE_NORMAL);
                applyNightMapStyle(false);
            }

            if (checkedId == R.id.mapSatellite) {
                mBaiduMap.setMapType(BaiduMap.MAP_TYPE_SATELLITE);
                applyNightMapStyle(false);
            }

            if (checkedId == R.id.chip_map_night) {
                // 个性化夜间样式需叠加在标准底图上，先切回标准再启用样式
                mBaiduMap.setMapType(BaiduMap.MAP_TYPE_NORMAL);
                applyNightMapStyle(true);
            }
        });

        ImageButton curPosBtn = this.findViewById(R.id.cur_position);
        curPosBtn.setOnClickListener(v -> resetMap());

        ImageButton zoomInBtn = this.findViewById(R.id.zoom_in);
        zoomInBtn.setOnClickListener(v -> mBaiduMap.animateMapStatus(MapStatusUpdateFactory.zoomIn()));

        ImageButton zoomOutBtn = this.findViewById(R.id.zoom_out);
        zoomOutBtn.setOnClickListener(v -> mBaiduMap.animateMapStatus(MapStatusUpdateFactory.zoomOut()));

        ImageButton inputPosBtn = this.findViewById(R.id.input_pos);
        inputPosBtn.setOnClickListener(v -> {
            AlertDialog dialog;
            AlertDialog.Builder builder = new AlertDialog.Builder(MainActivity.this);
            builder.setTitle("请输入经度和纬度");
            View view = LayoutInflater.from(MainActivity.this).inflate(R.layout.location_input, null);
            builder.setView(view);
            dialog = builder.show();

            EditText dialog_lng = view.findViewById(R.id.joystick_longitude);
            EditText dialog_lat = view.findViewById(R.id.joystick_latitude);
            RadioButton rbBD = view.findViewById(R.id.pos_type_bd);

            Button btnGo = view.findViewById(R.id.input_position_ok);
            btnGo.setOnClickListener(v2 -> {
                String dialog_lng_str = dialog_lng.getText().toString();
                String dialog_lat_str = dialog_lat.getText().toString();

                if (TextUtils.isEmpty(dialog_lng_str) || TextUtils.isEmpty(dialog_lat_str)) {
                    GoUtils.DisplayToast(MainActivity.this,getResources().getString(R.string.app_error_input));
                } else {
                    double dialog_lng_double;
                    double dialog_lat_double;
                    try {
                        dialog_lng_double = Double.parseDouble(dialog_lng_str);
                        dialog_lat_double = Double.parseDouble(dialog_lat_str);
                    } catch (NumberFormatException e) {
                        // digits 只是字符白名单，"1.2.3" / "-" / "." 仍会抛 NumberFormatException
                        GoUtils.DisplayToast(MainActivity.this, getResources().getString(R.string.app_error_input));
                        return;
                    }

                    if (dialog_lng_double > 180.0 || dialog_lng_double < -180.0) {
                        GoUtils.DisplayToast(MainActivity.this,  getResources().getString(R.string.app_error_longitude));
                    } else {
                        if (dialog_lat_double > 90.0 || dialog_lat_double < -90.0) {
                            GoUtils.DisplayToast(MainActivity.this,  getResources().getString(R.string.app_error_latitude));
                        } else {
                            if (rbBD.isChecked()) {
                                mMarkLatLngMap = new LatLng(dialog_lat_double, dialog_lng_double);
                            } else {
                                double[] bdLonLat = MapUtils.wgs2bd09(dialog_lng_double, dialog_lat_double);
                                mMarkLatLngMap = new LatLng(bdLonLat[1], bdLonLat[0]);
                            }
                            mMarkName = "手动输入的坐标";

                            markMap();

                            MapStatusUpdate mapstatusupdate = MapStatusUpdateFactory.newLatLng(mMarkLatLngMap);
                            mBaiduMap.setMapStatus(mapstatusupdate);

                            dialog.dismiss();
                        }
                    }
                }
            });

            Button btnCancel = view.findViewById(R.id.input_position_cancel);
            btnCancel.setOnClickListener(v1 -> dialog.dismiss());
        });
    }

    //标定选择的位置：只维护“当前针脚”这一个覆盖物，不再 mBaiduMap.clear() 清掉路线覆盖物
    private void markMap() {
        if (mMarkLatLngMap != null) {
            MarkerOptions ooA = new MarkerOptions().position(mMarkLatLngMap).icon(mMapIndicator);
            if (mMarkOverlay != null) {
                mMarkOverlay.remove();
                mMarkOverlay = null;
            }
            mMarkOverlay = mBaiduMap.addOverlay(ooA);
        }
    }

    private void resetMap() {
        mBaiduMap.clear();
        mMarkOverlay = null;
        mMarkLatLngMap = null;
        // clear 清掉了编号标记与折线，重绘路线（redraw 内部亦 clear，针脚字段同步置空）
        refreshRouteOverlay();

        MyLocationData locData = new MyLocationData.Builder()
                .latitude(mCurrentLat)
                .longitude(mCurrentLon)
                .direction(mCurrentDirection)
                .build();
        mBaiduMap.setMyLocationData(locData);

        MapStatus.Builder builder = new MapStatus.Builder();
        builder.target(new LatLng(mCurrentLat, mCurrentLon)).zoom(18.0f);
        mBaiduMap.animateMapStatus(MapStatusUpdateFactory.newMapStatus(builder.build()));
    }

    // 在地图上显示位置
    public static boolean showLocation(String name, String bd09Longitude, String bd09Latitude) {
        boolean ret = true;

        try {
            if (!bd09Longitude.isEmpty() && !bd09Latitude.isEmpty()) {
                mMarkName = name;
                mMarkLatLngMap = new LatLng(Double.parseDouble(bd09Latitude), Double.parseDouble(bd09Longitude));
                MarkerOptions ooA = new MarkerOptions().position(mMarkLatLngMap).icon(mMapIndicator);
                mBaiduMap.clear();
                mMarkOverlay = null;
                // clear 清掉了编号标记与折线：先重绘路线（其内部也会 clear），再落针脚，
                // 保证针脚不被 refreshRouteOverlay 清掉；不改 clear/落点/坐标转换语义
                if (sActiveInstance != null) {
                    sActiveInstance.refreshRouteOverlay();
                }
                mMarkOverlay = mBaiduMap.addOverlay(ooA);
                MapStatusUpdate mapstatusupdate = MapStatusUpdateFactory.newLatLng(mMarkLatLngMap);
                mBaiduMap.setMapStatus(mapstatusupdate);
            }
        } catch (Exception e) {
            ret = false;
            XLog.e("ERROR: showHistoryLocation");
        }

        return ret;
    }

    private void initGoBtn() {
        mButtonStart = findViewById(R.id.faBtnStart);
        mButtonStart.setOnClickListener(this::doGoLocation);
    }

    /**
     * 搜索导航：从当前位置（真实 GPS 或模拟位置）算一条到目的地的步行路线，
     * 灌入 RoutePlanner 并按需拉起服务；不自动走，用户手动点悬浮窗「开始」才起步。
     */
    private void requestWalkRoute() {
        if (mNavDestination == null) {
            GoUtils.DisplayToast(this, getString(R.string.route_nav_search_first));
            return;
        }

        LatLng start;
        if (isMockServStart && mServiceBinder != null) {
            // 正在模拟：起点为服务当前模拟位置（WGS84 {lng,lat}），喂算路前转 BD09
            double[] curWgs = mServiceBinder.getCurrentPositionWgs84();
            double[] bd = MapUtils.wgs2bd09(curWgs[0], curWgs[1]);
            start = new LatLng(bd[1], bd[0]);
        } else {
            // 未模拟：起点为手机真实 GPS（已是 BD09）
            if (mCurrentLat == 0.0D && mCurrentLon == 0.0D) {
                GoUtils.DisplayToast(this, getString(R.string.route_nav_locating));
                return;
            }
            start = new LatLng(mCurrentLat, mCurrentLon);
        }

        GoUtils.DisplayToast(this, getString(R.string.route_nav_planning));
        if (mWalkRouteFetcher == null) {
            mWalkRouteFetcher = WalkRouteFetcher.newInstance();
        }
        mWalkRouteFetcher.request(start, mNavDestination, new WalkRouteFetcher.WalkRouteCallback() {
            @Override
            public void onSuccess(List<LatLng> points) {
                // 先判断点数，不足 2 时不清空用户已画路线
                if (points == null || points.size() < 2 || mPlanner == null) {
                    GoUtils.DisplayToast(MainActivity.this, getString(R.string.route_nav_no_route));
                    return;
                }
                mPlanner.clear();
                for (int i = 0; i < points.size(); i++) {
                    LatLng p = points.get(i);
                    mPlanner.addBd09Point(p.latitude, p.longitude,
                            getString(R.string.route_node_count) + " " + (i + 1));
                }
                if (mRouteLoopsEdit != null) {
                    mRouteLoopsEdit.setText("1");
                }
                refreshRouteOverlay();

                // 导航路线一次就走：必须在模拟中且 binder 有效才直接置位；
                // 否则（含停止模拟后的陈旧 binder）暂存，等 onServiceConnected 补发。
                if (isMockServStart && mServiceBinder != null) {
                    mServiceBinder.setNavRouteOnceStart(true);
                } else if (!isMockServStart) {
                    // 未在模拟：startGoLocationAt 会拉起服务，由 onServiceConnected 补发
                    mNavRouteOncePending = true;
                } else {
                    // 标记在模拟中但 binder 已空（服务意外断开）：没有补发时机，
                    // 不能留 pending，否则下次普通模拟会被误补发而跳过归位两步走
                    mNavRouteOncePending = false;
                }
                // 没在模拟：拉起服务与悬浮窗，人停在起点不动
                if (!isMockServStart) {
                    startGoLocationAt(start);
                }

                if (mBaiduMap != null) {
                    LatLngBounds.Builder bounds = new LatLngBounds.Builder();
                    for (LatLng p : points) {
                        bounds.include(p);
                    }
                    bounds.include(mNavDestination);
                    try {
                        mBaiduMap.animateMapStatus(MapStatusUpdateFactory.newLatLngBounds(bounds.build()));
                    } catch (Exception e) {
                        mBaiduMap.animateMapStatus(MapStatusUpdateFactory.newLatLng(mNavDestination));
                    }
                }
            }

            @Override
            public void onFailure(String msg) {
                GoUtils.DisplayToast(MainActivity.this,
                        WalkRouteFetcher.FAIL_NO_ROUTE.equals(msg)
                                ? getString(R.string.route_nav_no_route)
                                : getString(R.string.route_nav_failed));
            }
        });
    }

    /**
     * 导航场景专用启动：把服务与悬浮窗拉起来并停在起点。
     *
     * <p>与 {@link #startGoLocation()} 的区别：不写历史、不清图、不改首页按钮图标；
     * 只清空 mMarkLatLngMap（避免首页结束按钮误走「传送」分支），保留 mNavDestination。</p>
     */
    private void startGoLocationAt(LatLng startBd) {
        if (startBd == null) {
            return;
        }
        Intent serviceGoIntent = new Intent(MainActivity.this, ServiceGo.class);
        bindService(serviceGoIntent, mConnection, BIND_AUTO_CREATE);
        double[] latLng = MapUtils.bd2wgs(startBd.longitude, startBd.latitude);
        serviceGoIntent.putExtra(LNG_MSG_ID, latLng[0]);
        serviceGoIntent.putExtra(LAT_MSG_ID, latLng[1]);
        double alt = RouteNode.DEFAULT_ALT;
        try {
            alt = Double.parseDouble(sharedPreferences.getString("setting_altitude", "55.0"));
        } catch (Exception e) {
            alt = RouteNode.DEFAULT_ALT;
        }
        // parseDouble 会接受 "NaN"/"Infinity"，不能作为海拔下发到服务
        if (Double.isNaN(alt) || Double.isInfinite(alt)) {
            alt = RouteNode.DEFAULT_ALT;
        }
        serviceGoIntent.putExtra(ALT_MSG_ID, alt);

        startForegroundService(serviceGoIntent);
        XLog.d("startForegroundService: ServiceGo (nav)");

        isMockServStart = true;
        mMarkLatLngMap = null; // 保留 mNavDestination：悬浮窗在别的 App 上仍靠它算路
    }

    /**
     * 路线场景专用启动：用路线首点的 WGS84 坐标拉起服务，不再要求先点地图/搜位置。
     *
     * <p>与 {@link #startGoLocation()} 的区别：起点来自路线而非 mMarkLatLngMap；
     * 路线节点已是 WGS84，不做 bd2wgs；不写历史、不清图、不改首页按钮图标；
     * 清空 mMarkLatLngMap 避免首页按钮误走「传送」分支。</p>
     */
    private void startGoLocationFromRoute(RouteNode first) {
        double alt = first.getAlt();
        if (Double.isNaN(alt) || Double.isInfinite(alt)) {
            alt = RouteNode.DEFAULT_ALT;
        }
        Intent serviceGoIntent = new Intent(MainActivity.this, ServiceGo.class);
        bindService(serviceGoIntent, mConnection, BIND_AUTO_CREATE);
        serviceGoIntent.putExtra(LNG_MSG_ID, first.getLng());
        serviceGoIntent.putExtra(LAT_MSG_ID, first.getLat());
        serviceGoIntent.putExtra(ALT_MSG_ID, alt);
        startForegroundService(serviceGoIntent);
        XLog.d("startForegroundService: ServiceGo (route first node)");
        isMockServStart = true;
        mMarkLatLngMap = null;
    }

    private void startGoLocation() {
        Intent serviceGoIntent = new Intent(MainActivity.this, ServiceGo.class);
        bindService(serviceGoIntent, mConnection, BIND_AUTO_CREATE);    // 绑定服务和活动，之后活动就可以去调服务的方法了
        double[] latLng = MapUtils.bd2wgs(mMarkLatLngMap.longitude, mMarkLatLngMap.latitude);
        serviceGoIntent.putExtra(LNG_MSG_ID, latLng[0]);
        serviceGoIntent.putExtra(LAT_MSG_ID, latLng[1]);
        double alt = RouteNode.DEFAULT_ALT;
        try {
            alt = Double.parseDouble(sharedPreferences.getString("setting_altitude", "55.0"));
        } catch (Exception e) {
            alt = RouteNode.DEFAULT_ALT;
        }
        // parseDouble 会接受 "NaN"/"Infinity"，不能作为海拔下发到服务
        if (Double.isNaN(alt) || Double.isInfinite(alt)) {
            alt = RouteNode.DEFAULT_ALT;
        }
        serviceGoIntent.putExtra(ALT_MSG_ID, alt);

        startForegroundService(serviceGoIntent);
        XLog.d("startForegroundService: ServiceGo");

        isMockServStart = true;
    }

    private void stopGoLocation() {
        unbindService(mConnection); // 解绑服务，服务要记得解绑，不要造成内存泄漏
        Intent serviceGoIntent = new Intent(MainActivity.this, ServiceGo.class);
        stopService(serviceGoIntent);
        isMockServStart = false;
        // 停止模拟后 binder 已失效：必须清空，防止导航标志打在陈旧引用上静默丢失
        mServiceBinder = null;
        mNavRouteOncePending = false;
    }

    private void doGoLocation(View v) {
        if (!GoUtils.isNetworkAvailable(this)) {
            GoUtils.DisplayToast(this, getResources().getString(R.string.app_error_network));
            return;
        }

        if (!GoUtils.isGpsOpened(this)) {
            GoUtils.showEnableGpsDialog(this);
            return;
        }

        if (!Settings.canDrawOverlays(getApplicationContext())) {//悬浮窗权限判断
            GoUtils.showEnableFloatWindowDialog(this);
            XLog.e("无悬浮窗权限!");
            return;
        }

        if (isMockServStart) {
            if (mMarkLatLngMap == null) {
                mNavRouteOncePending = false; // 结束模拟：清掉可能残留的导航补发标志
                mPlanner.clear();
                refreshRouteOverlay();
                stopGoLocation();
                Snackbar.make(v, "模拟位置已终止", Snackbar.LENGTH_LONG)
                        .setAction("Action", null).show();
                mButtonStart.setImageResource(R.drawable.ic_position);
            } else {
                double[] latLng = MapUtils.bd2wgs(mMarkLatLngMap.longitude, mMarkLatLngMap.latitude);
                double alt = RouteNode.DEFAULT_ALT;
                try {
                    alt = Double.parseDouble(sharedPreferences.getString("setting_altitude", "55.0"));
                } catch (Exception e) {
                    alt = RouteNode.DEFAULT_ALT;
                }
                // parseDouble 会接受 "NaN"/"Infinity"，不能作为海拔下发到服务
                if (Double.isNaN(alt) || Double.isInfinite(alt)) {
                    alt = RouteNode.DEFAULT_ALT;
                }
                if (mServiceBinder == null) {
                    // 服务意外断开后 binder 已清空：不传送，提示并复位状态，避免 NPE
                    GoUtils.DisplayToast(this, getString(R.string.route_playback_no_service));
                    isMockServStart = false;
                    if (mButtonStart != null) {
                        mButtonStart.setImageResource(R.drawable.ic_position);
                    }
                    return;
                }
                mServiceBinder.setPosition(latLng[0], latLng[1], alt);
                Snackbar.make(v, "已传送到新位置", Snackbar.LENGTH_LONG)
                        .setAction("Action", null).show();

                recordCurrentLocation(mMarkLatLngMap.longitude, mMarkLatLngMap.latitude);

                mBaiduMap.clear();
                mMarkOverlay = null;
                refreshRouteOverlay();
                mMarkLatLngMap = null;

                if (GoUtils.isWifiEnabled(MainActivity.this)) {
                    GoUtils.showDisableWifiDialog(MainActivity.this);
                }
            }
        } else {
            if (!GoUtils.isAllowMockLocation(this)) {
                GoUtils.showEnableMockLocationDialog(this);
                XLog.e("无模拟位置权限!");
            } else {
                if (mMarkLatLngMap == null) {
                    // 没有手动落点时，若已载入路线则用路线第 1 个点作为起点，去掉「必须先点地图/搜位置」的前提
                    RouteNode firstNode = mPlanner == null || mPlanner.size() == 0
                            ? null : mPlanner.getNodes().get(0);
                    if (firstNode != null) {
                        startGoLocationFromRoute(firstNode);
                        mButtonStart.setImageResource(R.drawable.ic_fly);
                        Snackbar.make(v, "模拟位置已启动（起点为路线第 1 点）", Snackbar.LENGTH_LONG)
                                .setAction("Action", null).show();
                        if (GoUtils.isWifiEnabled(MainActivity.this)) {
                            GoUtils.showDisableWifiDialog(MainActivity.this);
                        }
                    } else {
                        Snackbar.make(v, "请先点击地图位置或者搜索位置", Snackbar.LENGTH_LONG)
                                .setAction("Action", null).show();
                    }
                } else {
                    startGoLocation();
                    mButtonStart.setImageResource(R.drawable.ic_fly);
                    Snackbar.make(v, "模拟位置已启动", Snackbar.LENGTH_LONG)
                            .setAction("Action", null).show();

                    recordCurrentLocation(mMarkLatLngMap.longitude, mMarkLatLngMap.latitude);
                    mBaiduMap.clear();
                    mMarkOverlay = null;
                    refreshRouteOverlay();
                    mMarkLatLngMap = null;

                    if (GoUtils.isWifiEnabled(MainActivity.this)) {
                        GoUtils.showDisableWifiDialog(MainActivity.this);
                    }
                }
            }
        }
    }

    /*============================== 历史记录 相关 ==============================*/
    private void initStoreHistory() {
        try {
            // 定位历史
            DataBaseHistoryLocation dbLocation = new DataBaseHistoryLocation(getApplicationContext());
            mLocationHistoryDB = dbLocation.getWritableDatabase();
            // 搜索历史
            DataBaseHistorySearch dbHistory = new DataBaseHistorySearch(getApplicationContext());
            mSearchHistoryDB = dbHistory.getWritableDatabase();
        } catch (Exception e) {
            XLog.e("ERROR: sqlite init error");
        }
    }

    //获取查询历史
    private List<Map<String, Object>> getSearchHistory() {
        List<Map<String, Object>> data = new ArrayList<>();

        try {
            Cursor cursor = mSearchHistoryDB.query(DataBaseHistorySearch.TABLE_NAME, null,
                    DataBaseHistorySearch.DB_COLUMN_ID + " > ?", new String[] {"0"},
                    null, null, DataBaseHistorySearch.DB_COLUMN_TIMESTAMP + " DESC", null);

            while (cursor.moveToNext()) {
                Map<String, Object> searchHistoryItem = new HashMap<>();
                searchHistoryItem.put(DataBaseHistorySearch.DB_COLUMN_KEY, cursor.getString(1));
                searchHistoryItem.put(DataBaseHistorySearch.DB_COLUMN_DESCRIPTION, cursor.getString(2));
                searchHistoryItem.put(DataBaseHistorySearch.DB_COLUMN_TIMESTAMP, "" + cursor.getInt(3));
                searchHistoryItem.put(DataBaseHistorySearch.DB_COLUMN_IS_LOCATION, "" + cursor.getInt(4));
                searchHistoryItem.put(DataBaseHistorySearch.DB_COLUMN_LONGITUDE_CUSTOM, cursor.getString(7));
                searchHistoryItem.put(DataBaseHistorySearch.DB_COLUMN_LATITUDE_CUSTOM, cursor.getString(8));
                data.add(searchHistoryItem);
            }
            cursor.close();
        } catch (Exception e) {
            XLog.e("ERROR: getSearchHistory");
        }

        return data;
    }

    // 记录请求的位置信息
    private void recordCurrentLocation(double lng, double lat) {
        //参数坐标系：bd09
        final String safeCode = sharedPreferences.getString("setting_map_safe_code", BuildConfig.MAPS_SAFE_CODE);
        final String ak = sharedPreferences.getString("setting_map_key", BuildConfig.MAPS_API_KEY);
        double[] latLng = MapUtils.bd2wgs(lng, lat);
        //bd09坐标的位置信息
        String mapApiUrl = "https://api.map.baidu.com/reverse_geocoding/v3/?ak=" + ak + "&output=json&coordtype=bd09ll" + "&location=" + lat + "," + lng + "&mcode=" + safeCode;

        okhttp3.Request request = new okhttp3.Request.Builder().url(mapApiUrl).get().build();
        final Call call = mOkHttpClient.newCall(request);
        call.enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                // http 请求失败：不写历史，避免无地址名的记录进入历史
                XLog.e("HTTP: HTTP GET FAILED");
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) throws IOException {
                ResponseBody responseBody = response.body();
                if (responseBody != null) {
                    String resp = responseBody.string();
                    try {
                        JSONObject getRetJson = new JSONObject(resp);

                        if (Integer.parseInt(getRetJson.getString("status")) == 0) { // 位置获取成功
                            JSONObject posInfoJson = getRetJson.getJSONObject("result");
                            String formatted_address = posInfoJson.getString("formatted_address");
                            ContentValues contentValues = new ContentValues();
                            contentValues.put(DataBaseHistoryLocation.DB_COLUMN_LOCATION, formatted_address);
                            contentValues.put(DataBaseHistoryLocation.DB_COLUMN_LONGITUDE_WGS84, String.valueOf(latLng[0]));
                            contentValues.put(DataBaseHistoryLocation.DB_COLUMN_LATITUDE_WGS84, String.valueOf(latLng[1]));
                            contentValues.put(DataBaseHistoryLocation.DB_COLUMN_TIMESTAMP, System.currentTimeMillis() / 1000);
                            contentValues.put(DataBaseHistoryLocation.DB_COLUMN_LONGITUDE_CUSTOM, Double.toString(lng));
                            contentValues.put(DataBaseHistoryLocation.DB_COLUMN_LATITUDE_CUSTOM, Double.toString(lat));
                            DataBaseHistoryLocation.saveHistoryLocation(mLocationHistoryDB, contentValues);
                        } else {
                            // 逆地理编码失败（如 AK 服务未开通）：仅记录日志，不再把错误 message 写进历史
                            XLog.e("reverse geocode failed, message=" + getRetJson.optString("message"));
                        }
                    } catch (JSONException e) {
                        // 解析失败：仅记录日志，不再写入历史
                        XLog.e("JSON: resolve json error");
                    }
                }
            }
        });
    }

    /*============================== SearchView 相关 ==============================*/
    private void initSearchView() {
        mSearchLayout = findViewById(R.id.search_linear);
        mHistoryLayout = findViewById(R.id.search_history_linear);

        mSearchList = findViewById(R.id.search_list_view);
        mSearchList.setOnItemClickListener((parent, view, position, id) -> {
            String lng = ((TextView) view.findViewById(R.id.poi_longitude)).getText().toString();
            String lat = ((TextView) view.findViewById(R.id.poi_latitude)).getText().toString();
            mMarkName = ((TextView) view.findViewById(R.id.poi_name)).getText().toString();
            mMarkLatLngMap = new LatLng(Double.parseDouble(lat), Double.parseDouble(lng));
            mNavDestination = mMarkLatLngMap; // 记住导航目的地，供两处「导航」按钮算路
            MapStatusUpdate mapstatusupdate = MapStatusUpdateFactory.newLatLng(mMarkLatLngMap);
            mBaiduMap.setMapStatus(mapstatusupdate);

            markMap();

            double[] latLng = MapUtils.bd2wgs(mMarkLatLngMap.longitude, mMarkLatLngMap.latitude);

            // mSearchList.setVisibility(View.GONE);
            //搜索历史 插表参数
            ContentValues contentValues = new ContentValues();
            contentValues.put(DataBaseHistorySearch.DB_COLUMN_KEY, mMarkName);
            contentValues.put(DataBaseHistorySearch.DB_COLUMN_DESCRIPTION, ((TextView) view.findViewById(R.id.poi_address)).getText().toString());
            contentValues.put(DataBaseHistorySearch.DB_COLUMN_IS_LOCATION, DataBaseHistorySearch.DB_SEARCH_TYPE_RESULT);
            contentValues.put(DataBaseHistorySearch.DB_COLUMN_LONGITUDE_CUSTOM, lng);
            contentValues.put(DataBaseHistorySearch.DB_COLUMN_LATITUDE_CUSTOM, lat);
            contentValues.put(DataBaseHistorySearch.DB_COLUMN_LONGITUDE_WGS84, String.valueOf(latLng[0]));
            contentValues.put(DataBaseHistorySearch.DB_COLUMN_LATITUDE_WGS84, String.valueOf(latLng[1]));
            contentValues.put(DataBaseHistorySearch.DB_COLUMN_TIMESTAMP, System.currentTimeMillis() / 1000);

            DataBaseHistorySearch.saveHistorySearch(mSearchHistoryDB, contentValues);
            mSearchLayout.setVisibility(View.INVISIBLE);
            searchItem.collapseActionView();
        });
        //搜索历史列表的点击监听
        mSearchHistoryList = findViewById(R.id.search_history_list_view);
        mSearchHistoryList.setOnItemClickListener((parent, view, position, id) -> {
            String searchDescription = ((TextView) view.findViewById(R.id.search_description)).getText().toString();
            String searchKey = ((TextView) view.findViewById(R.id.search_key)).getText().toString();
            String searchIsLoc = ((TextView) view.findViewById(R.id.search_isLoc)).getText().toString();

            //如果是定位搜索
            if (searchIsLoc.equals("1")) {
                String lng = ((TextView) view.findViewById(R.id.search_longitude)).getText().toString();
                String lat = ((TextView) view.findViewById(R.id.search_latitude)).getText().toString();
                // mMarkName = ((TextView) view.findViewById(R.id.poi_name)).getText().toString();
                mMarkLatLngMap = new LatLng(Double.parseDouble(lat), Double.parseDouble(lng));
                mNavDestination = mMarkLatLngMap; // 定位类历史记录同样可作为导航目的地
                MapStatusUpdate mapstatusupdate = MapStatusUpdateFactory.newLatLng(mMarkLatLngMap);
                mBaiduMap.setMapStatus(mapstatusupdate);

                markMap();

                double[] latLng = MapUtils.bd2wgs(mMarkLatLngMap.longitude, mMarkLatLngMap.latitude);

                //设置列表不可见
                mHistoryLayout.setVisibility(View.INVISIBLE);
                searchItem.collapseActionView();
                //更新表
                ContentValues contentValues = new ContentValues();
                contentValues.put(DataBaseHistorySearch.DB_COLUMN_KEY, searchKey);
                contentValues.put(DataBaseHistorySearch.DB_COLUMN_DESCRIPTION, searchDescription);
                contentValues.put(DataBaseHistorySearch.DB_COLUMN_IS_LOCATION, DataBaseHistorySearch.DB_SEARCH_TYPE_RESULT);
                contentValues.put(DataBaseHistorySearch.DB_COLUMN_LONGITUDE_CUSTOM, lng);
                contentValues.put(DataBaseHistorySearch.DB_COLUMN_LATITUDE_CUSTOM, lat);
                contentValues.put(DataBaseHistorySearch.DB_COLUMN_LONGITUDE_WGS84, String.valueOf(latLng[0]));
                contentValues.put(DataBaseHistorySearch.DB_COLUMN_LATITUDE_WGS84, String.valueOf(latLng[1]));
                contentValues.put(DataBaseHistorySearch.DB_COLUMN_TIMESTAMP, System.currentTimeMillis() / 1000);

                DataBaseHistorySearch.saveHistorySearch(mSearchHistoryDB, contentValues);
            } else if (searchIsLoc.equals("0")) { //如果仅仅是搜索
                try {
                    searchView.setQuery(searchKey, true);
                } catch (Exception e) {
                    GoUtils.DisplayToast(this, getResources().getString(R.string.app_error_search));
                    XLog.e("suggestion request failed", e);
                }
            } else {
                XLog.e(getResources().getString(R.string.app_error_param));
            }
        });
        mSearchHistoryList.setOnItemLongClickListener((parent, view, position, id) -> {
            new AlertDialog.Builder(MainActivity.this)
                    .setTitle("警告")//这里是表头的内容
                    .setMessage("确定要删除该项搜索记录吗?")//这里是中间显示的具体信息
                    .setPositiveButton("确定",(dialog, which) -> {
                        String searchKey = ((TextView) view.findViewById(R.id.search_key)).getText().toString();

                        try {
                            mSearchHistoryDB.delete(DataBaseHistorySearch.TABLE_NAME, DataBaseHistorySearch.DB_COLUMN_KEY + " = ?", new String[] {searchKey});
                            //删除成功
                            //展示搜索历史
                            List<Map<String, Object>> data = getSearchHistory();
                            SimpleAdapter simAdapt = new SimpleAdapter(
                                    MainActivity.this,
                                    data,
                                    R.layout.search_item,
                                    new String[] {DataBaseHistorySearch.DB_COLUMN_KEY,
                                            DataBaseHistorySearch.DB_COLUMN_DESCRIPTION,
                                            DataBaseHistorySearch.DB_COLUMN_TIMESTAMP,
                                            DataBaseHistorySearch.DB_COLUMN_IS_LOCATION,
                                            DataBaseHistorySearch.DB_COLUMN_LONGITUDE_CUSTOM,
                                            DataBaseHistorySearch.DB_COLUMN_LATITUDE_CUSTOM}, // 与下面数组元素要一一对应
                                    new int[] {R.id.search_key, R.id.search_description, R.id.search_timestamp, R.id.search_isLoc, R.id.search_longitude, R.id.search_latitude});
                            mSearchHistoryList.setAdapter(simAdapt);
                            // 删空后同样换掉旧 adapter 并隐藏列表，避免残留已删项
                            mHistoryLayout.setVisibility(data.isEmpty() ? View.INVISIBLE : View.VISIBLE);
                        } catch (Exception e) {
                            XLog.e("ERROR: delete database error");
                            GoUtils.DisplayToast(MainActivity.this,getResources().getString(R.string.history_delete_error));
                        }
                    })
                    .setNegativeButton("取消",
                            (dialog, which) -> {
                            })
                    .show();
            return true;
        });
        //设置搜索建议返回值监听
        mSuggestionSearch = SuggestionSearch.newInstance();
        mSuggestionSearch.setOnGetSuggestionResultListener(suggestionResult -> {
            if (suggestionResult == null || suggestionResult.getAllSuggestions() == null) {
                GoUtils.DisplayToast(this,getResources().getString(R.string.app_search_null));
            } else {
                List<Map<String, Object>> data = getMapList(suggestionResult);

                SimpleAdapter simAdapt = new SimpleAdapter(
                        MainActivity.this,
                        data,
                        R.layout.search_poi_item,
                        new String[] {POI_NAME, POI_ADDRESS, POI_LONGITUDE, POI_LATITUDE}, // 与下面数组元素要一一对应
                        new int[] {R.id.poi_name, R.id.poi_address, R.id.poi_longitude, R.id.poi_latitude});
                mSearchList.setAdapter(simAdapt);
                // mSearchList.setVisibility(View.VISIBLE);
                mSearchLayout.setVisibility(View.VISIBLE);
            }
        });
    }

    @NonNull
    private static List<Map<String, Object>> getMapList(SuggestionResult suggestionResult) {
        List<Map<String, Object>> data = new ArrayList<>();
        int retCnt = suggestionResult.getAllSuggestions().size();

        for (int i = 0; i < retCnt; i++) {
            if (suggestionResult.getAllSuggestions().get(i).pt == null) {
                continue;
            }

            Map<String, Object> poiItem = new HashMap<>();
            poiItem.put(POI_NAME, suggestionResult.getAllSuggestions().get(i).key);
            poiItem.put(POI_ADDRESS, suggestionResult.getAllSuggestions().get(i).city + " " + suggestionResult.getAllSuggestions().get(i).district);
            poiItem.put(POI_LONGITUDE, "" + suggestionResult.getAllSuggestions().get(i).pt.longitude);
            poiItem.put(POI_LATITUDE, "" + suggestionResult.getAllSuggestions().get(i).pt.latitude);
            data.add(poiItem);
        }
        return data;
    }

}
