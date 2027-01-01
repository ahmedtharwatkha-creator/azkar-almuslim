package com.la3allak.tarda;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Shows the dhikr that is due and sets the next one. Also after restart, update or time change. */
public class DhikrReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        if (intent != null && Dhikr.A_FIRE.equals(intent.getAction())) {
            long at = intent.getLongExtra("at", 0), now = System.currentTimeMillis();
            if (at == 0 || at != Dhikr.prefs(c).getLong("next", -1)) return;
            if (now - at < 30 * 60_000L) Dhikr.show(c, intent.getIntExtra("k", 3));
            Dhikr.schedule(c, Math.max(now, at) + 60_000L);
            return;
        }
        Dhikr.schedule(c);
    }
}
