package com.hidemydevice.app;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import io.github.libxposed.service.XposedService;

public class MainActivity extends AppCompatActivity {
    private static final String BACKUP_FILE_NAME = "hide-my-device.json";
    private static final String BACKUP_PROFILES = "profiles";
    private static final int MAX_BACKUP_BYTES = 2 * 1024 * 1024;

    /** A global on/off switch: the view in the layout, its preference key, default and store. */
    private record Toggle(int viewId, String key, boolean defaultValue, boolean uiOnly) {
        Toggle(int viewId, String key, boolean defaultValue) {
            this(viewId, key, defaultValue, false);
        }
    }

    /**
     * Every switch on the screen, in layout order. Binding, refreshing, exporting and importing all
     * walk this one list, so a new toggle only has to be added here and to the layout.
     */
    private static final Toggle[] TOGGLES = {
            new Toggle(R.id.enabled, Prefs.ENABLED, true),
            new Toggle(R.id.random_each_launch, Prefs.RANDOM_EACH_LAUNCH, false),
            new Toggle(R.id.hide_vpn, Prefs.HIDE_VPN, false),
            new Toggle(R.id.hide_dev_mode, Prefs.HIDE_DEV_MODE, false),
            new Toggle(R.id.spoof_play_store, Prefs.SPOOF_PLAY_STORE, false),
            new Toggle(R.id.spoof_lan_scan, Prefs.SPOOF_LAN_SCAN, false),
            new Toggle(R.id.spoof_wifi_scans, Prefs.SPOOF_WIFI_SCANS, false),
            new Toggle(R.id.realistic_sensors, Prefs.REALISTIC_SENSORS, false),
            new Toggle(R.id.proxy_enabled, Prefs.PROXY_ENABLED, false),
            new Toggle(R.id.check_updates, Prefs.CHECK_UPDATES, true, true),
    };

    private final Map<Field, TextView> valueViews = new EnumMap<>(Field.class);
    private final MaterialSwitch[] switchViews = new MaterialSwitch[TOGGLES.length];

    private SharedPreferences prefs;
    private SharedPreferences localPrefs;
    private SharedPreferences uiPrefs;
    private ProfileManager profileManager;
    private boolean remoteActive;

    private final App.ServiceListener serviceListener = this::applyService;

    private View fab;
    private TextView statusText;
    private ImageView statusIcon;
    private MaterialCardView statusCard;
    private TextView profileNameText;

    private final ActivityResultLauncher<String> exportLauncher = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/json"), this::exportTo);
    private final ActivityResultLauncher<String[]> importLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), this::importFrom);
    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                // Nothing to do either way: the snackbar covers the refusal.
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        localPrefs = getSharedPreferences(Prefs.NAME, MODE_PRIVATE);
        prefs = resolvePrefs(App.getService());
        uiPrefs = getSharedPreferences(Prefs.UI_NAME, MODE_PRIVATE);
        migrateUiPrefsIfNeeded();

        int nightMode = uiPrefs.getInt(Prefs.DARK_THEME_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        AppCompatDelegate.setDefaultNightMode(nightMode);

        DynamicColors.applyToActivityIfAvailable(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        profileManager = new ProfileManager(prefs);

        statusCard = findViewById(R.id.status_card);
        statusText = findViewById(R.id.status_text);
        statusIcon = findViewById(R.id.status_icon);
        profileNameText = findViewById(R.id.profile_name);

        findViewById(R.id.btn_switch_profile).setOnClickListener(v -> showSwitchProfileDialog());
        findViewById(R.id.btn_profile_menu).setOnClickListener(v -> showProfileMenu());

        fab = findViewById(R.id.random_all);
        fab.setOnClickListener(v -> save(Randomizer.all()));

        for (int i = 0; i < TOGGLES.length; i++) {
            switchViews[i] = findViewById(TOGGLES[i].viewId);
            bindSwitch(switchViews[i], TOGGLES[i]);
        }

        ViewGroup list = findViewById(R.id.list);
        LayoutInflater inflater = getLayoutInflater();
        Category lastCategory = null;

        for (Field field : Field.values()) {
            if (field.category != lastCategory) {
                lastCategory = field.category;
                View header = inflater.inflate(R.layout.item_header, list, false);
                ((TextView) header.findViewById(R.id.header_title)).setText(field.category.titleRes);
                ((ImageView) header.findViewById(R.id.header_icon)).setImageResource(field.category.iconRes);
                list.addView(header);
            }
            View item = inflater.inflate(R.layout.item_field, list, false);
            ((TextView) item.findViewById(R.id.title)).setText(field.title);
            valueViews.put(field, item.findViewById(R.id.value));
            item.findViewById(R.id.edit).setOnClickListener(v -> openField(field));
            item.findViewById(R.id.random).setOnClickListener(v -> randomize(field));
            item.setOnClickListener(v -> openField(field));
            item.setOnLongClickListener(v -> copy(field));
            list.addView(item);
        }

        refresh();

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        MenuItem themeItem = toolbar.getMenu().findItem(R.id.theme);
        updateThemeIcon(themeItem);

        toolbar.setOnMenuItemClickListener(menuItem -> {
            int id = menuItem.getItemId();
            if (id == R.id.clear_all) {
                confirmClear();
            } else if (id == R.id.theme) {
                showThemeDialog(themeItem);
            } else if (id == R.id.export_values) {
                exportLauncher.launch(BACKUP_FILE_NAME);
            } else if (id == R.id.import_values) {
                importLauncher.launch(new String[]{"application/json", "text/plain", "application/octet-stream"});
            } else if (id == R.id.about) {
                startActivity(new Intent(this, AboutActivity.class));
            } else {
                return false;
            }
            return true;
        });

        requestNotificationPermission();
        UpdateChecker.checkInBackground(this, uiPrefs, false, this::offerUpdate);
    }

    @Override
    protected void onStart() {
        super.onStart();
        App.addListener(serviceListener);
        applyService(App.getService());
    }

    @Override
    protected void onStop() {
        App.removeListener(serviceListener);
        super.onStop();
    }

    private SharedPreferences resolvePrefs(XposedService service) {
        if (service != null && (service.getFrameworkProperties() & XposedService.PROP_CAP_REMOTE) != 0) {
            try {
                SharedPreferences remote = service.getRemotePreferences(Prefs.NAME);
                migrateLocalPrefsToRemote(remote);
                remoteActive = true;
                return remote;
            } catch (Throwable ignored) {
            }
        }
        remoteActive = false;
        return localPrefs;
    }

    private void applyService(XposedService service) {
        boolean wasActive = remoteActive;
        SharedPreferences next = resolvePrefs(service);
        if (next != prefs || wasActive != remoteActive) {
            prefs = next;
            profileManager = new ProfileManager(prefs);
            refresh();
        } else {
            showStatus();
        }
    }

    /** Copies values saved in local {@code ids.xml} to libxposed remote preferences on upgrade. */
    private void migrateLocalPrefsToRemote(SharedPreferences remote) {
        if (!remote.getAll().isEmpty() || localPrefs.getAll().isEmpty()) {
            return;
        }
        SharedPreferences.Editor editor = remote.edit();
        for (Map.Entry<String, ?> entry : localPrefs.getAll().entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (Prefs.DARK_THEME_MODE.equals(key) || Prefs.CHECK_UPDATES.equals(key)
                    || Prefs.LAST_UPDATE_CHECK.equals(key)) {
                continue;
            }
            if (value instanceof String s) {
                editor.putString(key, s);
            } else if (value instanceof Boolean b) {
                editor.putBoolean(key, b);
            } else if (value instanceof Integer i) {
                editor.putInt(key, i);
            } else if (value instanceof Long l) {
                editor.putLong(key, l);
            }
        }
        editor.commit();
    }

    /** Moves app-only settings out of the shared hook prefs file on upgrades. */
    private void migrateUiPrefsIfNeeded() {
        boolean migrated = false;
        SharedPreferences.Editor uiEditor = uiPrefs.edit();
        SharedPreferences.Editor hookEditor = localPrefs.edit();
        if (!uiPrefs.contains(Prefs.DARK_THEME_MODE) && localPrefs.contains(Prefs.DARK_THEME_MODE)) {
            try {
                uiEditor.putInt(Prefs.DARK_THEME_MODE,
                        localPrefs.getInt(Prefs.DARK_THEME_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM));
            } catch (ClassCastException ignored) {
            }
            hookEditor.remove(Prefs.DARK_THEME_MODE);
            migrated = true;
        }
        if (!uiPrefs.contains(Prefs.CHECK_UPDATES) && localPrefs.contains(Prefs.CHECK_UPDATES)) {
            try {
                uiEditor.putBoolean(Prefs.CHECK_UPDATES, localPrefs.getBoolean(Prefs.CHECK_UPDATES, true));
            } catch (ClassCastException ignored) {
            }
            hookEditor.remove(Prefs.CHECK_UPDATES);
            migrated = true;
        }
        if (!uiPrefs.contains(Prefs.LAST_UPDATE_CHECK) && localPrefs.contains(Prefs.LAST_UPDATE_CHECK)) {
            try {
                uiEditor.putLong(Prefs.LAST_UPDATE_CHECK, localPrefs.getLong(Prefs.LAST_UPDATE_CHECK, 0L));
            } catch (ClassCastException ignored) {
            }
            hookEditor.remove(Prefs.LAST_UPDATE_CHECK);
            migrated = true;
        }
        if (migrated) {
            uiEditor.apply();
            hookEditor.commit();
        }
    }

    private SharedPreferences storeFor(Toggle toggle) {
        return toggle.uiOnly ? uiPrefs : prefs;
    }

    private void updateThemeIcon(MenuItem item) {
        if (item == null) return;
        int current = uiPrefs.getInt(Prefs.DARK_THEME_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        boolean isDark = switch (current) {
            case AppCompatDelegate.MODE_NIGHT_YES -> true;
            case AppCompatDelegate.MODE_NIGHT_NO -> false;
            default -> {
                int nightModeFlags = getResources().getConfiguration().uiMode
                        & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
                yield nightModeFlags == android.content.res.Configuration.UI_MODE_NIGHT_YES;
            }
        };
        item.setIcon(isDark ? R.drawable.ic_dark_mode : R.drawable.ic_light_mode);
    }

    /**
     * Android 13 and later will not show the update notification without this. Asked for once; a
     * refusal is final as far as this app is concerned, and the in-app snackbar still works.
     */
    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || !uiPrefs.getBoolean(Prefs.CHECK_UPDATES, true)) {
            return;
        }
        if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS);
        }
    }

    private void offerUpdate(UpdateChecker.Update update) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        Snackbar.make(fab, getString(R.string.update_available_snackbar, update.versionName),
                        Snackbar.LENGTH_LONG)
                .setAnchorView(fab)
                .setAction(R.string.update_action, v -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(update.url)));
                    } catch (ActivityNotFoundException e) {
                        show(getString(R.string.no_browser));
                    }
                })
                .show();
    }

    private void showThemeDialog(MenuItem themeItem) {
        int current = uiPrefs.getInt(Prefs.DARK_THEME_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        int selectedIndex = 0;
        if (current == AppCompatDelegate.MODE_NIGHT_NO) {
            selectedIndex = 1;
        } else if (current == AppCompatDelegate.MODE_NIGHT_YES) {
            selectedIndex = 2;
        }

        String[] items = {
                getString(R.string.theme_system),
                getString(R.string.theme_light),
                getString(R.string.theme_dark)
        };

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.theme)
                .setSingleChoiceItems(items, selectedIndex, (dialog, which) -> {
                    int mode;
                    if (which == 1) {
                        mode = AppCompatDelegate.MODE_NIGHT_NO;
                    } else if (which == 2) {
                        mode = AppCompatDelegate.MODE_NIGHT_YES;
                    } else {
                        mode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
                    }
                    uiPrefs.edit().putInt(Prefs.DARK_THEME_MODE, mode).apply();
                    AppCompatDelegate.setDefaultNightMode(mode);
                    updateThemeIcon(themeItem);
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // ------------------------------------------------------------------ profiles

    private void showSwitchProfileDialog() {
        List<Profile> profiles = profileManager.getProfiles();
        String[] names = new String[profiles.size()];
        int selected = 0;
        Profile active = profileManager.getActiveProfile();
        for (int i = 0; i < profiles.size(); i++) {
            names[i] = profiles.get(i).getName();
            if (active != null && profiles.get(i).getId().equals(active.getId())) {
                selected = i;
            }
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.select_profile)
                .setSingleChoiceItems(names, selected, (dialog, which) -> {
                    profileManager.setActiveProfile(profiles.get(which));
                    dialog.dismiss();
                    commit(null, getString(R.string.saved));
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showProfileMenu() {
        CharSequence[] actions = {
                getString(R.string.create_profile),
                getString(R.string.rename_profile),
                getString(R.string.delete_profile),
        };
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.profile)
                .setItems(actions, (dialog, which) -> {
                    if (which == 0) {
                        showNameDialog(R.string.create_profile, "", name -> {
                            profileManager.setActiveProfile(profileManager.createProfile(name));
                            commit(null, getString(R.string.saved));
                        });
                    } else if (which == 1) {
                        showRenameProfileDialog();
                    } else {
                        confirmDeleteProfile();
                    }
                })
                .show();
    }

    private void showRenameProfileDialog() {
        Profile active = profileManager.getActiveProfile();
        if (active == null) {
            return;
        }
        showNameDialog(R.string.rename_profile, active.getName(), name -> {
            active.setName(name);
            profileManager.saveProfiles();
            updateProfileName();
        });
    }

    private void confirmDeleteProfile() {
        Profile active = profileManager.getActiveProfile();
        if (active == null) {
            return;
        }
        if (profileManager.getProfiles().size() < 2) {
            show(getString(R.string.delete_profile_last));
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.delete_profile)
                .setMessage(getString(R.string.delete_profile_message, active.getName()))
                .setPositiveButton(R.string.delete_profile, (dialog, which) -> {
                    profileManager.deleteProfile(active);
                    commit(null, getString(R.string.saved));
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private interface NameCallback {
        void onName(String name);
    }

    private void showNameDialog(@StringRes int title, String initial, NameCallback callback) {
        View view = getLayoutInflater().inflate(R.layout.dialog_edit, null);
        TextInputLayout layout = view.findViewById(R.id.input_layout);
        TextInputEditText input = view.findViewById(R.id.input);
        layout.setHint(getString(R.string.profile_name));
        layout.setHelperText(null);
        input.setText(initial);

        new MaterialAlertDialogBuilder(this)
                .setTitle(title)
                .setView(view)
                .setPositiveButton(R.string.save, (dialog, which) -> {
                    String name = String.valueOf(input.getText()).trim();
                    callback.onName(name.isEmpty() ? getString(R.string.new_profile) : name);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void updateProfileName() {
        Profile active = profileManager.getActiveProfile();
        profileNameText.setText(active != null ? active.getName() : "");
    }

    // ------------------------------------------------------------------ state

    private void showStatus() {
        boolean active = remoteActive;
        statusText.setText(active ? R.string.status_active : R.string.status_inactive);
        statusIcon.setImageResource(active ? R.drawable.ic_shield_on : R.drawable.ic_shield_off);
        int bg = MaterialColors.getColor(statusCard, active
                ? com.google.android.material.R.attr.colorPrimaryContainer
                : com.google.android.material.R.attr.colorErrorContainer);
        int fg = MaterialColors.getColor(statusCard, active
                ? com.google.android.material.R.attr.colorOnPrimaryContainer
                : com.google.android.material.R.attr.colorOnErrorContainer);
        statusCard.setCardBackgroundColor(bg);
        statusText.setTextColor(fg);
        statusIcon.setImageTintList(ColorStateList.valueOf(fg));
    }

    private void bindSwitch(MaterialSwitch view, Toggle toggle) {
        SharedPreferences store = storeFor(toggle);
        view.setChecked(store.getBoolean(toggle.key, toggle.defaultValue));
        view.setOnCheckedChangeListener((button, checked) -> {
            if (store.getBoolean(toggle.key, toggle.defaultValue) != checked) {
                if (toggle.uiOnly) {
                    store.edit().putBoolean(toggle.key, checked).apply();
                    show(getString(R.string.saved));
                } else {
                    commit(store.edit().putBoolean(toggle.key, checked), getString(R.string.saved));
                }
            }
        });
    }

    private void refresh() {
        showStatus();
        updateProfileName();

        for (int i = 0; i < TOGGLES.length; i++) {
            Toggle toggle = TOGGLES[i];
            switchViews[i].setChecked(storeFor(toggle).getBoolean(toggle.key, toggle.defaultValue));
        }

        valueViews.forEach((field, view) -> {
            String value = Prefs.string(prefs, field.key);
            if (value.isEmpty()) {
                view.setText(R.string.not_set);
                view.setAlpha(0.6f);
            } else {
                view.setText(value);
                view.setAlpha(1f);
            }
        });
    }

    private void save(Map<Field, String> values) {
        SharedPreferences.Editor editor = prefs.edit();
        for (Map.Entry<Field, String> entry : values.entrySet()) {
            editor.putString(entry.getKey().key, entry.getValue());
        }
        // Stage the updated profiles JSON into the same editor so flat keys and profiles hit disk
        // in one synchronous commit().
        profileManager.putActiveProfileIntoEditor(editor, values);
        commit(editor, getString(R.string.saved));
    }

    /** @param editor pending changes to write, or null when the values are already stored. */
    private void commit(SharedPreferences.Editor editor, CharSequence message) {
        if (editor != null) {
            editor.commit();
        }
        refresh();
        show(message);
    }

    private void show(CharSequence message) {
        Snackbar.make(fab, message, Snackbar.LENGTH_SHORT).setAnchorView(fab).show();
    }

    // ------------------------------------------------------------------ fields

    private void randomize(Field field) {
        save(Randomizer.linked(field, currentOperator()));
    }

    private String currentOperator() {
        return Prefs.string(prefs, Field.SIM_OPERATOR.key);
    }

    private boolean copy(Field field) {
        String value = Prefs.string(prefs, field.key);
        if (value.isEmpty()) {
            return false;
        }
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText(field.title, value));
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            show(getString(R.string.copied, field.title));
        }
        return true;
    }

    private void openField(Field field) {
        if (field == Field.HIDDEN_APPS) {
            AppPickerDialog.showApps(this, field.title, Prefs.string(prefs, field.key),
                    csv -> save(Collections.singletonMap(field, csv)),
                    () -> edit(field));
        } else if (field == Field.HIDDEN_KEYBOARDS) {
            AppPickerDialog.showKeyboards(this, field.title, Prefs.string(prefs, field.key),
                    csv -> save(Collections.singletonMap(field, csv)),
                    () -> edit(field));
        } else {
            edit(field);
        }
    }

    private void edit(Field field) {
        View view = getLayoutInflater().inflate(R.layout.dialog_edit, null);
        TextInputLayout layout = view.findViewById(R.id.input_layout);
        TextInputEditText input = view.findViewById(R.id.input);
        layout.setHelperText(field.hint);
        input.setInputType(field.inputType);
        input.setText(Prefs.string(prefs, field.key));

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(field.title)
                .setView(view)
                .setPositiveButton(R.string.save, null)
                .setNegativeButton(android.R.string.cancel, null)
                .setNeutralButton(R.string.random, null)
                .create();

        final java.util.concurrent.atomic.AtomicReference<Map<Field, String>> pendingLinked =
                new java.util.concurrent.atomic.AtomicReference<>();
        dialog.setOnShowListener(d -> {
            dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener(v -> {
                Map<Field, String> generated = Randomizer.linked(field, currentOperator());
                pendingLinked.set(generated);
                input.setText(generated.get(field));
                layout.setError(null);
            });
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
                String value = field.normalize(String.valueOf(input.getText()));
                if (!value.isEmpty() && !field.isValid(value)) {
                    layout.setError(getString(R.string.invalid_value, field.hint));
                    return;
                }
                Map<Field, String> linked = pendingLinked.get();
                if (linked != null && value.equals(linked.get(field))) {
                    save(linked);
                } else {
                    save(Collections.singletonMap(field, value));
                }
                dialog.dismiss();
            });
        });
        dialog.show();
    }

    private void confirmClear() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.clear_all)
                .setMessage(R.string.clear_all_message)
                .setPositiveButton(R.string.clear_all, (d, which) -> {
                    Map<Field, String> empty = new EnumMap<>(Field.class);
                    for (Field field : Field.values()) {
                        empty.put(field, "");
                    }
                    save(empty);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // ------------------------------------------------------------------ backup

    private void exportTo(Uri uri) {
        if (uri == null) {
            return;
        }
        String serialized;
        try {
            JSONObject json = new JSONObject();
            for (Toggle toggle : TOGGLES) {
                json.put(toggle.key, storeFor(toggle).getBoolean(toggle.key, toggle.defaultValue));
            }
            for (Field field : Field.values()) {
                json.put(field.key, Prefs.string(prefs, field.key));
            }
            JSONArray profiles = new JSONArray();
            for (Profile profile : profileManager.getProfiles()) {
                profiles.put(profile.toJson());
            }
            json.put(BACKUP_PROFILES, profiles);
            json.put(Prefs.ACTIVE_PROFILE_ID, Prefs.string(prefs, Prefs.ACTIVE_PROFILE_ID));
            serialized = json.toString(2);
        } catch (Exception e) {
            show(getString(R.string.export_failed, e.getMessage()));
            return;
        }

        new Thread(() -> {
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out == null) {
                    throw new java.io.IOException("Could not open output stream");
                }
                out.write(serialized.getBytes(StandardCharsets.UTF_8));
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        show(getString(R.string.exported));
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        show(getString(R.string.export_failed, e.getMessage()));
                    }
                });
            }
        }, "export-backup").start();
    }

    private void importFrom(Uri uri) {
        if (uri == null) {
            return;
        }
        new Thread(() -> {
            try {
                String content;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) {
                        throw new java.io.IOException("Could not open input stream");
                    }
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    byte[] buffer = new byte[4096];
                    int total = 0;
                    for (int n; (n = in.read(buffer)) > 0; ) {
                        total += n;
                        if (total > MAX_BACKUP_BYTES) {
                            throw new java.io.IOException("Backup file is too large");
                        }
                        bytes.write(buffer, 0, n);
                    }
                    content = bytes.toString(StandardCharsets.UTF_8.name());
                }
                JSONObject json = new JSONObject(content);
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        applyImportedJson(json);
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        show(getString(R.string.import_failed, e.getMessage()));
                    }
                });
            }
        }, "import-backup").start();
    }

    private void applyImportedJson(JSONObject json) {
        try {
            Map<Field, String> values = new EnumMap<>(Field.class);
            int skipped = 0;
            for (Field field : Field.values()) {
                if (!json.has(field.key)) {
                    continue;
                }
                String value = field.normalize(json.optString(field.key, ""));
                if (value.isEmpty() || field.isValid(value)) {
                    values.put(field, value);
                } else {
                    skipped++;
                }
            }

            boolean hasProfiles = json.has(BACKUP_PROFILES);
            JSONArray sanitizedProfiles = null;
            if (hasProfiles) {
                JSONArray rawProfiles = json.getJSONArray(BACKUP_PROFILES);
                sanitizedProfiles = new JSONArray();
                for (int i = 0; i < rawProfiles.length(); i++) {
                    JSONObject obj = rawProfiles.optJSONObject(i);
                    if (obj == null) {
                        skipped++;
                        continue;
                    }
                    Profile profile = Profile.fromJson(obj);
                    for (Field field : Field.values()) {
                        String rawVal = profile.getValue(field.key);
                        if (rawVal.isEmpty()) {
                            continue;
                        }
                        String normalized = field.normalize(rawVal);
                        if (field.isValid(normalized)) {
                            profile.setValue(field.key, normalized);
                        } else {
                            profile.setValue(field.key, "");
                            skipped++;
                        }
                    }
                    sanitizedProfiles.put(profile.toJson());
                }
            }

            SharedPreferences.Editor editor = prefs.edit();
            SharedPreferences.Editor uiEditor = uiPrefs.edit();
            for (Map.Entry<Field, String> entry : values.entrySet()) {
                editor.putString(entry.getKey().key, entry.getValue());
            }
            for (Toggle toggle : TOGGLES) {
                if (json.has(toggle.key)) {
                    SharedPreferences.Editor target = toggle.uiOnly ? uiEditor : editor;
                    target.putBoolean(toggle.key, json.optBoolean(toggle.key, toggle.defaultValue));
                }
            }
            if (sanitizedProfiles != null && sanitizedProfiles.length() > 0) {
                editor.putString(Prefs.PROFILES_DATA, sanitizedProfiles.toString());
                editor.putString(Prefs.ACTIVE_PROFILE_ID, json.optString(Prefs.ACTIVE_PROFILE_ID, ""));
            }
            uiEditor.apply();
            editor.commit();

            if (sanitizedProfiles != null && sanitizedProfiles.length() > 0) {
                profileManager.reload();
                profileManager.setActiveProfile(profileManager.getActiveProfile());
            } else {
                profileManager.updateActiveProfile(values);
            }
            commit(null, getString(R.string.imported, values.size(), skipped));
        } catch (Exception e) {
            show(getString(R.string.import_failed, e.getMessage()));
        }
    }
}
