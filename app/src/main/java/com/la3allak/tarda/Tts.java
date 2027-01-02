package com.la3allak.tarda;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.Locale;

/** Reads a hadith's written explanation aloud with the phone's Arabic voice. */
final class Tts {
    private Tts() {}

    private static TextToSpeech tts;
    private static boolean ready;
    private static String pending;

    static void speak(Context c, String text) {
        pending = text.length() > 20000 ? text.substring(0, 20000) : text;
        if (ready) {
            start();
            return;
        }
        if (tts != null) return;
        tts = new TextToSpeech(c.getApplicationContext(), status -> {
            if (status != TextToSpeech.SUCCESS || tts.setLanguage(new Locale("ar")) < TextToSpeech.LANG_AVAILABLE) {
                done("noar");
                stop();
                return;
            }
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override
                public void onStart(String id) {
                }

                @Override
                public void onDone(String id) {
                    if ("last".equals(id)) done("");
                }

                @Override
                public void onError(String id) {
                    done("err");
                }
            });
            ready = true;
            start();
        });
    }

    /** The engine takes limited text at a time, so it is queued in pieces cut at spaces. */
    private static void start() {
        if (pending == null) return;
        String t = pending;
        pending = null;
        tts.stop();
        int from = 0;
        while (from < t.length()) {
            int to = Math.min(t.length(), from + 1500);
            if (to < t.length()) {
                int sp = t.lastIndexOf(' ', to);
                if (sp > from) to = sp;
            }
            tts.speak(t.substring(from, to), from == 0 ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, null,
                    to >= t.length() ? "last" : "p" + from);
            from = to;
        }
    }

    private static void done(String why) {
        MainActivity.runJs("window.lqTtsDone&&window.lqTtsDone('" + why + "')");
    }

    static void stop() {
        pending = null;
        if (tts != null) {
            tts.stop();
            if (!ready) {
                tts.shutdown();
                tts = null;
            }
        }
    }
}
