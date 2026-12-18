package com.la3allak.tarda;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import androidx.core.content.ContextCompat;

/**
 * The alarm for a prayer time went off: play the adhan and set the alarm for the next prayer.
 * Also sets the alarm again after a restart, an app update or a change of time or time zone.
 */
public class AdhanReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        String a = intent != null ? intent.getAction() : null;
        if (Adhan.A_FIRE.equals(a)) {
            long at = intent.getLongExtra("at", 0);
            int idx = intent.getIntExtra("i", 1);
            long now = System.currentTimeMillis();
            boolean on = Adhan.prefs(c).getBoolean("on", false);
            // Only the alarm this app set counts (the receiver is open to the system's restart messages).
            if (at == 0 || at != Adhan.prefs(c).getLong("next", -1)) return;
            // Skip an adhan that comes far too late (for example the phone was off).
            if (on && now - at < 10 * 60_000L) {
                Intent s = new Intent(c, AdhanService.class).setAction(Adhan.A_FIRE).putExtra("i", idx);
                try {
                    ContextCompat.startForegroundService(c, s);
                } catch (Exception ignored) {
                }
            }
            Adhan.schedule(c, Math.max(now, at) + 60_000L);
            return;
        }
        // Boot, app update, time or time zone change.
        Adhan.schedule(c);
    }
}
