package com.xxxxy.pro;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.preference.EditTextPreference;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceGroup;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;

import com.baidu.mapapi.SDKInitializer;
import com.elvishew.xlog.XLog;
import com.xxxxy.utils.GoUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

public class FragmentSettings extends PreferenceFragmentCompat {

    private static final String KEY_NIGHT_STYLE_FILE = "setting_night_style_file";
    private static final String FILE_NAME_NIGHT_STYLE = "night_style_local.sty";

    // 用 Android 文件选择器选本地 .sty：系统临时授权 URI 读权限，不需要存储权限
    private final ActivityResultLauncher<String[]> pickStyleLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    importNightStyleFile(uri);
                }
            });

    // Set a non-empty decimal EditTextPreference
    private void setupDecimalEditTextPreference(EditTextPreference preference) {
        if (preference != null) {
            preference.setSummaryProvider((Preference.SummaryProvider<EditTextPreference>) EditTextPreference::getText);
            preference.setOnBindEditTextListener(editText -> {
                editText.setInputType(InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_CLASS_NUMBER);
                editText.setSelection(editText.length());
            });
            preference.setOnPreferenceChangeListener((pref, newValue) -> {
                String value = newValue.toString().trim();
                if (value.isEmpty()) {
                    GoUtils.DisplayToast(this.getContext(), getResources().getString(R.string.app_error_input_null));
                    return false;
                }
                try {
                    // TYPE_NUMBER_FLAG_DECIMAL 允许负号等非法内容，必须真正解析校验
                    Double.parseDouble(value);
                } catch (NumberFormatException e) {
                    GoUtils.DisplayToast(this.getContext(), getResources().getString(R.string.app_error_input));
                    return false;
                }
                return true;
            });
        }
    }

    // 带上下限的数值输入：非法或越界一律拒绝，把范围卡死在给定边界内
    private void setupRangedDecimalPreference(EditTextPreference preference,
                                              final double min, final double max) {
        if (preference != null) {
            preference.setSummaryProvider((Preference.SummaryProvider<EditTextPreference>) EditTextPreference::getText);
            preference.setOnBindEditTextListener(editText -> {
                editText.setInputType(InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_CLASS_NUMBER);
                editText.setSelection(editText.length());
            });
            preference.setOnPreferenceChangeListener((pref, newValue) -> {
                String value = newValue.toString().trim();
                boolean valid = false;
                try {
                    double d = Double.parseDouble(value);
                    valid = !Double.isNaN(d) && !Double.isInfinite(d) && d >= min && d <= max;
                } catch (NumberFormatException ignored) {
                    // 非法数字，valid 保持 false
                }
                if (!valid) {
                    GoUtils.DisplayToast(getContext(), getResources().getString(R.string.setting_speed_wave_range_error));
                }
                return valid;
            });
        }
    }

    // 步频：只允许正整数输入（步/分）
    private void setupIntegerEditTextPreference(EditTextPreference preference) {
        if (preference != null) {
            preference.setSummaryProvider((Preference.SummaryProvider<EditTextPreference>) EditTextPreference::getText);
            preference.setOnBindEditTextListener(editText -> {
                editText.setInputType(InputType.TYPE_CLASS_NUMBER);
                editText.setSelection(editText.length());
            });
            preference.setOnPreferenceChangeListener((pref, newValue) -> {
                String value = newValue.toString().trim();
                if (value.isEmpty()) {
                    GoUtils.DisplayToast(this.getContext(), getResources().getString(R.string.app_error_input_null));
                    return false;
                }
                try {
                    return Integer.parseInt(value) > 0;
                } catch (NumberFormatException e) {
                    return false;
                }
            });
        }
    }

    // 卫星数量范围：只接受 "7-10"（min-max）或单个正整数 "7"
    private void setupSatellitesRangePreference(EditTextPreference preference) {
        if (preference != null) {
            preference.setSummaryProvider((Preference.SummaryProvider<EditTextPreference>) EditTextPreference::getText);
            preference.setOnBindEditTextListener(editText -> {
                editText.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
                editText.setSelection(editText.length());
            });
            preference.setOnPreferenceChangeListener((pref, newValue) -> {
                String value = newValue.toString().trim();
                if (value.isEmpty()) {
                    GoUtils.DisplayToast(this.getContext(), getResources().getString(R.string.app_error_input_null));
                    return false;
                }
                try {
                    if (value.contains("-")) {
                        String[] parts = value.split("-", 2);
                        int lo = Integer.parseInt(parts[0].trim());
                        int hi = Integer.parseInt(parts[1].trim());
                        return lo > 0 && hi >= lo && hi <= 255;
                    }
                    int only = Integer.parseInt(value);
                    return only > 0 && only <= 255;
                } catch (NumberFormatException e) {
                    GoUtils.DisplayToast(this.getContext(), getResources().getString(R.string.app_error_input));
                    return false;
                }
            });
        }
    }

    /** 把选中的 .sty 复制到 App 内部目录，避免原文件被移动/删除后失效；路径存 SP 供 MainActivity 读取。 */
    private void importNightStyleFile(Uri uri) {
        Context ctx = getContext();
        if (ctx == null) {
            return;
        }
        File dest = new File(ctx.getFilesDir(), FILE_NAME_NIGHT_STYLE);
        boolean ok = false;
        try (InputStream in = ctx.getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(dest)) {
            if (in != null) {
                byte[] buf = new byte[8192];
                int len;
                while ((len = in.read(buf)) > 0) {
                    out.write(buf, 0, len);
                }
                ok = dest.length() > 0;
            }
        } catch (Exception e) {
            XLog.e("import night style file failed: " + e.getMessage());
        }
        if (!ok) {
            if (dest.exists()) {
                dest.delete();
            }
            GoUtils.DisplayToast(ctx, getResources().getString(R.string.setting_night_style_file_pick_failed));
            return;
        }
        SharedPreferences sp = androidx.preference.PreferenceManager.getDefaultSharedPreferences(ctx);
        sp.edit().putString(KEY_NIGHT_STYLE_FILE, dest.getAbsolutePath()).apply();
        Preference pref = findPreference(KEY_NIGHT_STYLE_FILE);
        if (pref != null) {
            pref.setSummary(getResources().getString(R.string.setting_night_style_file_selected, FILE_NAME_NIGHT_STYLE));
        }
        GoUtils.DisplayToast(ctx, getResources().getString(R.string.setting_night_style_file_copied));
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        // Load the preferences from an XML resource
        addPreferencesFromResource(R.xml.preferences_main);

        ListPreference pfJoystick = findPreference("setting_joystick_type");
        if (pfJoystick != null) {
            // 使用自定义 SummaryProvider；非法 SP 值时 getEntry() 可能为 null，兜底空串
            pfJoystick.setSummaryProvider((Preference.SummaryProvider<ListPreference>) preference -> {
                CharSequence entry = preference.getEntry();
                return entry == null ? "" : entry;
            });
            pfJoystick.setOnPreferenceChangeListener((preference, newValue) -> !newValue.toString().trim().isEmpty());
        }

        EditTextPreference pfWalkCadence = findPreference("setting_walk_cadence");
        setupIntegerEditTextPreference(pfWalkCadence);

        EditTextPreference pfWalkStride = findPreference("setting_walk_stride");
        setupDecimalEditTextPreference(pfWalkStride);

        EditTextPreference pfRunCadence = findPreference("setting_run_cadence");
        setupIntegerEditTextPreference(pfRunCadence);

        EditTextPreference pfRunStride = findPreference("setting_run_stride");
        setupDecimalEditTextPreference(pfRunStride);

        EditTextPreference pfBike = findPreference("setting_bike");
        setupDecimalEditTextPreference(pfBike);

        EditTextPreference pfAltitude = findPreference("setting_altitude");
        setupDecimalEditTextPreference(pfAltitude);

        EditTextPreference pfLatOffset = findPreference("setting_lat_max_offset");
        setupDecimalEditTextPreference(pfLatOffset);

        EditTextPreference pfLonOffset = findPreference("setting_lon_max_offset");
        setupDecimalEditTextPreference(pfLonOffset);

        SwitchPreferenceCompat pLog = findPreference("setting_log_off");
        if (pLog != null) {
            pLog.setOnPreferenceChangeListener((preference, newValue) -> {
                if(((SwitchPreferenceCompat) preference).isChecked() != (Boolean) newValue) {
                    XLog.d(preference.getKey() + newValue);

                    if (Boolean.parseBoolean(newValue.toString())) {
                        XLog.d("on");
                    } else {
                        XLog.d("off");
                    }
                    return true;
                } else {
                    return false;
                }
            });
        }

        EditTextPreference pfPosHisValid = findPreference("setting_history_expiration");
        setupDecimalEditTextPreference(pfPosHisValid);

        // ==== 深色化新增视觉项：移动方向 / 定位精度 / 更新间隔 / 显示悬浮摇杆 ====
        // （P0 负责深色展示与 SharedPreferences 存储，ServiceGo 联动列 P1）
        ListPreference pfDirection = findPreference("setting_move_direction");
        if (pfDirection != null) {
            pfDirection.setSummaryProvider((Preference.SummaryProvider<ListPreference>) preference -> {
                CharSequence entry = preference.getEntry();
                return entry == null
                        ? getResources().getString(R.string.setting_move_direction_default)
                        : entry;
            });
            pfDirection.setOnPreferenceChangeListener((preference, newValue) -> !newValue.toString().trim().isEmpty());
        }

        EditTextPreference pfAccuracy = findPreference("setting_location_accuracy");
        setupDecimalEditTextPreference(pfAccuracy);

        EditTextPreference pfInterval = findPreference("setting_update_interval");
        setupDecimalEditTextPreference(pfInterval);

        // 速度平滑波动：幅度 0~40(%)、周期 100~500(米)，边界卡死防止调成「过山车」
        setupRangedDecimalPreference(findPreference("setting_speed_wave_amplitude"), 0.0D, 40.0D);
        setupRangedDecimalPreference(findPreference("setting_speed_wave_period"), 100.0D, 500.0D);

        // 定位高级参数：垂直精度 / 网络精度 / 卫星范围 / 速度精度因子
        setupDecimalEditTextPreference(findPreference("setting_gps_vertical_accuracy"));
        setupDecimalEditTextPreference(findPreference("setting_network_accuracy"));
        setupSatellitesRangePreference(findPreference("setting_satellites_range"));
        setupDecimalEditTextPreference(findPreference("setting_speed_accuracy"));

        SwitchPreferenceCompat pJoystickShow = findPreference("setting_joystick_show");
        if (pJoystickShow != null) {
            pJoystickShow.setOnPreferenceChangeListener((preference, newValue) -> true);
        }

        // 夜间地图样式 ID：明文显示当前值，方便随时复制/更换
        EditTextPreference pfNightStyleId = findPreference("setting_night_style_id");
        if (pfNightStyleId != null) {
            pfNightStyleId.setSummaryProvider((Preference.SummaryProvider<EditTextPreference>) EditTextPreference::getText);
        }

        // 本地夜间样式文件：单击选择 .sty；长按清除、恢复用在线样式 ID
        Preference pfNightStyleFile = findPreference(KEY_NIGHT_STYLE_FILE);
        if (pfNightStyleFile != null) {
            SharedPreferences sp = androidx.preference.PreferenceManager.getDefaultSharedPreferences(requireContext());
            String savedPath = sp.getString(KEY_NIGHT_STYLE_FILE, "");
            File savedFile = (savedPath == null || savedPath.isEmpty()) ? null : new File(savedPath);
            boolean hasFile = savedFile != null && savedFile.exists();
            pfNightStyleFile.setSummary(hasFile
                    ? getResources().getString(R.string.setting_night_style_file_selected, FILE_NAME_NIGHT_STYLE)
                    : getResources().getString(R.string.setting_night_style_file_none));
            // 文件已不存在时清理 SP 残留
            if (!hasFile && savedFile != null) {
                sp.edit().remove(KEY_NIGHT_STYLE_FILE).apply();
            }
            pfNightStyleFile.setOnPreferenceClickListener(preference -> {
                pickStyleLauncher.launch(new String[]{"*/*"});
                return true;
            });

            // 清除本地样式文件：恢复用在线样式 ID
            Preference pfClearFile = findPreference("setting_night_style_file_clear");
            if (pfClearFile != null) {
                pfClearFile.setOnPreferenceClickListener(preference -> {
                    sp.edit().remove(KEY_NIGHT_STYLE_FILE).apply();
                    File old = new File(requireContext().getFilesDir(), FILE_NAME_NIGHT_STYLE);
                    if (old.exists()) {
                        old.delete();
                    }
                    pfNightStyleFile.setSummary(getResources().getString(R.string.setting_night_style_file_none));
                    GoUtils.DisplayToast(getContext(), getResources().getString(R.string.setting_night_style_file_clear));
                    return true;
                });
            }
        }

        // 地图密钥输入框：输入后显示"已设置/未设置"，避免明文暴露密钥
        // 以下 4 项 SummaryProvider 是上一轮成果，一行未改
        String[] mapKeyPrefs = {"setting_map_key", "setting_map_safe_code", "setting_amap_key", "setting_tencent_key"};
        for (String key : mapKeyPrefs) {
            EditTextPreference pref = findPreference(key);
            if (pref != null) {
                pref.setSummaryProvider(p -> {
                    String v = ((EditTextPreference) p).getText();
                    return (v == null || v.trim().isEmpty()) ? "未设置（使用内置值）" : "已设置 ✓";
                });
            }
        }

        // 设置版本号
        String verName;
        verName = GoUtils.getVersionName(FragmentSettings.this.getContext());
        Preference pfVersion = findPreference("setting_version");
        if (pfVersion != null) {
            pfVersion.setSummary(verName);
        }

        applyV2PreferenceLayouts();
    }

    /** 方案 2：把每个分组渲染成一张白卡（首行圆上角、末行圆下角），只换 layout，不动 key 与逻辑。 */
    private void applyV2PreferenceLayouts() {
        PreferenceScreen screen = getPreferenceScreen();
        if (screen == null) {
            return;
        }
        for (int i = 0; i < screen.getPreferenceCount(); i++) {
            Preference pref = screen.getPreference(i);
            if (pref instanceof PreferenceCategory) {
                pref.setLayoutResource(R.layout.pref_v2_category);
                styleGroup((PreferenceGroup) pref);
            }
        }
    }

    private void styleGroup(PreferenceGroup group) {
        int count = group.getPreferenceCount();
        for (int j = 0; j < count; j++) {
            Preference child = group.getPreference(j);
            boolean isSwitch = child instanceof SwitchPreferenceCompat;
            int layout;
            if (count == 1) {
                layout = isSwitch ? R.layout.pref_v2_switch_single : R.layout.pref_v2_row_single;
            } else if (j == 0) {
                layout = isSwitch ? R.layout.pref_v2_switch_top : R.layout.pref_v2_row_top;
            } else if (j == count - 1) {
                layout = isSwitch ? R.layout.pref_v2_switch_bottom : R.layout.pref_v2_row_bottom;
            } else {
                layout = isSwitch ? R.layout.pref_v2_switch_mid : R.layout.pref_v2_row_mid;
            }
            child.setLayoutResource(layout);
        }
    }
}