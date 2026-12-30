package com.tatil.planlayici;

import android.app.*;
import android.content.*;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;
import java.io.*;
import java.net.*;

public class Installer extends BroadcastReceiver {
    private static boolean busy;

    static void start(Activity a, String url) {
        if (busy || !url.startsWith("https://github.com/onurergn57/")) return;
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(a, "Bu uygulamadan yüklemeye izin ver, sonra tekrar Güncellemeleri denetle.", Toast.LENGTH_LONG).show();
            a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName())));
            return;
        }
        busy = true;
        AlertDialog d = new AlertDialog.Builder(a).setTitle("ROTA").setMessage("Güncelleme indiriliyor…").setCancelable(false).show();
        new Thread(() -> {
            PackageInstaller pi = a.getPackageManager().getPackageInstaller();
            int id = -1;
            try {
                HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
                con.setConnectTimeout(20000);
                con.setReadTimeout(30000);
                int total = con.getContentLength();
                id = pi.createSession(new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL));
                try (PackageInstaller.Session s = pi.openSession(id)) {
                    try (InputStream in = con.getInputStream(); OutputStream out = s.openWrite("apk", 0, -1)) {
                        byte[] buf = new byte[65536];
                        long done = 0;
                        int n, last = -1;
                        while ((n = in.read(buf)) > 0) {
                            out.write(buf, 0, n);
                            done += n;
                            int pc = total > 0 ? (int) (done * 100 / total) : 0;
                            if (pc != last) {
                                last = pc;
                                a.runOnUiThread(() -> d.setMessage("Güncelleme indiriliyor… %" + pc));
                            }
                        }
                        if (total > 0 && done < total) throw new IOException("eksik indirme");
                        s.fsync(out);
                    }
                    int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                    s.commit(PendingIntent.getBroadcast(a, id, new Intent(a, Installer.class), flags).getIntentSender());
                }
            } catch (Exception e) {
                if (id != -1) try { pi.abandonSession(id); } catch (Exception ignored) { }
                a.runOnUiThread(() -> Toast.makeText(a, "Güncelleme indirilemedi. Tekrar dene.", Toast.LENGTH_LONG).show());
            }
            busy = false;
            a.runOnUiThread(() -> { try { d.dismiss(); } catch (Exception ignored) { } });
        }).start();
    }

    @Override
    public void onReceive(Context c, Intent i) {
        int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -999);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (ask != null) c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } else if (status != PackageInstaller.STATUS_SUCCESS && status != PackageInstaller.STATUS_FAILURE_ABORTED) {
            Toast.makeText(c, "Kurulamadı: " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE), Toast.LENGTH_LONG).show();
        }
    }
}
