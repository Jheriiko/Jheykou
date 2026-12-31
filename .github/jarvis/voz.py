# Se ejecuta una sola vez: conecta Voz.java con la app.
import pathlib

d = pathlib.Path('app/src/main/java/com/zalexdev/stryker/jarvis')


def sub(f, old, new):
    p = d / f
    s = p.read_text()
    assert old in s, (f, old)
    p.write_text(s.replace(old, new))


A = 'JarvisActivity.java'
if 'Voz.say(' not in (d / A).read_text():
    sub(A, 'voice.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis");', 'Voz.say(this, voice, text);')
    sub(A, 'if (voice != null) voice.stop();', 'Voz.stop();\n        if (voice != null) voice.stop();')
    sub(A, 'if (voice != null && voice.isSpeaking()) listenAgain();',
        'if (Voz.speaking() || (voice != null && voice.isSpeaking())) listenAgain();')
    sub(A, 'android.speech.SpeechRecognizer.createSpeechRecognizer(this)', 'Voz.recognizer(this)')
    sub(A, 'RecognizerIntent.EXTRA_LANGUAGE, "es-CO"', 'RecognizerIntent.EXTRA_LANGUAGE, Voz.language(this)')
    B = 'BubbleVoice.java'
    sub(B, 'ears = SpeechRecognizer.createSpeechRecognizer(context);', 'Voz.stop();\n        ears = Voz.recognizer(context);')
    sub(B, 'RecognizerIntent.EXTRA_LANGUAGE, "es-CO"', 'RecognizerIntent.EXTRA_LANGUAGE, Voz.language(context)')
print('Voz conectada.')
