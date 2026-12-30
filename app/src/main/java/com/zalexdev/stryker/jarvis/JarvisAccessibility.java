package com.zalexdev.stryker.jarvis;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Solo actúa cuando el agente lo pide; no registra eventos. */
public class JarvisAccessibility extends AccessibilityService {

    static volatile JarvisAccessibility instance;

    @Override protected void onServiceConnected() { instance = this; }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}
    @Override public void onInterrupt() {}

    @Override
    public void onDestroy() {
        instance = null;
        super.onDestroy();
    }

    String readScreen() {
        StringBuilder out = new StringBuilder();
        collect(getRootInActiveWindow(), out, 0);
        return out.length() == 0 ? "No pude leer texto." : out.toString();
    }

    private void collect(AccessibilityNodeInfo node, StringBuilder out, int depth) {
        if (node == null || depth > 40 || out.length() > 4000 || node.isPassword()) return;
        CharSequence text = node.getText() != null ? node.getText() : node.getContentDescription();
        if (text != null && text.length() > 0) out.append(text).append('\n');
        for (int i = 0; i < node.getChildCount(); i++) collect(node.getChild(i), out, depth + 1);
    }

    /** Toca solo si hay un único candidato: primero texto igual, si no, palabra completa. */
    String tap(String text) {
        String wanted = text.trim().toLowerCase(Locale.getDefault());
        if (wanted.isEmpty()) return "Falta el texto.";
        List<AccessibilityNodeInfo> exact = new ArrayList<>();
        List<AccessibilityNodeInfo> word = new ArrayList<>();
        find(getRootInActiveWindow(), wanted, exact, word, 0);
        List<AccessibilityNodeInfo> found = exact.isEmpty() ? word : exact;
        if (found.isEmpty()) return "No lo encontré.";
        if (found.size() > 1) {
            return "Hay " + found.size() + " elementos con ese texto; no toqué ninguno. Usa el texto completo.";
        }
        return found.get(0).performAction(AccessibilityNodeInfo.ACTION_CLICK) ? "Tocado." : "No pude tocarlo.";
    }

    private void find(AccessibilityNodeInfo node, String wanted, List<AccessibilityNodeInfo> exact,
                      List<AccessibilityNodeInfo> word, int depth) {
        if (node == null || depth > 40 || node.isPassword()) return;
        int level = Math.max(match(node.getText(), wanted), match(node.getContentDescription(), wanted));
        if (level > 0 && node.isVisibleToUser()) {
            for (AccessibilityNodeInfo n = node; n != null; n = n.getParent()) {
                if (n.isClickable()) {
                    List<AccessibilityNodeInfo> list = level == 2 ? exact : word;
                    if (!list.contains(n)) list.add(n);
                    break;
                }
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) find(node.getChild(i), wanted, exact, word, depth + 1);
    }

    /** 2: texto igual. 1: contiene la palabra completa. 0: nada. */
    static int match(CharSequence label, String wanted) {
        if (label == null) return 0;
        String s = label.toString().trim().toLowerCase(Locale.getDefault());
        if (s.equals(wanted)) return 2;
        for (int i = s.indexOf(wanted); i >= 0; i = s.indexOf(wanted, i + 1)) {
            int end = i + wanted.length();
            if ((i == 0 || !Character.isLetterOrDigit(s.charAt(i - 1)))
                    && (end == s.length() || !Character.isLetterOrDigit(s.charAt(end)))) return 1;
        }
        return 0;
    }

    void press(boolean home) {
        performGlobalAction(home ? GLOBAL_ACTION_HOME : GLOBAL_ACTION_BACK);
    }
}
