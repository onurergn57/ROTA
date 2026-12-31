package com.tatil.planlayici;

import android.app.*;
import android.content.*;
import android.content.pm.PackageInstaller;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.widget.Toast;
import java.io.*;

public class Installer extends BroadcastReceiver {
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("indirme", 0); }

    private static int status(DownloadManager m, long id) {
        try (Cursor q = m.query(new DownloadManager.Query().setFilterById(id))) {
            return q != null && q.moveToFirst() ? q.getInt(q.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) : 0;
        }
    }

    private static void toast(Context c, String s) {
        new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(c, s, Toast.LENGTH_LONG).show());
    }

    static int progress(Context c, String version) {
        long id = prefs(c).getLong("id", -1);
        if (id == -1 || !version.equals(prefs(c).getString("surum", ""))) return -1;
        try (Cursor q = c.getSystemService(DownloadManager.class).query(new DownloadManager.Query().setFilterById(id))) {
            if (q == null || !q.moveToFirst()) return -1;
            int s = q.getInt(q.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            if (s == DownloadManager.STATUS_SUCCESSFUL) return 100;
            if (s == DownloadManager.STATUS_FAILED) return -1;
            long done = q.getLong(q.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
            long total = q.getLong(q.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
            return total > 0 ? (int) Math.min(99, done * 100 / total) : 0;
        }
    }

    static void download(Activity a, String url, String version) {
        if (!url.toLowerCase(java.util.Locale.ROOT).startsWith("https://github.com/onurergn57/")) { toast(a, "İndirme adresi tanınmadı."); return; }
        DownloadManager m = a.getSystemService(DownloadManager.class);
        long id = prefs(a).getLong("id", -1);
        if (id != -1 && version.equals(prefs(a).getString("surum", ""))) {
            int s = status(m, id);
            if (s == DownloadManager.STATUS_SUCCESSFUL) return;
            if (s == DownloadManager.STATUS_RUNNING || s == DownloadManager.STATUS_PENDING || s == DownloadManager.STATUS_PAUSED) {
                toast(a, "Güncelleme iniyor. Bildirimlerden takip edebilirsin.");
                return;
            }
        }
        if (id != -1) m.remove(id);
        id = m.enqueue(new DownloadManager.Request(Uri.parse(url))
                .setTitle("ROTA " + version + " indiriliyor")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationInExternalFilesDir(a, null, "rota-" + version + ".apk"));
        prefs(a).edit().putLong("id", id).putString("surum", version).apply();
        toast(a, "İndirme arka planda başladı. Bitince bildirim gelecek.");
    }

    static void install(Activity a) {
        long id = prefs(a).getLong("id", -1);
        DownloadManager m = a.getSystemService(DownloadManager.class);
        if (id == -1 || status(m, id) != DownloadManager.STATUS_SUCCESSFUL) return;
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            toast(a, "Yüklemeye izin ver, sonra Güncellemeleri denetle düğmesine tekrar bas.");
            a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName())));
            return;
        }
        toast(a, "Kurulum hazırlanıyor…");
        new Thread(() -> {
            PackageInstaller pi = a.getPackageManager().getPackageInstaller();
            try {
                int sid = pi.createSession(new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL));
                try (PackageInstaller.Session s = pi.openSession(sid)) {
                    try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(m.openDownloadedFile(id));
                         OutputStream out = s.openWrite("apk", 0, -1)) {
                        byte[] buf = new byte[65536];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                        s.fsync(out);
                    }
                    int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                    s.commit(PendingIntent.getBroadcast(a, sid, new Intent(a, Installer.class), flags).getIntentSender());
                }
            } catch (Exception e) {
                toast(a, "Güncelleme kurulamadı. Tekrar dene.");
            }
        }).start();
    }

    @Override
    public void onReceive(Context c, Intent i) {
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) {
            Intent app = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (Build.VERSION.SDK_INT < 29 || Settings.canDrawOverlays(c)) {
                try { c.startActivity(app); } catch (Exception ignored) { }
            }
            NotificationManager n = c.getSystemService(NotificationManager.class);
            n.cancel(3);
            if (Build.VERSION.SDK_INT < 29 || Settings.canDrawOverlays(c)) return;
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) {
                n.createNotificationChannel(new NotificationChannel("guncel", "Güncellemeler", NotificationManager.IMPORTANCE_DEFAULT));
                b = new Notification.Builder(c, "guncel");
            } else b = new Notification.Builder(c);
            b.setSmallIcon(R.drawable.ic_fg).setContentTitle("ROTA güncellendi").setContentText("Açmak için dokun.")
                    .setAutoCancel(true).setContentIntent(PendingIntent.getActivity(c, 4, app, PendingIntent.FLAG_IMMUTABLE));
            n.notify(3, b.build());
            return;
        }
        if (DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(i.getAction())) {
            long id = i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -2);
            if (id != prefs(c).getLong("id", -1)) return;
            if (status(c.getSystemService(DownloadManager.class), id) != DownloadManager.STATUS_SUCCESSFUL) {
                toast(c, "Güncelleme indirilemedi.");
                return;
            }
            NotificationManager n = c.getSystemService(NotificationManager.class);
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) {
                n.createNotificationChannel(new NotificationChannel("guncel", "Güncellemeler", NotificationManager.IMPORTANCE_DEFAULT));
                b = new Notification.Builder(c, "guncel");
            } else b = new Notification.Builder(c);
            Intent open = new Intent(c, MainActivity.class).putExtra("kur", true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            b.setSmallIcon(R.drawable.ic_fg).setContentTitle("ROTA " + prefs(c).getString("surum", "") + " indirildi")
                    .setContentText("Güncellemek için dokun.").setAutoCancel(true)
                    .setContentIntent(PendingIntent.getActivity(c, 3, open,
                            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            n.notify(3, b.build());
            return;
        }
        int s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -999);
        if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (ask != null) c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } else if (s != PackageInstaller.STATUS_SUCCESS && s != PackageInstaller.STATUS_FAILURE_ABORTED) {
            toast(c, "Kurulamadı: " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
        }
    }
}
