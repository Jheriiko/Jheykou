# Manual de JARVIS para programar

Léelo antes de tocar código. Si contradice a tus reglas sobre la rama, manda este manual.

## Reglas
1. Trabaja en `jarvis-control-chats`. No crees ramas ni unas nada en `main` sin permiso.
2. Empieza con `git checkout jarvis-control-chats && git pull --ff-only`.
3. Un cambio pequeño por commit.
4. No leas archivos enteros grandes. Busca con `grep -n` y lee solo el trozo con `sed -n '10,60p'`.
5. No subas claves ni tokens. No borres permisos del manifest.
6. No cambies `approve`, `confirm` ni `Remote.java` sin permiso del dueño.

## Mapa (app/src/main/java/com/zalexdev/stryker/jarvis/)
- `Tools.java`: herramientas (lista en `schema()`, acciones en `run()`)
- `JarvisActivity.java`: pantalla, reglas y envío de mensajes (muy grande)
- `Agent.java`, `AiProvider.java`: conexión con la IA
- `ChatTools.java`, `ChatStore.java`: chats
- `WhatsApp*.java`, `Telegram*.java`: cada mensajería
- `Remote.java`: órdenes por WhatsApp
- `JarvisAccessibility.java`: leer y tocar la pantalla
- `Extras.java`: rutinas, recordatorios, historial

## Cuidado: .github/jarvis/cambios.py
Al compilar, este script modifica `Tools`, `JarvisActivity`, `WhatsApp` y `WhatsAppActivity` buscando fragmentos exactos.
- No ejecutes el script y luego hagas commit del resultado: la compilación fallaría.
- Si cambias una línea que el script busca, actualiza también el script.
- Antes de subir, pruébalo y deshaz (con tus cambios ya en commit):
  `python3 .github/jarvis/cambios.py && git checkout -- app`

## Receta: añadir una herramienta
1. En `schema()`: `.put(tool("nombre", "Qué hace", "parametro"))`
2. En `run()`: `case "nombre": return miFuncion(a.getString("parametro"));`
3. Si hace algo delicado, pide `ui.approve("¿...?")` antes.
4. En `friendly()` de `JarvisActivity`: `case "nombre": return "Nombre visible";`

## Compilar
    git push
    gh workflow run 'Compilar Jeykou Firmado' --ref jarvis-control-chats
    sleep 60; gh run list --branch jarvis-control-chats --limit 1
No uses `gh run watch`. La primera compilación de TDLib tarda mucho.

## Depurar
1. `gh run view ID --log-failed | grep -m5 -B2 -A4 'error:\|AssertionError'`
2. `AssertionError` en `cambios.py`: ya no encuentra un fragmento. Compáralo con el archivo.
3. `cannot find symbol`: falta un import o el nombre está mal escrito.
4. Corrige solo el primer error y vuelve a compilar. Máximo 3 intentos; después muestra el error al dueño.
5. Si la app se cierra: `cat /sdcard/Stryker/jarvis-crash.txt` (desde la máquina virtual puede estar en `/host/jarvis-crash.txt`).

## Terminar
`gh run download ID -D /host/apk-ID` y di la ruta. Compilar no prueba que funcione: pide al dueño que instale y pruebe.

## Errores resueltos
Anota aquí cada uno: síntoma, causa y arreglo.
