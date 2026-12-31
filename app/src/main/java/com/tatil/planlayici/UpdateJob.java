package com.tatil.planlayici;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.os.Build;
import java.io.InputStream;
import java.net.URL;
import java.util.Scanner;
import org.json.*;

public class UpdateJob extends JobService {
    static void plan(Context c) {
        JobScheduler s = c.getSystemService(JobScheduler.class);
        if (s.getPendingJob(1) != null) return;
        s.schedule(new JobInfo.Builder(1, new ComponentName(c, UpdateJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(3 * 60 * 60 * 1000L).setPersisted(true).build());
    }

    @Override
    public boolean onStartJob(JobParameters p) {
        new Thread(() -> {
            try { check(); } catch (Exception ignored) { }
            jobFinished(p, false);
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters p) { return false; }

    private static boolean newer(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < 3; i++) {
            int d = (i < x.length ? Integer.parseInt(x[i]) : 0) - (i < y.length ? Integer.parseInt(y[i]) : 0);
            if (d != 0) return d > 0;
        }
        return false;
    }

    private void check() throws Exception {
        JSONObject j;
        try (InputStream in = new URL("https://api.github.com/repos/onurergn57/ROTA/releases/latest").openStream()) {
            j = new JSONObject(new Scanner(in, "UTF-8").useDelimiter("\\A").next());
        }
        String v = j.getString("tag_name").replaceFirst("^[vV]", "");
        SharedPreferences prefs = getSharedPreferences("guncelleme", 0);
        if (!newer(v, getPackageManager().getPackageInfo(getPackageName(), 0).versionName)
                || v.equals(prefs.getString("bildirilen", ""))) return;
        String apk = null;
        JSONArray a = j.getJSONArray("assets");
        for (int i = 0; i < a.length(); i++) {
            JSONObject f = a.getJSONObject(i);
            if (f.getString("name").endsWith(".apk")) apk = f.getString("browser_download_url");
        }
        NotificationManager n = getSystemService(NotificationManager.class);
        if (apk == null || !n.areNotificationsEnabled()) return;
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            n.createNotificationChannel(new NotificationChannel("guncel", "Güncellemeler", NotificationManager.IMPORTANCE_DEFAULT));
            b = new Notification.Builder(this, "guncel");
        } else b = new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_fg).setContentTitle("ROTA güncellemesi var: " + v)
                .setContentText("İndirip kurmak için dokun.")
                .setStyle(new Notification.BigTextStyle().bigText(j.optString("body", "") + "\nİndirip kurmak için dokun.")).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(this, 2,
                        new Intent(this, MainActivity.class).putExtra("guncelle", true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE));
        n.notify(2, b.build());
        prefs.edit().putString("bildirilen", v).apply();
    }
}
