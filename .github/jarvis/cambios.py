import pathlib
import re

d = pathlib.Path('app/src/main/java/com/zalexdev/stryker/jarvis')


def sub(f, old, new):
    p = d / f
    s = p.read_text()
    assert old in s, (f, old)
    p.write_text(s.replace(old, new, 1))


sub('Tools.java', '        boolean approve(String question);\n',
    '        boolean approve(String question);\n        boolean confirm(String question);\n')
sub('Tools.java', '        return new JSONArray()\n', '''        return new JSONArray()
                .put(tool("chat_settings", "Ver o cambiar ajustes de la tarjeta de WhatsApp o Telegram. app: whatsapp o telegram. cuenta: número de cuenta de Telegram o vacío. ajuste vacío para verlos; o on, groups (valor si/no), from, to, max (número), style, business, name, excluded (texto). Telegram solo: auto, max, style, business, name", "app", "cuenta", "ajuste", "valor"))
                .put(tool("chat_read", "Lista los chats de WhatsApp o Telegram (chat vacío) o lee los mensajes de uno", "app", "cuenta", "chat"))
                .put(tool("chat_send", "Envía un mensaje a un chat de WhatsApp o Telegram de la lista", "app", "cuenta", "chat", "texto"))
''')
sub('Tools.java', '                case "open_app":', '''                case "chat_settings": return ChatTools.settings(activity, ui, a.getString("app"), a.optString("cuenta"), a.optString("ajuste"), a.optString("valor"));
                case "chat_read": return ChatTools.read(activity, ui, a.getString("app"), a.optString("cuenta"), a.optString("chat"));
                case "chat_send": return ChatTools.send(activity, ui, a.getString("app"), a.optString("cuenta"), a.getString("chat"), a.getString("texto"));
                case "open_app":''')

# approve() queda como está: control total para las órdenes del dueño.
sub('JarvisActivity.java', '    /** Tarjeta de aprobación dentro del chat.', '''    @Override
    public boolean confirm(String question) {
        if (cancelled) return false;
        AtomicBoolean yes = new AtomicBoolean();
        CountDownLatch latch = new CountDownLatch(1);
        runOnUiThread(() -> card(question, yes, latch));
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        return yes.get() && !cancelled;
    }

    /** Tarjeta de aprobación dentro del chat.''')

# WhatsApp: un interruptor por chat (encendido de fábrica), sin pausas ni filtro de temas.
# Contestar a mano solo descarta la respuesta que estaba en camino.
sub('WhatsApp.java', 'quietUntil.put(id, System.currentTimeMillis() + QUIET);', 'lastMessage.remove(id);')
sub('WhatsApp.java', '''        unschedule(id);
        cancel(c, id.hashCode());
        log(c, d.chat, "enviado: " + text);''', '''        lastMessage.remove(id);
        unschedule(id);
        cancel(c, id.hashCode());
        log(c, d.chat, "enviado: " + text);''')
sub('WhatsApp.java', '''        String mode = ChatStore.info(c, id).optString("mode");
        return "auto".equals(mode) || (!"borrador".equals(mode) && prefs(c).getBoolean("auto", false));
    }
''', '''        return enabled(ChatStore.info(c, id));
    }

    /** Interruptor del chat. Sin tocarlo está encendido. */
    static boolean enabled(JSONObject info) {
        String mode = info.optString("mode");
        return !"apagado".equals(mode) && !"borrador".equals(mode);
    }
''')
sub('WhatsApp.java', '        Long quiet = quietUntil.get(id);\n', '')
sub('WhatsApp.java', '''        return p.getBoolean("on", false) && System.currentTimeMillis() >= p.getLong("paused", 0)
                && inSchedule(p) && !excluded(p, info.optString("chat"))
                && !"apagado".equals(info.optString("mode"))
                && (quiet == null || System.currentTimeMillis() >= quiet);''', '''        return p.getBoolean("on", false) && inSchedule(p) && !excluded(p, info.optString("chat"))
                && enabled(info);''')
sub('WhatsApp.java', '''        if (DELICATE.matcher(message).find()) {
            log(c, d.chat, "tema delicado, sin borrador");
            info(c, id.hashCode(), d.chat, "Tema delicado: contesta tú.");
            return;
        }
''', '')
sub('WhatsApp.java', 'if (automatic(c, id) && !DELICATE.matcher(answer).find()) {', 'if (automatic(c, id)) {')
sub('WhatsApp.java', ''' Solo si piden "
                + "códigos o claves, préstamos o transferencias, hay una emergencia de salud o una pelea, "
                + "responde exactamente OMITIR.";''', '";')

sub('WhatsAppActivity.java', '        boolean paused = System.currentTimeMillis() < p.getLong("paused", 0);\n', '')
sub('WhatsAppActivity.java', '''                : paused ? "En pausa" : p.getBoolean("auto", false) ? "Respondiendo solo" : "Preparando borradores",
                14, access && on && !paused ? GREEN : SOFT));''', '''                : "Activo", 14, access && on ? GREEN : SOFT));''')
sub('WhatsAppActivity.java', '        toggle("Responder automáticamente", "auto");\n', '')
sub('WhatsAppActivity.java', '''        row(paused ? "Reanudar" : "Pausar 1 hora", null, v -> {
            p.edit().putLong("paused", paused ? 0 : System.currentTimeMillis() + 3600000).apply();
            draw();
        });
''', '')

sub('WhatsAppChatsActivity.java', '            bar.addView(tap("↗", 24, v -> openWhatsApp("")));\n',
    '            bar.addView(toggle(id));\n            bar.addView(tap("↗", 24, v -> openWhatsApp("")));\n')
sub('WhatsAppChatsActivity.java', '            row.setOnClickListener(', '            row.addView(toggle(chat));\n            row.setOnClickListener(')
sub('WhatsAppChatsActivity.java', 'status.setText(MODE_NAMES[mode(info)]);',
    'status.setText(WhatsApp.enabled(info) ? "Contesta la IA" : "Contestas tú");')
sub('WhatsAppChatsActivity.java', '"Modo de este chat", "Patrón', '"Patrón')
sub('WhatsAppChatsActivity.java', '''            if (which == 0) {
                new AlertDialog.Builder(this).setTitle("Modo de este chat")
                        .setSingleChoiceItems(MODE_NAMES, mode(info), (m, w) -> {
                            ChatStore.set(this, id, "mode", MODES[w]);
                            m.dismiss();
                        }).show();
            } else if (which == 1) {''', '''            if (which == 0) {''')
sub('WhatsAppChatsActivity.java', '} else if (which == 2) {', '} else if (which == 1) {')
sub('WhatsAppChatsActivity.java', '    private int dp(int value) {', '''    private android.widget.Switch toggle(String chat) {
        android.widget.Switch s = new android.widget.Switch(this);
        s.setChecked(WhatsApp.enabled(ChatStore.info(this, chat)));
        s.setOnCheckedChangeListener((v, on) -> ChatStore.set(this, chat, "mode", on ? "auto" : "apagado"));
        return s;
    }

    private int dp(int value) {''')

# El agente ya no tiene en WhatsApp un ajuste general de respuesta ni de silencio.
sub('ChatTools.java', '        SharedPreferences.Editor e = p.edit();\n',
    '''        if (!telegram && ("auto".equals(key) || "quiet".equals(key))) return "En WhatsApp se usa el interruptor de cada chat.";
        SharedPreferences.Editor e = p.edit();
''')

# Órdenes externas con palabra clave
sub('WhatsApp.java', '        if (news.isEmpty()) return;\n', '''        if (news.isEmpty()) return;
        if (!group && Remote.take(c, d.chat, shortcut, news)) {
            // La orden no se guarda en el historial: la palabra clave no llega a la IA de respuestas.
            for (Bundle m : news) lastIn = Math.max(lastIn, m.getLong("time"));
            ChatStore.set(c, id, "lastIn", lastIn);
            unschedule(id);
            return;
        }
''')
sub('JarvisActivity.java', '        listenIfAsked(getIntent());\n', '''        listenIfAsked(getIntent());
        chat.post(this::runRemote);
''')
sub('JarvisActivity.java', '    void stopFromButton() {', '''    void runRemote() {
        String order;
        while ((order = Remote.next()) != null) send(order);
    }

    void stopFromButton() {''')
sub('JarvisActivity.java', '        if (text.trim().isEmpty()) return;\n        stopListening();', '''        if (text.trim().isEmpty()) return;
        if (Remote.configure(this, text)) {
            input.setText("");
            return;
        }
        stopListening();''')

# Burbuja: escucha en segundo plano con tarjeta flotante
p = d / 'JarvisAccessibility.java'
s, n = re.subn(r'JarvisActivity a = JarvisActivity\.activeInstance;\s*if \(working && a != null\).*?\.putExtra\("listen", true\)\);',
               'BubbleVoice.tap(this, working);', p.read_text(), count=1, flags=re.S)
assert n == 1
p.write_text(s)

sub('JarvisActivity.java', '    void stopFromButton() {', '''    void fromBubble(String text) {
        byVoice = false;
        send(text);
    }

    void stopFromButton() {''')
sub('JarvisActivity.java', 'status.setText(text);', 'status.setText(text);\n            BubbleVoice.status(text);')
sub('JarvisActivity.java', 'bubble(text, false);', 'bubble(text, false);\n        BubbleVoice.answer(text);')
sub('JarvisActivity.java', 'runOnUiThread(() -> card(question, yes, latch));',
    'runOnUiThread(() -> card(question, yes, latch));\n        BubbleVoice.ask(question, yes, latch);')
sub('JarvisActivity.java', 'visible = true;', 'visible = true;\n        BubbleVoice.hide();')
# Atrás deja Jarvis vivo en segundo plano para que la burbuja pueda usarlo.
sub('JarvisActivity.java', 'else super.onBackPressed();', 'else moveTaskToBack(true);')
