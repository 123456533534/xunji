package com.xxxxy.pro.util;

/**
 * 设备自检页用的轻量状态缓存。
 *
 * <p>只缓存「最近一次」事件，进程内可见即可，不持久化、不写盘：
 * 服务断连原因与百度定位诊断回调原本只写日志，没有留存，出问题时无法回看。
 * 这里在回调发生时记一笔，自检页打开时读出来展示，做到「说得清」而非「绕过」。</p>
 */
public final class DiagnosticState {

    private static final Object LOCK = new Object();
    private static String sLastServiceDisconnect = "尚无记录";
    private static String sLastBaiduDiagnostic = "尚无记录";

    private DiagnosticState() {
    }

    /** 服务意外断开时由 MainActivity.onServiceDisconnected 调用。 */
    public static void recordServiceDisconnect(String detail) {
        synchronized (LOCK) {
            sLastServiceDisconnect = detail == null ? "服务断开（无详情）" : detail;
        }
    }

    /** 百度定位诊断回调发生时调用，保存原始诊断文字。 */
    public static void recordBaiduDiagnostic(int locType, int diagnosticType, String message) {
        synchronized (LOCK) {
            sLastBaiduDiagnostic = "locType=" + locType + ", type=" + diagnosticType
                    + ", " + (message == null ? "无详情" : message);
        }
    }

    public static String getLastServiceDisconnect() {
        synchronized (LOCK) {
            return sLastServiceDisconnect;
        }
    }

    public static String getLastBaiduDiagnostic() {
        synchronized (LOCK) {
            return sLastBaiduDiagnostic;
        }
    }
}
