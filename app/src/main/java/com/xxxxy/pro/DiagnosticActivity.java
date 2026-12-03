package com.xxxxy.pro;

import android.Manifest;
import android.app.AppOpsManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.MenuItem;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.ActionBar;
import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;

import com.baidu.location.BDAbstractLocationListener;
import com.baidu.location.BDLocation;
import com.baidu.location.LocationClient;
import com.baidu.location.LocationClientOption;
import com.xxxxy.pro.util.DiagnosticState;
import com.xxxxy.utils.ShareUtils;

import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 设备自检页：把排查所需的设备/权限/服务状态一屏展示，并可一键导出纯文本报告。 */
public class DiagnosticActivity extends BaseActivity {

    /** 单次定位检测的超时时间：百度定位冷启动可能较慢，给足 15 秒。 */
    private static final long AK_CHECK_TIMEOUT_MS = 15_000;

    /** 一条自检结果：标题 + 状态 + 说明。状态取 支持 / 部分支持 / 不支持。 */
    private static final class Item {
        final String title;
        String status;
        String detail;
        /** 分组：1 环境 / 2 校验 / 3 授权 / 4 历史线索。 */
        int group;

        Item(String title, String status, String detail) {
            this.title = title;
            this.status = status;
            this.detail = detail;
        }
    }

    private final StringBuilder report = new StringBuilder();
    private final List<Item> items = new ArrayList<>();
    private Item akCheckItem;
    private TextView akCheckDetailView;
    private Item safeCodeCheckItem;
    private TextView safeCodeCheckDetailView;

    /** 每条结果右侧的状态胶囊，随状态变化刷新。 */
    private final java.util.IdentityHashMap<Item, TextView> statusPills =
            new java.util.IdentityHashMap<>();
    private TextView overviewCount;
    private TextView overviewOk;
    private TextView overviewWarn;

    /** 定位服务可用性检测用的临时定位客户端，与地图定位互不干扰，检测完即 stop。 */
    private LocationClient akCheckClient;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Runnable akCheckTimeout;
    /** 本轮代号：定位回调/超时都带上发起时代号，迟到回调一律丢弃。 */
    private int akCheckGeneration;
    /** 是否已下最终结论；cleanup 时也置 true，阻止页面销毁后的迟到回信写 UI。 */
    private boolean akCheckDone;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_diagnostic);

        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setDisplayHomeAsUpEnabled(true);
            actionBar.setTitle(R.string.diag_title);
        }

        LinearLayout container = findViewById(R.id.diag_container);
        overviewCount = findViewById(R.id.diag_overview_count);
        overviewOk = findViewById(R.id.diag_overview_ok);
        overviewWarn = findViewById(R.id.diag_overview_warn);
        int lastGroup = 0;
        for (Item item : collect()) {
            if (item.group != lastGroup) {
                lastGroup = item.group;
                container.addView(buildGroupTitle(item.group));
            }
            LinearLayout row = buildRow(item);
            container.addView(row);
            if (item == akCheckItem) {
                akCheckDetailView = (TextView) row.getChildAt(1);
            } else if (item == safeCodeCheckItem) {
                safeCodeCheckDetailView = (TextView) row.getChildAt(1);
            }
        }
        updateOverview();
        refreshReport();

        // 一键同时重跑两项校验
        Button reverify = findViewById(R.id.diag_reverify);
        reverify.setOnClickListener(v -> {
            verifyAk();
            verifySafeCode();
        });

        Button export = findViewById(R.id.diag_export);
        export.setOnClickListener(v ->
                ShareUtils.shareText(this, getString(R.string.diag_title), report.toString()));

        // 进页面自动校验一次（异步），改了配置后可点「重新校验」
        verifyAk();
        verifySafeCode();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onDestroy() {
        cleanupAkCheck();
        super.onDestroy();
    }

    /** 采集所有状态项，每项都带「支持 / 部分支持 / 不支持」结论与原因。 */
    private List<Item> collect() {
        List<Item> result = new ArrayList<>();
        result.add(abiItem());
        result.add(osItem());
        akCheckItem = new Item(getString(R.string.diag_ak_check_title),
                "部分支持", getString(R.string.diag_ak_checking));
        result.add(akCheckItem);
        safeCodeCheckItem = new Item(getString(R.string.diag_safecode_check_title),
                "部分支持", getString(R.string.diag_safecode_checking));
        result.add(safeCodeCheckItem);
        result.add(locationPermissionItem());
        result.add(mockLocationItem());
        result.add(batteryItem());
        result.add(serviceItem());
        result.add(baiduDiagItem());
        items.addAll(result);
        // 分组：环境 2 项 / 校验 2 项 / 授权 3 项 / 历史线索 2 项
        for (int i = 0; i < result.size(); i++) {
            result.get(i).group = i < 2 ? 1 : i < 4 ? 2 : i < 7 ? 3 : 4;
        }
        return result;
    }

    private Item abiItem() {
        String[] abis = Build.SUPPORTED_ABIS;
        String value = abis == null || abis.length == 0 ? "未知" : join(abis);
        return new Item(getString(R.string.diag_abi), "支持", value);
    }

    private Item osItem() {
        String detail = getString(R.string.diag_os_detail, Build.VERSION.RELEASE, Build.VERSION.SDK_INT);
        return new Item(getString(R.string.diag_os), "支持", detail);
    }

    private Item locationPermissionItem() {
        boolean fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        boolean coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        boolean ok = fine || coarse;
        return new Item(getString(R.string.diag_location), ok ? "支持" : "不支持",
                getString(R.string.diag_location_detail,
                        ok ? getString(R.string.diag_yes) : getString(R.string.diag_no),
                        fine ? getString(R.string.diag_yes) : getString(R.string.diag_no)));
    }

    private Item mockLocationItem() {
        // Android 6+ 模拟位置是「按应用」授权的，废弃的 ALLOW_MOCK_LOCATION 查的是全局开关，
        // 会误判。用 AppOpsManager 查本应用的 MOCK_LOCATION op 才准确。
        boolean allowed = false;
        try {
            AppOpsManager aom = (AppOpsManager) getSystemService(Context.APP_OPS_SERVICE);
            if (aom != null) {
                int mode = aom.checkOpNoThrow("android:mock_location",
                        android.os.Process.myUid(), getPackageName());
                allowed = mode == AppOpsManager.MODE_ALLOWED;
            }
        } catch (Exception ignored) {
            // 某些 ROM 不开放该 op，查不到就按「未知」处理，不猜测
        }
        return new Item(getString(R.string.diag_mock_location), allowed ? "支持" : "部分支持",
                getString(R.string.diag_mock_location_detail,
                        allowed ? getString(R.string.diag_yes) : getString(R.string.diag_no)));
    }

    private Item batteryItem() {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        boolean ignoring = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        return new Item(getString(R.string.diag_battery), ignoring ? "支持" : "部分支持",
                getString(R.string.diag_battery_detail,
                        ignoring ? getString(R.string.diag_yes) : getString(R.string.diag_no)));
    }

    private Item serviceItem() {
        return new Item(getString(R.string.diag_service), "部分支持",
                getString(R.string.diag_service_detail, DiagnosticState.getLastServiceDisconnect()));
    }

    private Item baiduDiagItem() {
        return new Item(getString(R.string.diag_baidu), "部分支持",
                getString(R.string.diag_baidu_detail, DiagnosticState.getLastBaiduDiagnostic()));
    }

    /**
     * 定位服务可用性检测：用一次「单次定位」看百度定位 SDK 当场能否定位成功。
     * 本项只如实反映定位服务是否可用，不再对密钥真伪下结论——乱填假 AK 只要能定位成功，
     * 就显示「可用（定位成功）」，不再冒充密钥校验结论。
     * setOnceLocation(true) 保持单次定位；15 秒 Handler 超时兜底（无网络/定位服务未启动可能永不回信）。
     * 与 App 实际使用的是同一个 AK（GoApplication 里 SDKInitializer.setApiKey 设置）。
     */
    private void verifyAk() {
        int gen = beginAkCheckRound();

        // 无定位权限时定位 SDK 根本不会正常工作，无法据此判断定位可用性，直接给出提示
        boolean fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        boolean coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        if (!fine && !coarse) {
            setAkCheckResult("部分支持", getString(R.string.diag_ak_check_no_permission));
            return;
        }

        setAkCheckResult("部分支持", getString(R.string.diag_ak_checking));

        try {
            akCheckClient = new LocationClient(getApplicationContext());
            LocationClientOption option = new LocationClientOption();
            option.setLocationMode(LocationClientOption.LocationMode.Hight_Accuracy);
            option.setCoorType("bd09ll");
            option.setOnceLocation(true);   // 单次定位，拿到一次回调即停
            option.setScanSpan(0);
            option.setIsNeedAddress(false);
            // 不设 SDK 内部超时（setTimeOut 已废弃）；靠下方 Handler 兜底 15 秒即可
            akCheckClient.setLocOption(option);
            akCheckClient.registerLocationListener(new BDAbstractLocationListener() {
                @Override
                public void onReceiveLocation(BDLocation location) {
                    int locType = location == null ? -1 : location.getLocType();
                    // 所有结论统一回主线程写，且只认本轮代号
                    mainHandler.post(() -> handleAkLocType(locType, gen));
                }
            });

            // 超时兜底：某些环境（无网络/定位服务未启动）回调可能永远不来
            akCheckTimeout = () -> {
                if (!akCheckDone && gen == akCheckGeneration) {
                    // 没有任何回信：-1 走「无法检测」分支
                    commitAkResult(-1);
                }
            };
            mainHandler.postDelayed(akCheckTimeout, AK_CHECK_TIMEOUT_MS);
            akCheckClient.start();
        } catch (Exception e) {
            // 定位 SDK 初始化失败（如 so 缺失、隐私未同意）无法判定，按未知处理
            cleanupAkCheck();
            setAkCheckResult("部分支持", getString(R.string.diag_ak_check_timeout));
        }
    }

    /** 撤销上一轮在途回调、开启新一轮代号；返回值供本轮所有回调校验。 */
    private int beginAkCheckRound() {
        cleanupAkCheck();
        akCheckGeneration++;
        akCheckDone = false;
        return akCheckGeneration;
    }

    /** 处理本轮定位回信（运行在主线程）：迟到回信或已下结论一律忽略，否则直接按返回码出结论。 */
    private void handleAkLocType(int locType, int gen) {
        if (gen != akCheckGeneration || akCheckDone) {
            return;  // 上一轮的迟到回信，或本轮已下结论，一律忽略
        }
        commitAkResult(locType);
    }

    /** 下最终结论：停客户端并撤销超时任务，避免结论后仍有回调写 UI。 */
    private void commitAkResult(int locType) {
        akCheckDone = true;
        cleanupAkCheck();
        if (locType == 61 || locType == 161) {
            // 定位成功：本项只反映「当场能定位」，不再据此推断密钥真伪
            setAkCheckResult("支持", getString(R.string.diag_ak_check_ok, locType));
        } else if (locType < 0) {
            // 超时/无回信：定位 SDK 没有给出任何结果，无法判断
            setAkCheckResult("部分支持", getString(R.string.diag_ak_check_timeout));
        } else {
            // 其它返回码（含 62/63/66/67/69/70/71/162/167 等）一律按「未能定位」如实呈现
            setAkCheckResult("部分支持", getString(R.string.diag_ak_check_other,
                    locType, getString(R.string.diag_ak_check_unknown)));
        }
    }

    /** 停止临时定位客户端、撤销超时任务，并关闭本轮结论写入。 */
    private void cleanupAkCheck() {
        if (akCheckTimeout != null) {
            mainHandler.removeCallbacks(akCheckTimeout);
            akCheckTimeout = null;
        }
        akCheckDone = true;  // 页面销毁/重校验后，迟到的定位回信不再写 UI
        if (akCheckClient != null) {
            try {
                akCheckClient.stop();
            } catch (Exception ignored) {
                // 已停止或未启动，忽略
            }
            akCheckClient = null;
        }
    }

    private void setAkCheckResult(String status, String detail) {
        akCheckItem.status = status;
        akCheckItem.detail = detail;
        if (akCheckDetailView != null) {
            akCheckDetailView.setText(detail);
        }
        TextView pill = statusPills.get(akCheckItem);
        if (pill != null) {
            pill.setText(status);
            applyPillStyle(pill, status);
        }
        updateOverview();
        refreshReport();
    }

    /**
     * 安全码本地校验：百度 Android 应用的安全码格式就是「签名SHA1;包名」，
     * 证书 SHA1 和包名都能从当前安装包本地读到，不需要联网、不需要开通任何 Web 服务。
     * 逐段比对：占位符 → 格式 → 包名 → SHA1，给出明确结论。不打印安全码明文。
     */
    private void verifySafeCode() {
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(this);
        String safeCode = sp.getString("setting_map_safe_code", BuildConfig.MAPS_SAFE_CODE);

        // 内置占位值：不是真安全码，如实说明（不影响地图/定位）
        if (safeCode == null || safeCode.trim().isEmpty()
                || "DISABLED_NO_SAFE_CODE".equalsIgnoreCase(safeCode.trim())) {
            setSafeCodeCheckResult("部分支持", getString(R.string.diag_safecode_check_builtin));
            return;
        }

        // 格式必须是「SHA1;包名」
        String[] parts = safeCode.split(";");
        if (parts.length != 2 || parts[0].trim().isEmpty() || parts[1].trim().isEmpty()) {
            setSafeCodeCheckResult("不支持", getString(R.string.diag_safecode_check_format));
            return;
        }
        String expectedSha1 = parts[0].trim().replace(":", "").toUpperCase(Locale.US);
        String expectedPkg = parts[1].trim();

        String actualPkg = getPackageName();
        if (!actualPkg.equals(expectedPkg)) {
            setSafeCodeCheckResult("不支持",
                    getString(R.string.diag_safecode_check_pkg, expectedPkg, actualPkg));
            return;
        }

        String actualSha1 = currentSignatureSha1();
        if (actualSha1 == null) {
            setSafeCodeCheckResult("部分支持", getString(R.string.diag_safecode_check_err));
            return;
        }
        if (!actualSha1.equals(expectedSha1)) {
            setSafeCodeCheckResult("不支持", getString(R.string.diag_safecode_check_sha1));
            return;
        }

        setSafeCodeCheckResult("支持", getString(R.string.diag_safecode_check_ok));
    }

    /**
     * 读取当前安装包的签名证书 SHA-1（大写、无冒号），失败返回 null。
     * API 28+ 用 SigningInfo 新接口；minSdk 27 走旧 signatures 字段（已废弃，加抑制注解）。
     */
    @SuppressWarnings("deprecation")
    private String currentSignatureSha1() {
        try {
            Signature[] signatures;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageInfo info = getPackageManager().getPackageInfo(
                        getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
                signatures = info.signingInfo != null
                        ? info.signingInfo.getApkContentsSigners() : null;
            } else {
                PackageInfo info = getPackageManager().getPackageInfo(
                        getPackageName(), PackageManager.GET_SIGNATURES);
                signatures = info.signatures;
            }
            if (signatures == null || signatures.length == 0) {
                return null;
            }
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] digest = md.digest(signatures[0].toByteArray());
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02X", b & 0xFF));
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private void setSafeCodeCheckResult(String status, String detail) {
        if (safeCodeCheckItem == null) {
            return;
        }
        safeCodeCheckItem.status = status;
        safeCodeCheckItem.detail = detail;
        if (safeCodeCheckDetailView != null) {
            safeCodeCheckDetailView.setText(detail);
        }
        TextView pill = statusPills.get(safeCodeCheckItem);
        if (pill != null) {
            pill.setText(status);
            applyPillStyle(pill, status);
        }
        updateOverview();
        refreshReport();
    }

    /** 报告从 items 重新生成，保证导出时带上最新的定位服务可用性检测结果。 */
    private void refreshReport() {
        report.setLength(0);
        report.append(getString(R.string.diag_title)).append('\n');
        report.append(getString(R.string.diag_report_time, now())).append("\n\n");
        for (Item item : items) {
            report.append('[').append(item.status).append("] ").append(item.title).append('\n')
                    .append(item.detail).append("\n\n");
        }
    }

    private LinearLayout buildRow(Item item) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackground(ContextCompat.getDrawable(this, R.drawable.v2_bg_card));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        row.setLayoutParams(lp);
        row.setPadding(dp(16), dp(12), dp(16), dp(12));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText(item.title);
        title.setTextColor(ContextCompat.getColor(this, R.color.v2_text_primary));
        title.setTextSize(15);
        title.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(title);

        TextView pill = new TextView(this);
        pill.setText(item.status);
        pill.setTextSize(12);
        pill.setPadding(dp(8), dp(3), dp(8), dp(3));
        applyPillStyle(pill, item.status);
        header.addView(pill);
        statusPills.put(item, pill);

        TextView detail = new TextView(this);
        detail.setText(item.detail);
        detail.setTextColor(ContextCompat.getColor(this, R.color.v2_text_tertiary));
        detail.setTextSize(12);
        detail.setPadding(0, dp(4), 0, 0);

        row.addView(header);
        row.addView(detail);
        return row;
    }

    /** 分组小标题（12sp 浅灰、字距加宽）。 */
    private TextView buildGroupTitle(int group) {
        TextView tv = new TextView(this);
        switch (group) {
            case 2:
                tv.setText(R.string.diag_group_check);
                break;
            case 3:
                tv.setText(R.string.diag_group_auth);
                break;
            case 4:
                tv.setText(R.string.diag_group_history);
                break;
            default:
                tv.setText(R.string.diag_group_env);
                break;
        }
        tv.setTextColor(ContextCompat.getColor(this, R.color.v2_text_tertiary));
        tv.setTextSize(12);
        tv.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(14);
        lp.bottomMargin = dp(6);
        tv.setLayoutParams(lp);
        return tv;
    }

    /** 状态胶囊：只换颜色，不改「支持 / 部分支持 / 不支持」文案。 */
    private void applyPillStyle(TextView pill, String status) {
        int bg;
        int fg;
        if ("支持".equals(status)) {
            bg = R.drawable.v2_bg_state_ok;
            fg = R.color.v2_ok;
        } else if ("部分支持".equals(status)) {
            bg = R.drawable.v2_bg_state_warn;
            fg = R.color.v2_warn;
        } else if ("不支持".equals(status)) {
            bg = R.drawable.v2_bg_state_err;
            fg = R.color.v2_err;
        } else {
            bg = R.drawable.v2_bg_state_neutral;
            fg = R.color.v2_text_tertiary;
        }
        pill.setBackgroundResource(bg);
        pill.setTextColor(ContextCompat.getColor(this, fg));
    }

    /** 顶部总览：X/Y + 通过 / 需处理 / 不支持三项计数。 */
    private void updateOverview() {
        if (overviewCount == null) {
            return;
        }
        int pass = 0;
        int warn = 0;
        int fail = 0;
        int counted = 0;
        for (Item item : items) {
            if (item.group == 4) {
                continue;  // 历史线索只是排查记录，不计入通过/需处理统计
            }
            counted++;
            if ("支持".equals(item.status)) {
                pass++;
            } else if ("部分支持".equals(item.status)) {
                warn++;
            } else if ("不支持".equals(item.status)) {
                fail++;
            }
        }
        overviewCount.setText(getString(R.string.diag_overview_count_fmt, pass, counted));
        overviewOk.setText(getString(R.string.diag_overview_ok_fmt, pass));
        StringBuilder sb = new StringBuilder();
        if (warn > 0) {
            sb.append(getString(R.string.diag_overview_warn_fmt, warn));
        }
        if (fail > 0) {
            if (sb.length() > 0) {
                sb.append(" · ");
            }
            sb.append(getString(R.string.diag_overview_err_fmt, fail));
        }
        overviewWarn.setText(sb.toString());
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    private static String join(String[] arr) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(arr[i]);
        }
        return sb.toString();
    }

    private static String now() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date());
    }
}
