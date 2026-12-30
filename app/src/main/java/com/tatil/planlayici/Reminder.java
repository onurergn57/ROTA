package com.tatil.planlayici;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.CalendarContract;
import java.text.SimpleDateFormat;
import java.util.*;

public class Reminder extends BroadcastReceiver {
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("rota", 0); }

    private static long millis(String s) {
        try { return new SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US).parse(s).getTime(); }
        catch (Exception e) { return 0; }
    }

    private static PendingIntent alarm(Context c, String id, String title) {
        Intent i = new Intent(c, Reminder.class).setData(Uri.parse("rota://" + id)).putExtra("title", title);
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void schedule(Context c, String id, String title, long start) {
        if (start > System.currentTimeMillis())
            c.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                    start - 86400000L, alarm(c, id, title));
    }

    static synchronized void sync(Context c, String id, String title, String start, String end) {
        String key = title + "|" + start + "|" + end;
        String[] old = prefs(c).getString(id, "").split("\n");
        boolean same = old.length == 3 && old[0].equals(key);
        if (same && !old[1].equals("-1")) return;
        long event = -1;
        if (old.length == 3) deleteEvent(c, old[1]);
        try (Cursor q = c.getContentResolver().query(CalendarContract.Calendars.CONTENT_URI,
                new String[]{"_id"}, "calendar_access_level>=700", null, "isPrimary DESC")) {
            if (q != null && q.moveToFirst()) {
                ContentValues v = new ContentValues();
                v.put("calendar_id", q.getLong(0));
                v.put("title", "ROTA: " + title);
                v.put("dtstart", millis(start));
                v.put("dtend", Math.max(millis(end), millis(start) + 3600000L));
                v.put("eventTimezone", TimeZone.getDefault().getID());
                Uri u = c.getContentResolver().insert(CalendarContract.Events.CONTENT_URI, v);
                if (u != null) event = ContentUris.parseId(u);
            }
        } catch (Exception ignored) { }
        prefs(c).edit().putString(id, key + "\n" + event + "\n" + millis(start)).apply();
        if (!same) schedule(c, id, title, millis(start));
    }

    private static void deleteEvent(Context c, String event) {
        try {
            if (!event.equals("-1")) c.getContentResolver().delete(ContentUris.withAppendedId(
                    CalendarContract.Events.CONTENT_URI, Long.parseLong(event)), null, null);
        } catch (Exception ignored) { }
    }

    static synchronized void remove(Context c, String id) {
        String[] old = prefs(c).getString(id, "").split("\n");
        if (old.length == 3) deleteEvent(c, old[1]);
        c.getSystemService(AlarmManager.class).cancel(alarm(c, id, ""));
        prefs(c).edit().remove(id).apply();
    }

    @Override
    public void onReceive(Context c, Intent i) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) {
            for (Map.Entry<String, ?> e : prefs(c).getAll().entrySet()) {
                String[] p = e.getValue().toString().split("\n");
                if (p.length == 3) schedule(c, e.getKey(), p[0].split("\\|")[0], Long.parseLong(p[2]));
            }
            return;
        }
        NotificationManager n = c.getSystemService(NotificationManager.class);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            n.createNotificationChannel(new NotificationChannel("yol", "Yolculuk hatırlatma", NotificationManager.IMPORTANCE_HIGH));
            b = new Notification.Builder(c, "yol");
        } else b = new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_fg).setContentTitle("Yarın yola çıkacaksın!")
                .setContentText(i.getStringExtra("title")).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
        n.notify(i.getDataString().hashCode(), b.build());
    }
}
