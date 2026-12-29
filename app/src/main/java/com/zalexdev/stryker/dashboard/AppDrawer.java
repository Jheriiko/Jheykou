package com.zalexdev.stryker.dashboard;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.zalexdev.stryker.R;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Lista de aplicaciones con iconos, buscador y favoritas. */
final class AppDrawer {

    private static final String PREFS = "app_drawer";
    private static final String PINNED = "pinned";

    private static final class App {
        String name;
        String pkg;
        Drawable icon;
    }

    static void show(final Context context) {
        final PackageManager pm = context.getPackageManager();
        final SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        final Set<String> pinned = new HashSet<>(prefs.getStringSet(PINNED, new HashSet<String>()));

        final List<App> all = new ArrayList<>();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo info : pm.queryIntentActivities(main, 0)) {
            App app = new App();
            app.name = info.loadLabel(pm).toString();
            app.pkg = info.activityInfo.packageName;
            app.icon = info.loadIcon(pm);
            all.add(app);
        }
        final List<App> shown = new ArrayList<>();
        final float density = context.getResources().getDisplayMetrics().density;

        final BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int i) { return shown.get(i); }
            @Override public long getItemId(int i) { return i; }

            @Override
            public View getView(int i, View old, ViewGroup parent) {
                TextView row = old instanceof TextView ? (TextView) old : new TextView(parent.getContext());
                App app = shown.get(i);
                int pad = Math.round(12 * density);
                int size = Math.round(40 * density);
                row.setPadding(pad, pad, pad, pad);
                row.setTextSize(16);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.setCompoundDrawablePadding(pad);
                app.icon.setBounds(0, 0, size, size);
                row.setCompoundDrawables(app.icon, null, null, null);
                row.setText(pinned.contains(app.pkg) ? "★ " + app.name : app.name);
                return row;
            }
        };

        final EditText search = new EditText(context);
        search.setHint(R.string.apps_search);
        search.setSingleLine(true);

        final Runnable filter = () -> {
            String text = search.getText().toString().trim().toLowerCase(Locale.getDefault());
            shown.clear();
            for (App app : all) {
                if (app.name.toLowerCase(Locale.getDefault()).contains(text)) shown.add(app);
            }
            Collections.sort(shown, (a, b) -> {
                boolean pa = pinned.contains(a.pkg);
                boolean pb = pinned.contains(b.pkg);
                if (pa != pb) return pa ? -1 : 1;
                return a.name.compareToIgnoreCase(b.name);
            });
            adapter.notifyDataSetChanged();
        };
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { filter.run(); }
        });

        ListView list = new ListView(context);
        list.setAdapter(adapter);

        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(search);
        box.addView(list);

        final AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(R.string.dashboard_tile_apps)
                .setView(box)
                .create();

        list.setOnItemClickListener((parent, view, i, id) -> {
            Intent open = pm.getLaunchIntentForPackage(shown.get(i).pkg);
            if (open != null) {
                dialog.dismiss();
                context.startActivity(open);
            }
        });
        list.setOnItemLongClickListener((parent, view, i, id) -> {
            String pkg = shown.get(i).pkg;
            if (!pinned.remove(pkg)) pinned.add(pkg);
            prefs.edit().putStringSet(PINNED, new HashSet<>(pinned)).apply();
            filter.run();
            return true;
        });

        filter.run();
        dialog.show();
        Toast.makeText(context, R.string.apps_pin_hint, Toast.LENGTH_SHORT).show();
    }
}
