package com.hidemydevice.app;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Multi-select dialog for choosing installed apps or keyboards to hide instead of typing
 * comma-separated package names.
 */
final class AppPickerDialog {
    interface OnSave {
        void save(String csv);
    }

    private static final class Entry {
        final String packageName;
        final String label;
        final Drawable icon;
        final boolean system;

        Entry(String packageName, String label, Drawable icon, boolean system) {
            this.packageName = packageName;
            this.label = label;
            this.icon = icon;
            this.system = system;
        }
    }

    private AppPickerDialog() {
    }

    static void showApps(AppCompatActivity activity, String title, String currentCsv,
            OnSave onSave, Runnable onManual) {
        show(activity, title, currentCsv, true, onSave, onManual);
    }

    static void showKeyboards(AppCompatActivity activity, String title, String currentCsv,
            OnSave onSave, Runnable onManual) {
        show(activity, title, currentCsv, false, onSave, onManual);
    }

    private static void show(AppCompatActivity activity, String title, String currentCsv,
            boolean showSystemToggle, OnSave onSave, Runnable onManual) {
        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_app_picker, null);
        TextInputEditText search = view.findViewById(R.id.search);
        MaterialCheckBox showSystem = view.findViewById(R.id.show_system);
        TextView selectedCount = view.findViewById(R.id.selected_count);
        RecyclerView recycler = view.findViewById(R.id.recycler);
        View loading = view.findViewById(R.id.loading);
        TextView empty = view.findViewById(R.id.empty);

        if (!showSystemToggle) {
            showSystem.setVisibility(View.INVISIBLE);
        }

        Set<String> selected = new TreeSet<>(parseCsv(currentCsv));
        List<Entry> allEntries = new ArrayList<>();
        List<Entry> visibleEntries = new ArrayList<>();

        Runnable updateCount = () ->
                selectedCount.setText(activity.getString(R.string.selected_count, selected.size()));
        updateCount.run();

        Adapter adapter = new Adapter(visibleEntries, selected, pkg -> {
            if (!selected.add(pkg)) {
                selected.remove(pkg);
            }
            updateCount.run();
        });
        recycler.setLayoutManager(new LinearLayoutManager(activity));
        recycler.setAdapter(adapter);

        Runnable applyFilter = () -> {
            String query = search.getText() == null ? ""
                    : search.getText().toString().trim().toLowerCase(Locale.ROOT);
            boolean includeSystem = !showSystemToggle || showSystem.isChecked();
            visibleEntries.clear();
            for (Entry entry : allEntries) {
                boolean isSelected = selected.contains(entry.packageName);
                if (!includeSystem && entry.system && !isSelected) {
                    continue;
                }
                if (!query.isEmpty()
                        && !entry.label.toLowerCase(Locale.ROOT).contains(query)
                        && !entry.packageName.toLowerCase(Locale.ROOT).contains(query)) {
                    continue;
                }
                visibleEntries.add(entry);
            }
            adapter.notifyDataSetChanged();
            boolean isEmpty = visibleEntries.isEmpty();
            empty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
            recycler.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        };

        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                applyFilter.run();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        showSystem.setOnCheckedChangeListener((button, checked) -> applyFilter.run());

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setTitle(title)
                .setView(view)
                .setPositiveButton(R.string.save, (d, which) -> onSave.save(String.join(",", selected)))
                .setNegativeButton(android.R.string.cancel, null)
                .setNeutralButton(R.string.type_manually, (d, which) -> onManual.run())
                .create();
        dialog.show();

        Context appContext = activity.getApplicationContext();
        new Thread(() -> {
            List<Entry> loaded = showSystemToggle
                    ? loadApps(appContext, selected)
                    : loadKeyboards(appContext, selected);
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed() || !dialog.isShowing()) {
                    return;
                }
                allEntries.clear();
                allEntries.addAll(loaded);
                loading.setVisibility(View.GONE);
                applyFilter.run();
            });
        }, "load-apps").start();
    }

    private static List<Entry> loadApps(Context context, Set<String> selected) {
        PackageManager pm = context.getPackageManager();
        String self = context.getPackageName();
        Map<String, Entry> byPackage = new LinkedHashMap<>();

        for (ApplicationInfo info : pm.getInstalledApplications(0)) {
            if (self.equals(info.packageName)) {
                continue;
            }
            String label = info.loadLabel(pm).toString();
            Drawable icon = info.loadIcon(pm);
            boolean isSystem = (info.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            byPackage.put(info.packageName, new Entry(info.packageName, label, icon, isSystem));
        }

        // Preserve any saved packages that are not currently installed so Save doesn't drop them.
        addMissingSelected(byPackage, selected);
        return sortEntries(byPackage, selected);
    }

    private static List<Entry> loadKeyboards(Context context, Set<String> selected) {
        PackageManager pm = context.getPackageManager();
        InputMethodManager imm = context.getSystemService(InputMethodManager.class);
        Map<String, Entry> byPackage = new LinkedHashMap<>();

        if (imm != null) {
            for (InputMethodInfo info : imm.getInputMethodList()) {
                String pkg = info.getPackageName();
                if (byPackage.containsKey(pkg)) {
                    continue;
                }
                CharSequence rawLabel = info.loadLabel(pm);
                String label = rawLabel != null ? rawLabel.toString() : pkg;
                Drawable icon = info.loadIcon(pm);
                byPackage.put(pkg, new Entry(pkg, label, icon, false));
            }
        }

        addMissingSelected(byPackage, selected);
        return sortEntries(byPackage, selected);
    }

    private static void addMissingSelected(Map<String, Entry> byPackage, Set<String> selected) {
        for (String pkg : selected) {
            if (!byPackage.containsKey(pkg)) {
                byPackage.put(pkg, new Entry(pkg, pkg, null, false));
            }
        }
    }

    private static List<Entry> sortEntries(Map<String, Entry> byPackage, Set<String> selected) {
        List<Entry> entries = new ArrayList<>(byPackage.values());
        entries.sort(Comparator
                .comparing((Entry e) -> !selected.contains(e.packageName))
                .thenComparing(e -> e.label.toLowerCase(Locale.ROOT))
                .thenComparing(e -> e.packageName));
        return entries;
    }

    static Set<String> parseCsv(String csv) {
        Set<String> result = new LinkedHashSet<>();
        if (csv == null) {
            return result;
        }
        for (String item : csv.split(",")) {
            String trimmed = item.trim();
            if (!trimmed.isEmpty()) {
                result.add(trimmed);
            }
        }
        return result;
    }

    private interface OnToggle {
        void onToggle(String packageName);
    }

    private static final class Adapter extends RecyclerView.Adapter<Adapter.Holder> {
        private final List<Entry> items;
        private final Set<String> selected;
        private final OnToggle onToggle;

        Adapter(List<Entry> items, Set<String> selected, OnToggle onToggle) {
            this.items = items;
            this.selected = selected;
            this.onToggle = onToggle;
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_app_picker, parent, false);
            return new Holder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            Entry entry = items.get(position);
            holder.label.setText(entry.label);
            holder.pkg.setText(entry.packageName);
            if (entry.icon != null) {
                holder.icon.setImageDrawable(entry.icon);
            } else {
                holder.icon.setImageResource(R.drawable.ic_device);
            }
            holder.checkbox.setChecked(selected.contains(entry.packageName));
            holder.itemView.setOnClickListener(v -> {
                onToggle.onToggle(entry.packageName);
                holder.checkbox.setChecked(selected.contains(entry.packageName));
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static final class Holder extends RecyclerView.ViewHolder {
            final ImageView icon;
            final TextView label;
            final TextView pkg;
            final MaterialCheckBox checkbox;

            Holder(@NonNull View itemView) {
                super(itemView);
                icon = itemView.findViewById(R.id.app_icon);
                label = itemView.findViewById(R.id.app_label);
                pkg = itemView.findViewById(R.id.app_package);
                checkbox = itemView.findViewById(R.id.checkbox);
            }
        }
    }
}
