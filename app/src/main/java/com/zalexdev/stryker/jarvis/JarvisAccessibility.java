package com.zalexdev.stryker.jarvis;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction;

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

    private static final int MAX_ITEMS = 150;
    private static final int MAX_CHARS = 3700;
    private static final String STALE = "Ese ID ya no es válido. Vuelve a usar read_screen.";
    private final List<Item> items = new ArrayList<>();

    private static final class Item {
        AccessibilityNodeInfo node;
        String label;
        Rect bounds;
    }

    synchronized String readScreen() {
        items.clear();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return "No pude leer la pantalla.";
        StringBuilder out = new StringBuilder("App: ").append(root.getPackageName()).append('\n');
        walk(root, out);
        if (out.length() > MAX_CHARS) out.append("(hay más elementos: usa scroll)\n");
        return items.isEmpty() ? "No hay elementos visibles." : out.toString();
    }

    private void walk(AccessibilityNodeInfo n, StringBuilder out) {
        if (n == null || items.size() >= MAX_ITEMS || out.length() > MAX_CHARS) return;
        String label = label(n);
        boolean interactive = n.isClickable() || n.isEditable() || n.isScrollable();
        if (n.isVisibleToUser() && (interactive || !label.isEmpty())) {
            Item item = new Item();
            item.node = n;
            item.label = label;
            item.bounds = new Rect();
            n.getBoundsInScreen(item.bounds);
            items.add(item);
            // hideCodes solo sobre el texto: aplicado a todo, borraría coordenadas.
            out.append('[').append(items.size()).append("] ").append(type(n))
                    .append(" \"").append(Tools.hideCodes(label)).append('"');
            if (n.isClickable()) out.append(" clickable");
            if (n.isEditable()) out.append(" editable");
            if (n.isScrollable()) out.append(" scrollable");
            if (!n.isEnabled()) out.append(" desactivado");
            if (n.isCheckable()) out.append(n.isChecked() ? " marcado" : " sin marcar");
            out.append(' ').append(item.bounds.toShortString()).append('\n');
        }
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i), out);
    }

    private static String label(AccessibilityNodeInfo n) {
        if (n.isPassword()) return "(contraseña oculta)";
        CharSequence text = n.getText();
        if (text == null || text.length() == 0) text = n.getContentDescription();
        if (text == null) return "";
        String s = text.toString().replace('\n', ' ').trim();
        return s.length() > 120 ? s.substring(0, 120) + "…" : s;
    }

    private static String type(AccessibilityNodeInfo n) {
        if (n.isEditable()) return "Campo de texto";
        String c = String.valueOf(n.getClassName());
        if (c.endsWith("Switch")) return "Interruptor";
        if (c.endsWith("CheckBox")) return "Casilla";
        if (c.endsWith("RadioButton")) return "Opción";
        if (c.endsWith("Button")) return "Botón";
        if (c.contains("Image")) return "Imagen";
        if (n.isScrollable()) return "Lista";
        if (c.endsWith("TextView")) return "Texto";
        return "Elemento";
    }

    /** Devuelve el elemento solo si sigue siendo el mismo que se leyó. */
    private Item item(int id) {
        if (id < 1 || id > items.size()) return null;
        Item item = items.get(id - 1);
        if (!item.node.refresh() || !item.node.isVisibleToUser()) return null;
        Rect now = new Rect();
        item.node.getBoundsInScreen(now);
        return now.equals(item.bounds) && label(item.node).equals(item.label) ? item : null;
    }

    /** Nombre del elemento para la pregunta de aprobación. */
    synchronized String describe(int id) {
        if (id < 1 || id > items.size()) return "elemento " + id;
        Item item = items.get(id - 1);
        return "[" + id + "] " + type(item.node) + " «" + item.label + "»";
    }

    synchronized boolean isPassword(int id) {
        return id >= 1 && id <= items.size() && items.get(id - 1).node.isPassword();
    }

    synchronized String tap(int id) {
        Item item = item(id);
        if (item == null) return STALE;
        AccessibilityNodeInfo n = item.node;
        while (n != null && !n.isClickable()) n = n.getParent();
        if (n == null || !n.isEnabled()) return "Ese elemento no se puede tocar.";
        return n.performAction(AccessibilityNodeInfo.ACTION_CLICK) ? "Tocado." : "No se pudo tocar.";
    }

    synchronized String typeText(int id, String text) {
        Item item = item(id);
        if (item == null) return STALE;
        if (!item.node.isEditable()) return "Ese elemento no es un campo editable.";
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        return item.node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                ? "Texto escrito." : "No se pudo escribir.";
    }

    synchronized String scroll(String direction) {
        boolean down = "down".equals(direction);
        if (!down && !"up".equals(direction)) return "Usa up o down.";
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return "No pude leer la pantalla.";
        // Primero un contenedor vertical; si no lo declara, cualquiera desplazable.
        AccessibilityNodeInfo target = null;
        if (Build.VERSION.SDK_INT >= 23) {
            target = scrollable(root, down ? AccessibilityAction.ACTION_SCROLL_DOWN
                    : AccessibilityAction.ACTION_SCROLL_UP);
        }
        int action = down ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
        if (target == null) target = scrollable(root, null);
        if (target == null) return "No hay nada para desplazar.";
        boolean ok = target.performAction(action);
        items.clear();
        return ok ? "Desplazado. Usa read_screen para ver lo nuevo." : "No se puede desplazar más.";
    }

    private static AccessibilityNodeInfo scrollable(AccessibilityNodeInfo n, AccessibilityAction needed) {
        if (n == null) return null;
        if (n.isVisibleToUser() && n.isScrollable()
                && (needed == null || n.getActionList().contains(needed))) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo found = scrollable(n.getChild(i), needed);
            if (found != null) return found;
        }
        return null;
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
