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
                .put(tool("chat_settings", "Ver o cambiar ajustes de la tarjeta de WhatsApp o Telegram. app: whatsapp o telegram. cuenta: número de cuenta de Telegram o vacío. ajuste vacío para verlos; o on, auto, groups (valor si/no), from, to, max, quiet (número), style, business, name, excluded (texto). Telegram solo: auto, max, style, business, name", "app", "cuenta", "ajuste", "valor"))
                .put(tool("chat_read", "Lista los chats de WhatsApp o Telegram (chat vacío) o lee los mensajes de uno", "app", "cuenta", "chat"))
                .put(tool("chat_send", "Envía un mensaje a un chat de WhatsApp o Telegram de la lista", "app", "cuenta", "chat", "texto"))
''')
sub('Tools.java', '                case "open_app":', '''                case "chat_settings": return ChatTools.settings(activity, ui, a.getString("app"), a.optString("cuenta"), a.optString("ajuste"), a.optString("valor"));
                case "chat_read": return ChatTools.read(activity, ui, a.getString("app"), a.optString("cuenta"), a.optString("chat"));
                case "chat_send": return ChatTools.send(activity, ui, a.getString("app"), a.optString("cuenta"), a.getString("chat"), a.getString("texto"));
                case "open_app":''')

# Restaurar la confirmación real en todas las acciones delicadas
p = d / 'JarvisActivity.java'
s = p.read_text()
s, n = re.subn(r'public boolean approve\(String question\) \{.*?return false;\s*\}',
               'public boolean approve(String question) {\n        return confirm(question);\n    }', s, count=1, flags=re.S)
assert n == 1
p.write_text(s)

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
sub('WhatsApp.java', 'quietUntil.put(id, System.currentTimeMillis() + QUIET);',
    'quietUntil.put(id, System.currentTimeMillis() + p.getInt("quiet", 60) * 60000L);')
sub('WhatsAppActivity.java', 'v -> limit());\n', '''v -> limit());
        row("Silencio cuando contestas tú", p.getInt("quiet", 60) + " min",
                v -> edit("Minutos de silencio", "quiet"));
''')
sub('WhatsAppActivity.java', '    private void limit() {', '''    private void edit(String title, String key) {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setText(String.valueOf(WhatsApp.prefs(this).getInt(key, 60)));
        new AlertDialog.Builder(this).setTitle(title).setView(e)
                .setPositiveButton("Guardar", (d, w) -> {
                    try {
                        int n = Integer.parseInt(e.getText().toString());
                        WhatsApp.prefs(this).edit().putInt(key, n).apply();
                        draw();
                    } catch (NumberFormatException ignored) {
                    }
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void limit() {''')
