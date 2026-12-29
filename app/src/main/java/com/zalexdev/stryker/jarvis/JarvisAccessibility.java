package com.zalexdev.stryker.jarvis;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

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

    boolean tap(String text) {
        return tap(getRootInActiveWindow(), text.toLowerCase(Locale.getDefault()), 0);
    }

    private boolean tap(AccessibilityNodeInfo node, String wanted, int depth) {
        if (node == null || depth > 40) return false;
        CharSequence text = node.getText() != null ? node.getText() : node.getContentDescription();
        if (text != null && text.toString().toLowerCase(Locale.getDefault()).contains(wanted)) {
            for (AccessibilityNodeInfo n = node; n != null; n = n.getParent()) {
                if (n.isClickable()) return n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            if (tap(node.getChild(i), wanted, depth + 1)) return true;
        }
        return false;
    }

    void press(boolean home) {
        performGlobalAction(home ? GLOBAL_ACTION_HOME : GLOBAL_ACTION_BACK);
    }
}
