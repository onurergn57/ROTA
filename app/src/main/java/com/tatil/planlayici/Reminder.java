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
            exact(c, start - 86400000L, alarm(c, id, title));
    }

    private static PendingIntent ask(Context c, String id, String title) {
        Intent i = new Intent(c, Reminder.class).setData(Uri.parse("rota://son/" + id)).putExtra("title", title).putExtra("son", id);
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void askLater(Context c, String id, String title, long end) {
        if (end > System.currentTimeMillis())
            exact(c, end, ask(c, id, title));
    }

    private static Notification.Action answer(Context c, String id, String value, String label) {
        Intent i = new Intent(c, Reminder.class).setData(Uri.parse("rota://cevap/" + id + "/" + value))
                .putExtra("id", id).putExtra("cevap", value);
        return new Notification.Action.Builder(0, label, PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_IMMUTABLE)).build();
    }

    private static PendingIntent early(Context c, String id, String title) {
        Intent i = new Intent(c, Reminder.class).setData(Uri.parse("rota://iki/" + id)).putExtra("title", title).putExtra("iki", id);
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void twoDays(Context c, String id, String title, long start) {
        long at = start - 2 * 86400000L;
        if (at > System.currentTimeMillis())
            exact(c, at, early(c, id, title));
    }

    private static void exact(Context c, long time, PendingIntent p) {
        AlarmManager a = c.getSystemService(AlarmManager.class);
        if (Build.VERSION.SDK_INT < 31 || a.canScheduleExactAlarms())
            a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, p);
        else a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, p);
    }

    static synchronized void sync(Context c, String id, String title, String start, String end) {
        String key = title + "|" + start + "|" + end;
        String[] old = prefs(c).getString(id, "").split("\n");
        askLater(c, id, title, millis(end));
        twoDays(c, id, title, millis(start));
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
        c.getSystemService(AlarmManager.class).cancel(ask(c, id, ""));
        c.getSystemService(AlarmManager.class).cancel(early(c, id, ""));
        prefs(c).edit().remove(id).apply();
    }

    @Override
    public void onReceive(Context c, Intent i) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) {
            for (Map.Entry<String, ?> e : prefs(c).getAll().entrySet()) {
                String[] p = e.getValue().toString().split("\n");
                if (p.length == 3) {
                    String[] k = p[0].split("\\|");
                    schedule(c, e.getKey(), k[0], Long.parseLong(p[2]));
                    askLater(c, e.getKey(), k[0], millis(k[2]));
                    twoDays(c, e.getKey(), k[0], Long.parseLong(p[2]));
                }
            }
            return;
        }
        NotificationManager n = c.getSystemService(NotificationManager.class);
        String cevap = i.getStringExtra("cevap"), son = i.getStringExtra("son");
        if (cevap != null) {
            String id = i.getStringExtra("id");
            c.getSharedPreferences("cevap", 0).edit().putString(id, cevap).apply();
            n.cancel(("son" + id).hashCode());
            return;
        }
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            n.createNotificationChannel(new NotificationChannel("yol", "Yolculuk hatırlatma", NotificationManager.IMPORTANCE_HIGH));
            b = new Notification.Builder(c, "yol");
        } else b = new Notification.Builder(c);
        String title = i.getStringExtra("title"), heading, text, detail;
        Intent open = new Intent(c, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        String trip = son != null ? son : i.getStringExtra("iki") != null ? i.getStringExtra("iki") : i.getData().getHost();
        String bag = c.getSharedPreferences("valiz", 0).getString(trip, "0");
        if (son != null) {
            heading = "Bu tatil yapıldı mı?";
            text = detail = title;
            b.addAction(answer(c, son, "1", "Yapıldı")).addAction(answer(c, son, "0", "Yapılmadı"));
        } else {
            open.setData(Uri.parse("rota://valiz/" + trip)).putExtra("valiz", trip);
            if (i.getStringExtra("iki") != null) {
                if (bag.startsWith("1")) return;
                heading = "2 gün sonra " + title + " rotası başlıyor";
                text = detail = "Valizini hazırla.";
            } else {
                heading = "Yarın " + title + " rotası başlıyor";
                String missing = bag.substring(1);
                text = missing.isEmpty() ? "Valizin hazır ✅" : "Valizindeki eksikleri unutma, kontrol etmek için dokun.";
                detail = missing.isEmpty() ? text : text + "\nEksikler: " + missing;
            }
        }
        PendingIntent tap = PendingIntent.getActivity(c, trip.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        if (i.getStringExtra("iki") != null) b.addAction(new Notification.Action.Builder(0, "Valizi hazırla", tap).build());
        b.setSmallIcon(R.drawable.ic_fg).setContentTitle(heading).setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(detail)).setAutoCancel(true).setContentIntent(tap);
        n.notify(son != null ? ("son" + son).hashCode() : i.getData().toString().hashCode(), b.build());
    }
}
