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

    @Override protected void onServiceConnected() {
        instance = this;
        showButton(getSharedPreferences("jarvis", MODE_PRIVATE).getBoolean("floating", true));
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}
    @Override public void onInterrupt() {}

    @Override
    public void onDestroy() {
        showButton(false);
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

    // --- Gestos y espera ---

    private boolean gesture(float x1, float y1, float x2, float y2, long ms) {
        android.graphics.Path path = new android.graphics.Path();
        path.moveTo(x1, y1);
        path.lineTo(x2, y2);
        return dispatchGesture(new android.accessibilityservice.GestureDescription.Builder()
                .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, ms))
                .build(), null, null);
    }

    synchronized String longPress(int id) {
        Item item = item(id);
        if (item == null) return STALE;
        boolean ok = gesture(item.bounds.exactCenterX(), item.bounds.exactCenterY(),
                item.bounds.exactCenterX(), item.bounds.exactCenterY(), 800);
        items.clear();
        return ok ? "Mantenido pulsado. Usa read_screen." : "No se pudo.";
    }

    /** direction es hacia dónde se mueve el dedo. */
    synchronized String swipe(String direction) {
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        float w = m.widthPixels, h = m.heightPixels, x = w / 2, y = h / 2;
        float dx = 0, dy = 0;
        if ("left".equals(direction)) dx = -w * 0.35f;
        else if ("right".equals(direction)) dx = w * 0.35f;
        else if ("up".equals(direction)) dy = -h * 0.3f;
        else if ("down".equals(direction)) dy = h * 0.3f;
        else return "Usa left, right, up o down.";
        items.clear();
        return gesture(x - dx, y - dy, x + dx, y + dy, 300) ? "Deslizado. Usa read_screen." : "No se pudo.";
    }

    String waitFor(String text, int seconds, java.util.function.BooleanSupplier cancelled) {
        String wanted = text.trim().toLowerCase(Locale.getDefault());
        if (wanted.isEmpty()) return "Falta el texto.";
        long end = System.currentTimeMillis() + Math.max(1, Math.min(30, seconds)) * 1000L;
        while (!cancelled.getAsBoolean()) {
            if (visible(getRootInActiveWindow(), wanted, 0)) return readScreen();
            if (System.currentTimeMillis() >= end) return "No apareció «" + text + "».";
            try { Thread.sleep(400); } catch (InterruptedException e) { break; }
        }
        return "Cancelado.";
    }

    private static boolean visible(AccessibilityNodeInfo n, String wanted, int depth) {
        if (n == null || depth > 40 || n.isPassword()) return false;
        if (n.isVisibleToUser()
                && Math.max(match(n.getText(), wanted), match(n.getContentDescription(), wanted)) > 0) return true;
        for (int i = 0; i < n.getChildCount(); i++) {
            if (visible(n.getChild(i), wanted, depth + 1)) return true;
        }
        return false;
    }

    // --- Botón flotante ---

    private android.widget.TextView button;
    private static volatile boolean working;

    static void working(boolean on) {
        working = on;
        JarvisAccessibility s = instance;
        if (s != null && s.button != null) s.button.post(s::paint);
    }

    private void paint() {
        if (button == null) return;
        button.setText("");
        button.setContentDescription(working ? "Detener a Jarvis" : "Hablar con Jarvis");
        // Imagen propia si existe ui/jarvis/boton.png; al trabajar siempre se ve "detener".
        String path = getSharedPreferences("jarvis", MODE_PRIVATE).getString("button_image", "");
        android.graphics.Bitmap own = working || path.isEmpty() ? null : android.graphics.BitmapFactory.decodeFile(path);
        button.setBackground(own == null ? new Logo(working)
                : new android.graphics.drawable.BitmapDrawable(getResources(), own));
    }

    /** El orbe de Jarvis; mientras trabaja se vuelve rojo con el símbolo de detener. */
    private static final class Logo extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final boolean stop;

        Logo(boolean stop) { this.stop = stop; }

        @Override
        public void draw(android.graphics.Canvas c) {
            float x = getBounds().exactCenterX(), y = getBounds().exactCenterY();
            float r = Math.min(getBounds().width(), getBounds().height()) / 2f;
            int light = stop ? 0xFFFF8B8B : 0xFFE06BFF, dark = stop ? 0xFFC62828 : 0xFF6A3CFF;

            p.setShader(null);
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(0xF0140B24);
            c.drawCircle(x, y, r, p);

            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(r * 0.07f);
            p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            android.graphics.RectF ring = new android.graphics.RectF(x - r * .82f, y - r * .82f, x + r * .82f, y + r * .82f);
            p.setColor(light);
            c.drawArc(ring, -60, 100, false, p);
            c.drawArc(ring, 120, 100, false, p);
            p.setColor(dark);
            c.drawArc(ring, 55, 50, false, p);
            c.drawArc(ring, 235, 50, false, p);

            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setShader(new android.graphics.RadialGradient(x - r * .2f, y - r * .2f, r * .85f,
                    new int[]{0xFFFFFFFF, light, dark}, new float[]{0f, .4f, 1f},
                    android.graphics.Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r * .58f, p);

            if (stop) {
                p.setShader(null);
                p.setColor(0xFFFFFFFF);
                c.drawRoundRect(new android.graphics.RectF(x - r * .2f, y - r * .2f, x + r * .2f, y + r * .2f),
                        r * .06f, r * .06f, p);
            }
        }

        @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    void showButton(boolean on) {
        android.view.WindowManager wm = (android.view.WindowManager) getSystemService(WINDOW_SERVICE);
        if (!on) {
            if (button != null) {
                try { wm.removeView(button); } catch (Exception ignored) {}
            }
            button = null;
            return;
        }
        if (button != null) return;
        int size = Math.round(52 * getResources().getDisplayMetrics().density);
        android.view.WindowManager.LayoutParams at = new android.view.WindowManager.LayoutParams(size, size,
                android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                android.graphics.PixelFormat.TRANSLUCENT);
        at.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
        at.y = size * 4;
        button = new android.widget.TextView(this);
        button.setGravity(android.view.Gravity.CENTER);
        final float[] down = new float[4];
        final boolean[] moved = new boolean[1];
        button.setOnTouchListener((v, e) -> {
            switch (e.getAction()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    down[0] = e.getRawX(); down[1] = e.getRawY(); down[2] = at.x; down[3] = at.y;
                    moved[0] = false;
                    break;
                case android.view.MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - down[0], dy = e.getRawY() - down[1];
                    // Una vez que se considera arrastre, se queda así aunque vuelva cerca del origen.
                    if (!moved[0] && Math.abs(dx) + Math.abs(dy) > size / 3f) moved[0] = true;
                    if (moved[0]) {
                        at.x = (int) (down[2] + dx);
                        at.y = (int) (down[3] + dy);
                        try { wm.updateViewLayout(v, at); } catch (Exception ignored) {}
                    }
                    break;
                }
                case android.view.MotionEvent.ACTION_UP:
                    if (!moved[0]) {
                        JarvisActivity a = JarvisActivity.activeInstance;
                        if (working && a != null) a.stopFromButton();
                        else startActivity(new android.content.Intent(this, JarvisActivity.class)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                                        | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                .putExtra("listen", true));
                    }
                    break;
                default:
                    break;
            }
            return true;
        });
        paint();
        try {
            wm.addView(button, at);
        } catch (Exception e) {
            button = null;
        }
    }

    void press(boolean home) {
        performGlobalAction(home ? GLOBAL_ACTION_HOME : GLOBAL_ACTION_BACK);
    }
}
