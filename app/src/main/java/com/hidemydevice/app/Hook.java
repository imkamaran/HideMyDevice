package com.hidemydevice.app;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.bluetooth.BluetoothAdapter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.ComponentInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.content.pm.ResolveInfo;
import android.content.pm.VersionedPackage;
import android.content.res.Configuration;
import android.hardware.Sensor;
import android.location.Location;
import android.location.LocationManager;
import android.media.MediaDrm;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.LocaleList;
import android.os.SystemClock;
import android.provider.Settings;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.util.Log;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import androidx.annotation.NonNull;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * libxposed API 101/102 entry point (see {@code META-INF/xposed/java_init.list}).
 * Runs inside every app selected in the module scope.
 */
public class Hook extends XposedModule {
    private static final String TAG = "HideMyDevice";
    private static final String ADVERTISING_INFO_CLASS =
            "com.google.android.gms.ads.identifier.AdvertisingIdClient$Info";
    private static final String PACKAGE_MANAGER_CLASS = "android.app.ApplicationPackageManager";
    private static final String PLAY_STORE = "com.android.vending";

    private static final AtomicBoolean installed = new AtomicBoolean();

    public Hook() {
    }

    @Override
    public void onPackageReady(@NonNull PackageReadyParam param) {
        String packageName = param.getPackageName();
        if (Prefs.PACKAGE.equals(packageName) || "android".equals(packageName)) {
            return;
        }
        if (!installed.compareAndSet(false, true)) {
            return;
        }

        if ((getFrameworkProperties() & XposedInterface.PROP_CAP_REMOTE) == 0) {
            logMsg("framework does not support remote preferences; skipping " + packageName);
            return;
        }
        SharedPreferences prefs;
        try {
            prefs = getRemotePreferences(Prefs.NAME);
        } catch (Throwable t) {
            logMsg("cannot read remote preferences in " + packageName + ": " + t);
            return;
        }
        if (!prefs.getBoolean(Prefs.ENABLED, true)) {
            return;
        }

        Map<Field, String> values = load(prefs);

        // Every hook installer below swallows its own failures: one unsupported API on one Android
        // version must not stop the rest of the module from being applied.
        hookTelephony(values);
        hookBuild(values);
        hookNetwork(values);
        hookSettings(values);
        hookMediaDrm(values);
        hookAdvertisingId(values, param.getClassLoader());

        hookVpnHiding(prefs);
        hookDeveloperMode(prefs);
        Set<String> hiddenApps = hookHiddenApps(values);
        hookPlayStoreInstaller(prefs, hiddenApps);
        hookKeyboards(values);
        hookLanScan(prefs, values);
        hookWifiScans(prefs);
        hookGeoLocationTimezone(values);
        hookAccounts(values);
        hookSensors(prefs);
        hookProxy(prefs, values);
    }

    private void logMsg(String message) {
        log(Log.INFO, TAG, message);
    }

    private static Map<Field, String> load(SharedPreferences prefs) {
        Map<Field, String> fresh =
                prefs.getBoolean(Prefs.RANDOM_EACH_LAUNCH, false) ? Randomizer.all() : null;
        Map<Field, String> values = new EnumMap<>(Field.class);
        for (Field field : Field.values()) {
            String value = Prefs.string(prefs, field.key);
            if (value.isEmpty()) {
                continue;
            }
            // Randomising per launch only applies to identifiers. A re-rolled proxy address or
            // hide list would just break the feature the user configured.
            String replacement = fresh != null && field.randomizable ? fresh.get(field) : null;
            values.put(field, replacement != null ? replacement : value);
        }
        return values;
    }

    private void hookTelephony(Map<Field, String> v) {
        Class<?> tm = TelephonyManager.class;
        constant(tm, "getDeviceId", v.get(Field.IMEI));
        constant(tm, "getImei", v.get(Field.IMEI));

        constant(tm, "getSimSerialNumber", v.get(Field.SIM_SERIAL));
        constant(SubscriptionInfo.class, "getIccId", v.get(Field.SIM_SERIAL));

        constant(tm, "getSubscriberId", v.get(Field.SUB_ID));

        constant(tm, "getLine1Number", v.get(Field.MOBILE_NO));
        constant(SubscriptionInfo.class, "getNumber", v.get(Field.MOBILE_NO));
        constant(SubscriptionManager.class, "getPhoneNumber", v.get(Field.MOBILE_NO));

        constant(tm, "getSimOperator", v.get(Field.SIM_OPERATOR));
        constant(tm, "getSimOperatorNumeric", v.get(Field.SIM_OPERATOR));
        constant(tm, "getNetworkOperator", v.get(Field.SIM_OPERATOR));
        constant(tm, "getNetworkOperatorForPhone", v.get(Field.SIM_OPERATOR));

        constant(tm, "getSimOperatorName", v.get(Field.SIM_OPERATOR_NAME));
        constant(tm, "getNetworkOperatorName", v.get(Field.SIM_OPERATOR_NAME));
        constant(tm, "getSimCarrierIdName", v.get(Field.SIM_OPERATOR_NAME));
        constant(tm, "getSimSpecificCarrierIdName", v.get(Field.SIM_OPERATOR_NAME));
        constant(SubscriptionInfo.class, "getCarrierName", v.get(Field.SIM_OPERATOR_NAME));
        constant(SubscriptionInfo.class, "getDisplayName", v.get(Field.SIM_OPERATOR_NAME));

        constant(SubscriptionInfo.class, "getCountryIso", v.get(Field.SIM_COUNTRY));
        constant(tm, "getSimCountryIso", v.get(Field.SIM_COUNTRY));
        constant(tm, "getSimCountryIsoForPhone", v.get(Field.SIM_COUNTRY));
        constant(tm, "getNetworkCountryIso", v.get(Field.SIM_COUNTRY));
        constant(tm, "getNetworkCountryIsoForPhone", v.get(Field.SIM_COUNTRY));
    }

    private void hookBuild(Map<Field, String> v) {
        setBuildField("BRAND", v.get(Field.BRAND));
        setBuildField("MANUFACTURER", v.get(Field.MANUFACTURER));
        setBuildField("MODEL", v.get(Field.MODEL));
        setBuildField("DEVICE", v.get(Field.DEVICE));
        setBuildField("PRODUCT", v.get(Field.PRODUCT));
        setBuildField("BOARD", v.get(Field.BOARD));
        setBuildField("HARDWARE", v.get(Field.HARDWARE));
        setBuildField("BOOTLOADER", v.get(Field.BOOTLOADER));
        String buildId = v.get(Field.BUILD_ID);
        setBuildField("ID", buildId);
        setBuildField("DISPLAY", buildId);
        setBuildField("FINGERPRINT", v.get(Field.FINGERPRINT));
        setVersionField("INCREMENTAL", v.get(Field.BUILD_INCREMENTAL));
        setVersionField("SECURITY_PATCH", v.get(Field.SECURITY_PATCH));

        String serial = v.get(Field.HARDWARE_ID);
        if (serial != null) {
            setBuildField("SERIAL", serial);
            constant(Build.class, "getSerial", serial);
        }
        hookSystemProperties(v, serial);
    }

    private void hookSystemProperties(Map<Field, String> v, String serial) {
        Map<String, String> exact = new HashMap<>();
        Map<String, String> productSuffix = new HashMap<>();

        put(productSuffix, "brand", v.get(Field.BRAND));
        put(productSuffix, "manufacturer", v.get(Field.MANUFACTURER));
        put(productSuffix, "model", v.get(Field.MODEL));
        put(productSuffix, "device", v.get(Field.DEVICE));
        put(productSuffix, "name", v.get(Field.PRODUCT));
        put(productSuffix, "board", v.get(Field.BOARD));

        put(exact, "ro.product.board", v.get(Field.BOARD));
        put(exact, "ro.board.platform", v.get(Field.BOARD));
        put(exact, "ro.hardware", v.get(Field.HARDWARE));
        put(exact, "ro.boot.hardware", v.get(Field.HARDWARE));
        put(exact, "ro.bootloader", v.get(Field.BOOTLOADER));
        put(exact, "ro.boot.bootloader", v.get(Field.BOOTLOADER));
        String buildId = v.get(Field.BUILD_ID);
        if (buildId != null) {
            for (String key : new String[]{"ro.build.id", "ro.build.display.id",
                    "ro.system.build.id", "ro.vendor.build.id", "ro.odm.build.id",
                    "ro.product.build.id", "ro.bootimage.build.id"}) {
                exact.put(key, buildId);
            }
        }
        String incremental = v.get(Field.BUILD_INCREMENTAL);
        if (incremental != null) {
            for (String key : new String[]{"ro.build.version.incremental",
                    "ro.system.build.version.incremental", "ro.vendor.build.version.incremental",
                    "ro.odm.build.version.incremental", "ro.product.build.version.incremental"}) {
                exact.put(key, incremental);
            }
        }
        String patch = v.get(Field.SECURITY_PATCH);
        if (patch != null) {
            for (String key : new String[]{"ro.build.version.security_patch",
                    "ro.system.build.version.security_patch", "ro.vendor.build.version.security_patch",
                    "ro.odm.build.version.security_patch"}) {
                exact.put(key, patch);
            }
        }
        put(exact, "ro.serialno", serial);
        put(exact, "ro.boot.serialno", serial);

        String fingerprint = v.get(Field.FINGERPRINT);
        if (fingerprint != null) {
            for (String key : new String[]{"ro.build.fingerprint", "ro.vendor.build.fingerprint",
                    "ro.system.build.fingerprint", "ro.odm.build.fingerprint",
                    "ro.product.build.fingerprint", "ro.bootimage.build.fingerprint"}) {
                exact.put(key, fingerprint);
            }
        }
        if (exact.isEmpty() && productSuffix.isEmpty()) {
            return;
        }

        Class<?> systemProperties = findClassIfExists("android.os.SystemProperties", null);
        if (systemProperties == null) {
            logMsg("no android.os.SystemProperties");
            return;
        }
        hookAll(systemProperties, "get", chain -> {
            if (!chain.getArgs().isEmpty() && chain.getArg(0) instanceof String key) {
                String value = exact.get(key);
                if (value == null && key.startsWith("ro.product.")) {
                    value = productSuffix.get(key.substring(key.lastIndexOf('.') + 1));
                }
                if (value != null) {
                    return value;
                }
            }
            return chain.proceed();
        });
    }

    private static void put(Map<String, String> target, String key, String value) {
        if (value != null) {
            target.put(key, value);
        }
    }

    private void setVersionField(String name, String value) {
        if (value == null) {
            return;
        }
        setStaticField(Build.VERSION.class, name, value);
    }

    private void setBuildField(String name, String value) {
        if (value == null) {
            return;
        }
        setStaticField(Build.class, name, value);
    }

    private void hookNetwork(Map<Field, String> v) {
        constant(WifiInfo.class, "getMacAddress", v.get(Field.WIFI_MAC));
        constant(WifiInfo.class, "getBSSID", v.get(Field.BSSID));
        String ssid = v.get(Field.SSID);
        constant(WifiInfo.class, "getSSID", ssid == null ? null : "\"" + ssid + "\"");
        constant(BluetoothAdapter.class, "getAddress", v.get(Field.BT_MAC));

        byte[] wifiMac = macBytes(v.get(Field.WIFI_MAC));
        if (wifiMac != null) {
            hookAll(NetworkInterface.class, "getHardwareAddress", chain -> {
                Object self = chain.getThisObject();
                if (self instanceof NetworkInterface ni && "wlan0".equals(ni.getName())) {
                    return wifiMac.clone();
                }
                return chain.proceed();
            });
        }
    }

    private void hookSettings(Map<Field, String> v) {
        String androidId = v.get(Field.ANDROID_ID);
        String btMac = v.get(Field.BT_MAC);
        String defaultIme = v.get(Field.DEFAULT_KEYBOARD_ID);

        Hooker hooker = chain -> {
            if (chain.getArgs().size() >= 2) {
                Object name = chain.getArg(1);
                if (androidId != null && Settings.Secure.ANDROID_ID.equals(name)) {
                    return androidId;
                } else if (btMac != null && "bluetooth_address".equals(name)) {
                    return btMac;
                } else if (defaultIme != null && Settings.Secure.DEFAULT_INPUT_METHOD.equals(name)) {
                    return defaultIme;
                }
            }
            return chain.proceed();
        };

        if (hookAll(Settings.Secure.class, "getStringForUser", hooker) == 0) {
            hookAll(Settings.Secure.class, "getString", hooker);
        }
    }

    private void hookMediaDrm(Map<Field, String> v) {
        byte[] id = hexBytes(v.get(Field.MEDIA_DRM));
        if (id == null) {
            return;
        }
        hookAll(MediaDrm.class, "getPropertyByteArray", chain -> {
            if (!chain.getArgs().isEmpty()
                    && MediaDrm.PROPERTY_DEVICE_UNIQUE_ID.equals(chain.getArg(0))) {
                return id.clone();
            }
            return chain.proceed();
        });
    }

    private void hookAdvertisingId(Map<Field, String> v, ClassLoader appClassLoader) {
        String id = v.get(Field.ADVERTISING_ID);
        if (id == null) {
            return;
        }
        Class<?> info = findClassIfExists(ADVERTISING_INFO_CLASS, appClassLoader);
        if (info != null) {
            constant(info, "getId", id);
        }
    }

    private void hookVpnHiding(SharedPreferences prefs) {
        if (!prefs.getBoolean(Prefs.HIDE_VPN, false)) {
            return;
        }
        hookAll(ConnectivityManager.class, "getNetworkCapabilities", chain -> {
            Object result = chain.proceed();
            if (result instanceof NetworkCapabilities nc) {
                try {
                    callMethod(nc, "removeTransportType", int.class, NetworkCapabilities.TRANSPORT_VPN);
                    callMethod(nc, "addCapability", int.class, NetworkCapabilities.NET_CAPABILITY_NOT_VPN);
                } catch (Throwable ignored) {
                }
            }
            return result;
        });

        hookAll(NetworkInterface.class, "getNetworkInterfaces", chain -> {
            Object result = chain.proceed();
            if (result instanceof Enumeration<?> enumeration) {
                List<NetworkInterface> kept = new ArrayList<>();
                while (enumeration.hasMoreElements()) {
                    Object element = enumeration.nextElement();
                    if (element instanceof NetworkInterface ni && !isTunnel(ni.getName())) {
                        kept.add(ni);
                    }
                }
                return Collections.enumeration(kept);
            }
            return result;
        });
    }

    private static boolean isTunnel(String interfaceName) {
        if (interfaceName == null) {
            return false;
        }
        String name = interfaceName.toLowerCase(Locale.ROOT);
        return name.startsWith("tun") || name.startsWith("ppp")
                || name.startsWith("wg") || name.startsWith("tap");
    }

    private void hookDeveloperMode(SharedPreferences prefs) {
        if (!prefs.getBoolean(Prefs.HIDE_DEV_MODE, false)) {
            return;
        }
        Hooker hooker = chain -> {
            if (chain.getArgs().size() >= 2) {
                Object rawName = chain.getArg(1);
                if (rawName != null) {
                    String name = rawName.toString();
                    if (Settings.Global.DEVELOPMENT_SETTINGS_ENABLED.equals(name)
                            || Settings.Global.ADB_ENABLED.equals(name)
                            || "adb_wifi_enabled".equals(name)) {
                        String methodName = chain.getExecutable().getName();
                        return methodName.startsWith("getInt") ? (Object) 0 : "0";
                    }
                }
            }
            return chain.proceed();
        };
        hookAll(Settings.Global.class, "getInt", hooker);
        hookAll(Settings.Global.class, "getIntForUser", hooker);
        hookAll(Settings.Global.class, "getString", hooker);
        hookAll(Settings.Global.class, "getStringForUser", hooker);
    }

    private void hookPlayStoreInstaller(SharedPreferences prefs, Set<String> hiddenApps) {
        if (!prefs.getBoolean(Prefs.SPOOF_PLAY_STORE, false)) {
            return;
        }
        Class<?> pm = findClassIfExists(PACKAGE_MANAGER_CLASS, null);
        if (pm == null) {
            logMsg("no " + PACKAGE_MANAGER_CLASS);
            return;
        }
        hookAll(pm, "getInstallerPackageName", chain -> {
            if (!chain.getArgs().isEmpty() && hiddenApps.contains(packageNameOf(chain.getArg(0)))) {
                return chain.proceed();
            }
            return PLAY_STORE;
        });

        hookAll(pm, "getInstallSourceInfo", chain -> {
            if (!chain.getArgs().isEmpty() && hiddenApps.contains(packageNameOf(chain.getArg(0)))) {
                return chain.proceed();
            }
            Object info = chain.proceed();
            if (info != null) {
                for (String field : new String[]{
                        "mInitiatingPackageName", "mInstallingPackageName", "mOriginatingPackageName",
                        "mUpdateOwnerPackageName"}) {
                    setObjectFieldQuietly(info, field, PLAY_STORE);
                }
            }
            return info;
        });
    }

    private void hookKeyboards(Map<Field, String> v) {
        Set<String> hidden = csv(v.get(Field.HIDDEN_KEYBOARDS));
        if (hidden.isEmpty()) {
            return;
        }
        Hooker hooker = chain -> {
            Object result = chain.proceed();
            if (result instanceof List<?> list) {
                List<Object> kept = new ArrayList<>();
                for (Object item : list) {
                    if (item instanceof InputMethodInfo info
                            && !hidden.contains(info.getPackageName())) {
                        kept.add(info);
                    }
                }
                return kept;
            }
            return result;
        };
        hookAll(InputMethodManager.class, "getInputMethodList", hooker);
        hookAll(InputMethodManager.class, "getEnabledInputMethodList", hooker);
    }

    private void hookLanScan(SharedPreferences prefs, Map<Field, String> v) {
        if (!prefs.getBoolean(Prefs.SPOOF_LAN_SCAN, false)) {
            return;
        }
        boolean proxyEnabled = prefs.getBoolean(Prefs.PROXY_ENABLED, false);
        String proxyHost = proxyEnabled ? v.get(Field.PROXY_HOST) : null;
        int proxyPort = proxyEnabled ? parsePort(v.get(Field.PROXY_PORT)) : -1;

        hookAll(InetAddress.class, "isReachable", chain -> {
            Object self = chain.getThisObject();
            if (self instanceof InetAddress address && address.isSiteLocalAddress()
                    && !isConfiguredProxy(address, -1, proxyHost, proxyPort)) {
                return false;
            }
            return chain.proceed();
        });

        hookAll(Socket.class, "connect", chain -> {
            if (!chain.getArgs().isEmpty() && chain.getArg(0) instanceof InetSocketAddress target) {
                InetAddress address = target.getAddress();
                if (address != null && address.isSiteLocalAddress()
                        && !isConfiguredProxy(address, target.getPort(), proxyHost, proxyPort)) {
                    throw new SocketTimeoutException("Connection timed out");
                }
            }
            return chain.proceed();
        });
    }

    private static boolean isConfiguredProxy(InetAddress address, int port, String proxyHost, int proxyPort) {
        if (proxyHost == null) {
            return false;
        }
        if (port != -1 && port != proxyPort) {
            return false;
        }
        return proxyHost.equalsIgnoreCase(address.getHostAddress())
                || proxyHost.equalsIgnoreCase(address.getHostName());
    }

    private static int parsePort(String raw) {
        if (raw == null || raw.isEmpty()) {
            return 8080;
        }
        try {
            int port = Integer.parseInt(raw);
            return (port >= 1 && port <= 65535) ? port : 8080;
        } catch (NumberFormatException e) {
            return 8080;
        }
    }

    private void hookWifiScans(SharedPreferences prefs) {
        if (!prefs.getBoolean(Prefs.SPOOF_WIFI_SCANS, false)) {
            return;
        }
        hookAll(WifiManager.class, "getScanResults", chain -> new ArrayList<ScanResult>());
    }

    private void hookGeoLocationTimezone(Map<Field, String> v) {
        String zoneId = v.get(Field.TIMEZONE);
        if (zoneId != null) {
            TimeZone zone = TimeZone.getTimeZone(zoneId);
            if (!zone.getID().equalsIgnoreCase(zoneId)) {
                logMsg("unknown timezone " + zoneId);
            } else {
                try {
                    TimeZone.setDefault(zone);
                    hookAll(TimeZone.class, "getDefault", chain -> zone.clone());
                } catch (Throwable t) {
                    logMsg("hookTimezone: " + t);
                }
            }
        }

        hookRegion(v.get(Field.REGION));
        hookLocation(v.get(Field.LATITUDE), v.get(Field.LONGITUDE));
    }

    private void hookRegion(String region) {
        if (region == null) {
            return;
        }
        String country = region.toUpperCase(Locale.ROOT);
        AtomicReference<Locale[]> memo = new AtomicReference<>();
        hookAll(Locale.class, "getDefault", chain -> {
            Object result = chain.proceed();
            if (!(result instanceof Locale real) || country.equals(real.getCountry())) {
                return result;
            }
            Locale[] cached = memo.get();
            if (cached == null || cached[0] != real) {
                cached = new Locale[]{real, withRegion(real, country)};
                memo.set(cached);
            }
            return cached[1];
        });

        hookAll(Configuration.class, "getLocales", chain -> {
            Object result = chain.proceed();
            if (!(result instanceof LocaleList real) || real.isEmpty()) {
                return result;
            }
            boolean changed = false;
            Locale[] replaced = new Locale[real.size()];
            for (int i = 0; i < real.size(); i++) {
                Locale locale = real.get(i);
                if (locale != null && !country.equals(locale.getCountry())) {
                    replaced[i] = withRegion(locale, country);
                    changed = true;
                } else {
                    replaced[i] = locale;
                }
            }
            return changed ? new LocaleList(replaced) : real;
        });
    }

    private static Locale withRegion(Locale base, String country) {
        try {
            return new Locale.Builder().setLocale(base).setRegion(country).build();
        } catch (RuntimeException e) {
            return new Locale.Builder().setLanguage(base.getLanguage()).setRegion(country).build();
        }
    }

    private void hookLocation(String latitude, String longitude) {
        if (latitude == null || longitude == null) {
            if (latitude != null || longitude != null) {
                logMsg("latitude and longitude must both be set to spoof a position");
            }
            return;
        }
        final double lat;
        final double lng;
        try {
            lat = Double.parseDouble(latitude);
            lng = Double.parseDouble(longitude);
        } catch (NumberFormatException e) {
            logMsg("bad coordinates " + latitude + "," + longitude);
            return;
        }

        hookAll(Location.class, "getLatitude", chain -> lat);
        hookAll(Location.class, "getLongitude", chain -> lng);

        hookAll(LocationManager.class, "getLastKnownLocation", chain -> {
            Object result = chain.proceed();
            Location location;
            if (result instanceof Location existing) {
                location = existing;
            } else {
                String provider = (!chain.getArgs().isEmpty() && chain.getArg(0) instanceof String p)
                        ? p : LocationManager.GPS_PROVIDER;
                location = new Location(provider);
                location.setAccuracy(10f);
                location.setTime(System.currentTimeMillis());
                location.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
            }
            location.setLatitude(lat);
            location.setLongitude(lng);
            return location;
        });
    }

    private void hookAccounts(Map<Field, String> v) {
        Set<String> emails = csv(v.get(Field.VIRTUAL_GMAIL));
        if (emails.isEmpty()) {
            return;
        }
        final Account[] accounts;
        try {
            List<Account> list = new ArrayList<>();
            for (String email : emails) {
                list.add(new Account(email, "com.google"));
            }
            accounts = list.toArray(new Account[0]);
        } catch (Throwable t) {
            logMsg("hookAccounts: " + t);
            return;
        }

        hookAll(AccountManager.class, "getAccounts", chain -> accounts.clone());
        hookAll(AccountManager.class, "getAccountsByType", chain -> {
            if (!chain.getArgs().isEmpty() && "com.google".equals(chain.getArg(0))) {
                return accounts.clone();
            }
            return chain.proceed();
        });
    }

    private Set<String> hookHiddenApps(Map<Field, String> v) {
        Set<String> hidden = csv(v.get(Field.HIDDEN_APPS));
        hidden.add(Prefs.PACKAGE);

        Class<?> pm = findClassIfExists(PACKAGE_MANAGER_CLASS, null);
        if (pm == null) {
            logMsg("no " + PACKAGE_MANAGER_CLASS);
            return hidden;
        }

        Hooker notInstalled = chain -> {
            String pkg = !chain.getArgs().isEmpty() ? packageNameOf(chain.getArg(0)) : null;
            if (pkg != null && hidden.contains(pkg)) {
                throw new PackageManager.NameNotFoundException(pkg);
            }
            return chain.proceed();
        };
        hookAll(pm, "getPackageInfo", notInstalled);
        hookAll(pm, "getPackageInfoAsUser", notInstalled);
        hookAll(pm, "getApplicationInfo", notInstalled);
        hookAll(pm, "getApplicationInfoAsUser", notInstalled);
        hookAll(pm, "getPackageUid", notInstalled);
        hookAll(pm, "getPackageUidAsUser", notInstalled);
        hookAll(pm, "getPackageGids", notInstalled);

        Hooker noIntent = chain -> {
            String pkg = !chain.getArgs().isEmpty() ? packageNameOf(chain.getArg(0)) : null;
            if (pkg != null && hidden.contains(pkg)) {
                return null;
            }
            return chain.proceed();
        };
        hookAll(pm, "getLaunchIntentForPackage", noIntent);
        hookAll(pm, "getLeanbackLaunchIntentForPackage", noIntent);

        Hooker filterResolveInfo = chain -> {
            Object result = chain.proceed();
            if (result instanceof List<?> list) {
                List<Object> kept = new ArrayList<>();
                for (Object info : list) {
                    if (!hidden.contains(resolvedPackage(info))) {
                        kept.add(info);
                    }
                }
                return kept;
            } else if (result != null && hidden.contains(resolvedPackage(result))) {
                return null;
            }
            return result;
        };
        for (String name : new String[]{"queryIntentActivities", "queryIntentActivitiesAsUser",
                "queryIntentActivityOptions", "queryIntentServices", "queryIntentServicesAsUser",
                "queryBroadcastReceivers", "queryBroadcastReceiversAsUser",
                "queryContentProviders", "queryContentProvidersAsUser",
                "resolveActivity", "resolveActivityAsUser",
                "resolveService", "resolveServiceAsUser",
                "resolveContentProvider", "resolveContentProviderAsUser"}) {
            hookAll(pm, name, filterResolveInfo);
        }

        hookAll(pm, "getPackagesForUid", chain -> {
            Object result = chain.proceed();
            if (!(result instanceof String[] packages)) {
                return result;
            }
            List<String> kept = new ArrayList<>();
            for (String name : packages) {
                if (!hidden.contains(name)) {
                    kept.add(name);
                }
            }
            return kept.isEmpty() ? null : kept.toArray(new String[0]);
        });

        Hooker filterPackages = chain -> {
            Object result = chain.proceed();
            if (!(result instanceof List<?> list)) {
                return result;
            }
            List<Object> kept = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof PackageInfo info && !hidden.contains(info.packageName)) {
                    kept.add(info);
                }
            }
            return kept;
        };
        hookAll(pm, "getInstalledPackages", filterPackages);
        hookAll(pm, "getInstalledPackagesAsUser", filterPackages);

        Hooker filterApps = chain -> {
            Object result = chain.proceed();
            if (!(result instanceof List<?> list)) {
                return result;
            }
            List<Object> kept = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof ApplicationInfo info && !hidden.contains(info.packageName)) {
                    kept.add(info);
                }
            }
            return kept;
        };
        hookAll(pm, "getInstalledApplications", filterApps);
        hookAll(pm, "getInstalledApplicationsAsUser", filterApps);
        return hidden;
    }

    private static String packageNameOf(Object arg) {
        if (arg instanceof String name) {
            return name;
        }
        if (arg instanceof VersionedPackage vp) {
            return vp.getPackageName();
        }
        return null;
    }

    private void hookSensors(SharedPreferences prefs) {
        if (!prefs.getBoolean(Prefs.REALISTIC_SENSORS, false)) {
            return;
        }
        Class<?> queue = findClassIfExists(
                "android.hardware.SystemSensorManager$SensorEventQueue", null);
        if (queue == null) {
            logMsg("no SensorEventQueue");
            return;
        }
        Map<Integer, Boolean> skipHandles = new ConcurrentHashMap<>();
        hookAll(queue, "addSensorEvent", chain -> {
            if (!chain.getArgs().isEmpty() && chain.getArg(0) instanceof Sensor sensor) {
                try {
                    Object handleObj = callMethod(sensor, "getHandle");
                    if (handleObj instanceof Integer handle) {
                        skipHandles.put(handle, isDiscreteOrUnitSensor(sensor.getType()));
                    }
                } catch (Throwable ignored) {
                }
            }
            return chain.proceed();
        });
        hookAll(queue, "dispatchSensorEvent", chain -> {
            if (chain.getArgs().size() >= 2 && chain.getArg(1) instanceof float[] values) {
                if (!(chain.getArg(0) instanceof Integer handle
                        && Boolean.TRUE.equals(skipHandles.get(handle)))) {
                    ThreadLocalRandom random = ThreadLocalRandom.current();
                    for (int i = 0; i < values.length; i++) {
                        float value = values[i];
                        if (value != 0f && value != 1f
                                && !Float.isNaN(value) && !Float.isInfinite(value)) {
                            values[i] = value + (random.nextFloat() - 0.5f) * 0.02f;
                        }
                    }
                }
            }
            return chain.proceed();
        });
    }

    private static boolean isDiscreteOrUnitSensor(int type) {
        return switch (type) {
            case Sensor.TYPE_PROXIMITY,
                    Sensor.TYPE_STEP_COUNTER,
                    Sensor.TYPE_STEP_DETECTOR,
                    Sensor.TYPE_SIGNIFICANT_MOTION,
                    Sensor.TYPE_ROTATION_VECTOR,
                    Sensor.TYPE_GAME_ROTATION_VECTOR,
                    Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR,
                    Sensor.TYPE_STATIONARY_DETECT,
                    Sensor.TYPE_MOTION_DETECT,
                    Sensor.TYPE_LOW_LATENCY_OFFBODY_DETECT,
                    Sensor.TYPE_HINGE_ANGLE -> true;
            default -> false;
        };
    }

    private void hookProxy(SharedPreferences prefs, Map<Field, String> v) {
        if (!prefs.getBoolean(Prefs.PROXY_ENABLED, false)) {
            return;
        }
        String host = v.get(Field.PROXY_HOST);
        if (host == null) {
            logMsg("proxy enabled but no host set");
            return;
        }
        int port;
        try {
            port = Integer.parseInt(v.getOrDefault(Field.PROXY_PORT, "8080"));
        } catch (NumberFormatException e) {
            logMsg("bad proxy port: " + v.get(Field.PROXY_PORT));
            return;
        }

        Proxy.Type type = "SOCKS".equalsIgnoreCase(v.get(Field.PROXY_TYPE))
                ? Proxy.Type.SOCKS : Proxy.Type.HTTP;
        List<Proxy> proxy =
                Collections.singletonList(new Proxy(type, InetSocketAddress.createUnresolved(host, port)));

        try {
            ProxySelector selector = new ProxySelector() {
                @Override
                public List<Proxy> select(URI uri) {
                    return isLocal(uri) ? Collections.singletonList(Proxy.NO_PROXY) : proxy;
                }

                @Override
                public void connectFailed(URI uri, SocketAddress address, java.io.IOException failure) {
                    logMsg("proxy connect failed for " + uri + ": " + failure);
                }
            };
            ProxySelector.setDefault(selector);
            hookAll(ProxySelector.class, "getDefault", chain -> selector);
        } catch (Throwable t) {
            logMsg("hookProxy: " + t);
        }
    }

    static boolean isLocal(URI uri) {
        String rawHost = uri == null ? null : uri.getHost();
        if (rawHost == null || rawHost.isEmpty()) {
            return true;
        }
        String host = rawHost.toLowerCase(Locale.ROOT);
        if (host.startsWith("[") && host.endsWith("]") && host.length() > 2) {
            host = host.substring(1, host.length() - 1);
        }
        if ("localhost".equals(host) || host.endsWith(".local")) {
            return true;
        }
        if (isPrivateIpv4Literal(host)) {
            return true;
        }
        return "::1".equals(host) || "0:0:0:0:0:0:0:1".equals(host)
                || host.startsWith("fe80:")
                || (host.contains(":") && (host.startsWith("fc") || host.startsWith("fd")));
    }

    private static boolean isPrivateIpv4Literal(String host) {
        String[] parts = host.split("\\.");
        if (parts.length != 4) {
            return false;
        }
        int[] octets = new int[4];
        for (int i = 0; i < 4; i++) {
            if (parts[i].isEmpty() || parts[i].length() > 3) {
                return false;
            }
            for (int j = 0; j < parts[i].length(); j++) {
                if (!Character.isDigit(parts[i].charAt(j))) {
                    return false;
                }
            }
            int val = Integer.parseInt(parts[i]);
            if (val > 255) {
                return false;
            }
            octets[i] = val;
        }
        return octets[0] == 10
                || octets[0] == 127
                || (octets[0] == 192 && octets[1] == 168)
                || (octets[0] == 172 && octets[1] >= 16 && octets[1] <= 31)
                || (octets[0] == 169 && octets[1] == 254);
    }

    private static String resolvedPackage(Object info) {
        if (info instanceof ResolveInfo resolve) {
            if (resolve.activityInfo != null) {
                return resolve.activityInfo.packageName;
            }
            if (resolve.serviceInfo != null) {
                return resolve.serviceInfo.packageName;
            }
            if (resolve.providerInfo != null) {
                return resolve.providerInfo.packageName;
            }
        } else if (info instanceof ProviderInfo providerInfo) {
            return providerInfo.packageName;
        } else if (info instanceof ComponentInfo componentInfo) {
            return componentInfo.packageName;
        }
        return null;
    }

    private static Set<String> csv(String value) {
        Set<String> entries = new LinkedHashSet<>();
        if (value == null) {
            return entries;
        }
        for (String entry : value.split(",")) {
            String trimmed = entry.trim();
            if (!trimmed.isEmpty()) {
                entries.add(trimmed);
            }
        }
        return entries;
    }

    private void constant(Class<?> cls, String name, String value) {
        if (value == null) {
            return;
        }
        try {
            Hooker hooker = chain -> value;
            for (Method method : cls.getDeclaredMethods()) {
                Class<?> type = method.getReturnType();
                if (Objects.equals(method.getName(), name)
                        && (type == String.class || type == CharSequence.class)
                        && !Modifier.isAbstract(method.getModifiers())) {
                    hook(method).intercept(hooker);
                }
            }
        } catch (Throwable t) {
            logMsg(cls.getName() + "." + name + ": " + t);
        }
    }

    private int hookAll(Class<?> cls, String name, Hooker hooker) {
        int count = 0;
        try {
            for (Method method : cls.getDeclaredMethods()) {
                if (Objects.equals(method.getName(), name)
                        && !Modifier.isAbstract(method.getModifiers())) {
                    hook(method).intercept(hooker);
                    count++;
                }
            }
        } catch (Throwable t) {
            logMsg(cls.getName() + "." + name + ": " + t);
        }
        return count;
    }

    private static Class<?> findClassIfExists(String className, ClassLoader loader) {
        try {
            return loader != null
                    ? Class.forName(className, false, loader)
                    : Class.forName(className, false, Hook.class.getClassLoader());
        } catch (Throwable t) {
            try {
                return Class.forName(className);
            } catch (Throwable ignored) {
                return null;
            }
        }
    }

    private void setStaticField(Class<?> cls, String name, Object value) {
        try {
            java.lang.reflect.Field field = cls.getDeclaredField(name);
            field.setAccessible(true);
            field.set(null, value);
        } catch (Throwable t) {
            logMsg(cls.getName() + "." + name + ": " + t);
        }
    }

    private static void setObjectFieldQuietly(Object target, String name, Object value) {
        Class<?> cls = target.getClass();
        while (cls != null) {
            try {
                java.lang.reflect.Field field = cls.getDeclaredField(name);
                field.setAccessible(true);
                field.set(target, value);
                return;
            } catch (NoSuchFieldException ignored) {
                cls = cls.getSuperclass();
            } catch (Throwable ignored) {
                return;
            }
        }
    }

    private static Object callMethod(Object target, String name, Class<?> paramType, Object arg)
            throws Exception {
        Method method = target.getClass().getDeclaredMethod(name, paramType);
        method.setAccessible(true);
        return method.invoke(target, arg);
    }

    private static Object callMethod(Object target, String name) throws Exception {
        Method method = target.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        return method.invoke(target);
    }

    private static byte[] macBytes(String mac) {
        return mac == null ? null : hexBytes(mac.replace(":", ""));
    }

    private static byte[] hexBytes(String hex) {
        if (hex == null || hex.isEmpty() || hex.length() % 2 != 0) {
            return null;
        }
        byte[] bytes = new byte[hex.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            int hi = Character.digit(hex.charAt(2 * i), 16);
            int lo = Character.digit(hex.charAt(2 * i + 1), 16);
            if (hi < 0 || lo < 0) {
                return null;
            }
            bytes[i] = (byte) (hi << 4 | lo);
        }
        return bytes;
    }
}
