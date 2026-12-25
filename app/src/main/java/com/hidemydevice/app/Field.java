package com.hidemydevice.app;

import android.text.InputType;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.TimeZone;
import java.util.regex.Pattern;

/** Every id the module can spoof. An empty stored value means "leave the real value alone". */
enum Field {
    IMEI(Category.DEVICE, "imei", "IMEI", "15 位数字", "\\d{15}", InputType.TYPE_CLASS_NUMBER),
    HARDWARE_ID(Category.DEVICE, "serial", "硬件 ID（序列号）", "6-20 位字母或数字", "[A-Za-z0-9]{6,20}", Field.TEXT),
    ANDROID_ID(Category.DEVICE, "android_id", "Android ID", "16 位十六进制字符", "[0-9a-fA-F]{16}", Field.TEXT),
    ADVERTISING_ID(Category.DEVICE, "advertising_id", "广告 ID", "UUID, e.g. 38400000-8cf0-11bd-b23e-10b96e40000d",
            "[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}", Field.TEXT),
    MEDIA_DRM(Category.DEVICE, "media_drm", "MediaDrm ID", "16-64 位十六进制字符（偶数长度）", "([0-9a-fA-F]{2}){8,32}", Field.TEXT),

    BRAND(Category.MODEL, "brand", "设备品牌", "最多 32 个字符", ".{1,32}", Field.TEXT),
    MANUFACTURER(Category.MODEL, "manufacturer", "设备制造商", "最多 32 个字符", ".{1,32}", Field.TEXT),
    MODEL(Category.MODEL, "model", "设备型号", "最多 32 个字符", ".{1,32}", Field.TEXT),
    // A spoofed model that leaves these at the real values contradicts itself: anything comparing
    // MODEL against FINGERPRINT or ro.product.* sees an emulator wearing a phone's name.
    DEVICE(Category.MODEL, "device", "设备代号", "e.g. panther", Field.BUILD_TOKEN, Field.TEXT),
    PRODUCT(Category.MODEL, "product", "产品名称", "e.g. panther", Field.BUILD_TOKEN, Field.TEXT),
    BOARD(Category.MODEL, "board", "主板", "e.g. panther", Field.BUILD_TOKEN, Field.TEXT),
    HARDWARE(Category.MODEL, "hardware", "硬件", "e.g. panther or qcom", Field.BUILD_TOKEN, Field.TEXT),
    BOOTLOADER(Category.MODEL, "bootloader", "Bootloader", "最多 32 个字符", "[A-Za-z0-9_.:+-]{1,32}", Field.TEXT),
    BUILD_ID(Category.MODEL, "build_id", "Build ID", "e.g. AP2A.240905.003", "[A-Za-z0-9._-]{1,32}", Field.TEXT),
    BUILD_INCREMENTAL(Category.MODEL, "build_incremental", "Build Incremental", "e.g. 12231197", "[A-Za-z0-9._-]{1,48}", Field.TEXT),
    SECURITY_PATCH(Category.MODEL, "security_patch", "安全补丁", "YYYY-MM-DD", "\\d{4}-\\d{2}-\\d{2}", Field.TEXT),
    FINGERPRINT(Category.MODEL, "fingerprint", "Build Fingerprint", "brand/product/device:release/id/incremental:type/tags",
            "[A-Za-z0-9._/:+-]{10,160}", Field.TEXT),

    WIFI_MAC(Category.NETWORK, "wifi_mac", "MAC 地址", "aa:bb:cc:dd:ee:ff", Field.MAC, Field.TEXT),
    BSSID(Category.NETWORK, "bssid", "MAC BSSID", "aa:bb:cc:dd:ee:ff", Field.MAC, Field.TEXT),
    SSID(Category.NETWORK, "ssid", "MAC SSID", "Wi-Fi 网络名称，最多 32 个字符", ".{1,32}", Field.TEXT),
    BT_MAC(Category.NETWORK, "bt_mac", "蓝牙 MAC", "AA:BB:CC:DD:EE:FF", Field.MAC, Field.TEXT),

    SIM_SERIAL(Category.SIM, "sim_serial", "SIM 序列号（ICCID）", "18-20 位数字", "\\d{18,20}", InputType.TYPE_CLASS_NUMBER),
    SUB_ID(Category.SIM, "sub_id", "SIM 订户 ID（IMSI）", "14-15 位数字", "\\d{14,15}", InputType.TYPE_CLASS_NUMBER),
    MOBILE_NO(Category.SIM, "mobile_no", "手机号码", "6-15 位数字，可带 + 前缀", "\\+?\\d{6,15}", InputType.TYPE_CLASS_PHONE),
    SIM_OPERATOR(Category.SIM, "sim_operator", "SIM Operator (MCC+MNC)", "5-6 digits", "\\d{5,6}", InputType.TYPE_CLASS_NUMBER),
    SIM_OPERATOR_NAME(Category.SIM, "sim_operator_name", "SIM 运营商名称", "最多 32 个字符", ".{1,32}", Field.TEXT),
    SIM_COUNTRY(Category.SIM, "sim_country", "SIM 国家", "2 位 ISO 代码，如 jp", "[a-z]{2}", Field.TEXT),

    TIMEZONE(Category.LOCATION_GEO, Prefs.SPOOF_TIMEZONE, "时区", "时区 ID，如 Asia/Tokyo", "[A-Za-z0-9_+/-]{3,40}", Field.TEXT),
    REGION(Category.LOCATION_GEO, Prefs.SPOOF_REGION, "地区 / 国家", "2 位 ISO 代码，如 JP", "[A-Za-z]{2}", Field.TEXT),
    LATITUDE(Category.LOCATION_GEO, Prefs.SPOOF_LATITUDE, "GPS 纬度", "-90 to 90, e.g. 40.7128", "-?\\d{1,3}(\\.\\d{1,8})?", Field.COORDINATE),
    LONGITUDE(Category.LOCATION_GEO, Prefs.SPOOF_LONGITUDE, "GPS 经度", "-180 to 180, e.g. -74.0060", "-?\\d{1,3}(\\.\\d{1,8})?", Field.COORDINATE),

    // Everything below is configuration rather than an identifier: "Random all" and
    // "new values every launch" leave it alone, so a proxy or a hide list keeps working.
    DEFAULT_KEYBOARD_ID(Category.KEYBOARD_APP, Prefs.DEFAULT_KEYBOARD_ID, "虚拟默认键盘 ID",
            "e.g. com.google.android.inputmethod.latin/.LatinIME", ".{3,100}", Field.TEXT, Field.CONFIG),
    HIDDEN_KEYBOARDS(Category.KEYBOARD_APP, Prefs.HIDDEN_KEYBOARDS, "隐藏可疑键盘",
            "Comma-separated package names", ".*", Field.TEXT, Field.CONFIG),

    HIDDEN_APPS(Category.SYSTEM_PRIVACY, Prefs.HIDDEN_APPS, "隐藏已安装应用",
            "Comma-separated package names", ".*", Field.TEXT, Field.CONFIG),

    VIRTUAL_GMAIL(Category.PROXIES_ACCOUNTS, Prefs.VIRTUAL_GMAIL_ACCOUNTS, "虚拟 Gmail 账号",
            "以逗号分隔的邮箱地址", ".*", Field.TEXT, Field.CONFIG),
    PROXY_HOST(Category.PROXIES_ACCOUNTS, Prefs.PROXY_HOST, "代理主机 / IP",
            "e.g. 192.168.1.100", "[A-Za-z0-9.:_-]{3,100}", Field.TEXT, Field.CONFIG),
    PROXY_PORT(Category.PROXIES_ACCOUNTS, Prefs.PROXY_PORT, "代理端口",
            "1-65535", "\\d{1,5}", InputType.TYPE_CLASS_NUMBER, Field.CONFIG),
    PROXY_TYPE(Category.PROXIES_ACCOUNTS, Prefs.PROXY_TYPE, "代理类型",
            "HTTP or SOCKS", "(?i)(http|socks)", Field.TEXT, Field.CONFIG);

    private static final int TEXT = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
    private static final int COORDINATE = InputType.TYPE_CLASS_NUMBER
            | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED;
    private static final String MAC = "([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}";
    private static final String BUILD_TOKEN = "[A-Za-z0-9_+.-]{1,32}";
    private static final boolean CONFIG = false;

    final Category category;
    final String key;
    final String title;
    final String hint;
    final int inputType;
    /** Whether bulk randomising ("Random all", "new values every launch") may touch this field. */
    final boolean randomizable;
    private final Pattern pattern;

    Field(Category category, String key, String title, String hint, String regex, int inputType) {
        this(category, key, title, hint, regex, inputType, true);
    }

    Field(Category category, String key, String title, String hint, String regex, int inputType,
            boolean randomizable) {
        this.category = category;
        this.key = key;
        this.title = title;
        this.hint = hint;
        this.inputType = inputType;
        this.randomizable = randomizable;
        this.pattern = Pattern.compile(regex);
    }

    boolean isValid(String value) {
        if (!pattern.matcher(value).matches()) {
            return false;
        }
        switch (this) {
            // A regex cannot tell "America/New_York" from "Atlantis/Nowhere", and an unknown zone
            // id silently resolves to GMT, so check it against the ones the platform knows.
            case TIMEZONE:
                return Zones.IDS.contains(value);
            case LATITUDE:
                return inRange(value, 90);
            case LONGITUDE:
                return inRange(value, 180);
            case PROXY_PORT:
                int port = Integer.parseInt(value);
                return port >= 1 && port <= 65535;
            default:
                return true;
        }
    }

    private static boolean inRange(String value, double limit) {
        try {
            double degrees = Double.parseDouble(value);
            return !Double.isNaN(degrees) && Math.abs(degrees) <= limit;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** Built on first use - {@link TimeZone#getAvailableIDs()} allocates several hundred strings. */
    private static final class Zones {
        static final Set<String> IDS = new HashSet<>(Arrays.asList(TimeZone.getAvailableIDs()));
    }
}
