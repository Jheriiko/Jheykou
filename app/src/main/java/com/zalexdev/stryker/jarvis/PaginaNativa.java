package com.zalexdev.stryker.jarvis;

import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;

/** Describe una pestaña original para dibujarla en la pantalla editable. */
final class PaginaNativa {

    /** Cada fila: {t: texto, b: [{t, i}]}. En taps queda la vista de cada botón i. */
    static String describe(View page, List<View> taps) {
        taps.clear();
        JSONArray rows = new JSONArray();
        try {
            walk(page, rows, taps);
        } catch (JSONException ignored) {}
        return rows.toString();
    }

    private static void walk(View v, JSONArray rows, List<View> taps) throws JSONException {
        boolean row = v instanceof LinearLayout && ((LinearLayout) v).getOrientation() == LinearLayout.HORIZONTAL;
        if (row || v.hasOnClickListeners() || v instanceof TextView) {
            StringBuilder text = new StringBuilder();
            JSONArray buttons = new JSONArray();
            collect(v, text, buttons, taps);
            if (text.length() > 0 || buttons.length() > 0) {
                rows.put(new JSONObject().put("t", text.toString()).put("b", buttons));
            }
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                if (g.getChildAt(i).getVisibility() != View.GONE) walk(g.getChildAt(i), rows, taps);
            }
        }
    }

    private static void collect(View v, StringBuilder text, JSONArray buttons, List<View> taps) throws JSONException {
        if (v.hasOnClickListeners() || v instanceof CompoundButton) {
            StringBuilder label = new StringBuilder();
            words(v, label);
            if (v instanceof CompoundButton && ((CompoundButton) v).isChecked()) label.append(" ✓");
            buttons.put(new JSONObject().put("t", label.toString()).put("i", taps.size()));
            taps.add(v);
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), text, buttons, taps);
        } else {
            words(v, text);
        }
    }

    private static void words(View v, StringBuilder out) {
        CharSequence s = v instanceof TextView ? ((TextView) v).getText() : v.getContentDescription();
        if (s != null && s.length() > 0) out.append(out.length() > 0 ? "\n" : "").append(s);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) words(g.getChildAt(i), out);
        }
    }
}
