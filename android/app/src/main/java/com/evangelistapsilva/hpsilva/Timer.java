package com.evangelistapsilva.hpsilva;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Estado do cronômetro compartilhado entre a tela, a janelinha mini, o alarme e as notificações. */
public final class Timer {
    static final String CH_RUN = "contagem";
    static final String CH_ALARM = "alarme";
    static final int NOTIF_RUN = 1;
    static final int NOTIF_ALARM = 2;
    static final long MAX = 359_999_000L; // 99:59:59
    private static final long[] VIBRAR = {0, 600, 400, 600, 400, 600};

    public static String state = "idle"; // idle | running | paused | done
    public static long endAt = 0;
    public static long remaining = 300_000;
    public static long total = 300_000;
    public static boolean over = false;
    public static boolean sound = true;
    public static int bg = 0xFF0F1A24;
    public static int fg = 0xFFF2F6F8;
    public static int ac = 0xFFFF5A36;
    public static boolean alarmFired = false;
    private static String lastSched = "";

    private Timer() {}

    public static long rem() {
        return "running".equals(state) ? endAt - System.currentTimeMillis() : remaining;
    }

    public static void toggle(Context c) {
        long agora = System.currentTimeMillis();
        if ("running".equals(state)) {
            remaining = Math.max(0, endAt - agora);
            state = "paused";
        } else if ("done".equals(state)) {
            state = "idle";
            remaining = total;
            cancelAlarmNotif(c);
        } else if (remaining > 0) {
            endAt = agora + remaining;
            state = "running";
        }
        sync(c);
    }

    public static void adjust(Context c, long segundos) {
        long delta = segundos * 1000;
        if ("done".equals(state)) {
            if (delta > 0) {
                state = "idle";
                remaining = delta;
                total = delta;
                cancelAlarmNotif(c);
                sync(c);
            }
            return;
        }
        long novo = Math.max(0, Math.min(MAX, rem() + delta));
        if ("running".equals(state)) endAt = System.currentTimeMillis() + novo;
        else remaining = novo;
        total = "idle".equals(state) ? novo : Math.max(novo, Math.min(MAX, total + delta));
        if ("running".equals(state) && novo <= 0) {
            state = "done";
            remaining = 0;
        }
        sync(c);
    }

    public static void reset(Context c) {
        state = "idle";
        remaining = total;
        cancelAlarmNotif(c);
        sync(c);
    }

    public static void check(Context c) {
        if ("running".equals(state) && System.currentTimeMillis() >= endAt) {
            state = "done";
            remaining = 0;
            sync(c);
        }
    }

    public static JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("state", state);
            o.put("endAt", endAt);
            o.put("remaining", remaining);
            o.put("total", total);
        } catch (Exception ignored) {
        }
        return o;
    }

    public static void fromJson(Context c, String json) {
        try {
            JSONObject o = new JSONObject(json);
            state = o.optString("state", state);
            endAt = o.optLong("endAt", 0);
            remaining = o.optLong("remaining", 0);
            total = o.optLong("total", total);
            over = o.optBoolean("over", false);
            sound = o.optBoolean("sound", true);
            bg = cor(o.optString("bg"), bg);
            fg = cor(o.optString("fg"), fg);
            ac = cor(o.optString("ac"), ac);
        } catch (Exception ignored) {
        }
        sync(c);
    }

    private static int cor(String s, int padrao) {
        try {
            return Color.parseColor(s);
        } catch (Exception e) {
            return padrao;
        }
    }

    /** Agenda (ou cancela) o alarme do sistema e mostra a contagem na notificação. */
    /** Força reagendar na próxima sincronização (por exemplo, depois que o usuário der a permissão). */
    public static void resync(Context c) {
        lastSched = "";
        sync(c);
    }

    public static boolean precisaPermissaoAlarme(Context c) {
        if (Build.VERSION.SDK_INT < 31) return false;
        AlarmManager am = (AlarmManager) c.getApplicationContext().getSystemService(Context.ALARM_SERVICE);
        return !am.canScheduleExactAlarms();
    }

    public static void sync(Context c) {
        String chave = state + ":" + endAt + ":" + sound;
        if (chave.equals(lastSched)) return;
        lastSched = chave;
        Context app = c.getApplicationContext();
        AlarmManager am = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
        NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        PendingIntent pi = alarmIntent(app);
        am.cancel(pi);
        if ("running".equals(state)) {
            // Exato se o usuário permitiu "Alarmes e lembretes"; senão, aproximado (pode atrasar em repouso).
            boolean exato = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
            try {
                if (exato) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAt, pi);
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAt, pi);
            } catch (SecurityException e) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAt, pi);
            }
            try {
                nm.notify(NOTIF_RUN, runningNotif(app));
            } catch (SecurityException ignored) {
            }
        } else {
            nm.cancel(NOTIF_RUN);
        }
    }

    static PendingIntent alarmIntent(Context c) {
        return PendingIntent.getBroadcast(c, 0, new Intent(c, AlarmReceiver.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static PendingIntent openApp(Context c) {
        Intent i = new Intent(c, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c, 1, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void channels(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        NotificationChannel run = new NotificationChannel(CH_RUN, "Contagem em andamento", NotificationManager.IMPORTANCE_LOW);
        run.setShowBadge(false);
        nm.createNotificationChannel(run);

        NotificationChannel alarme = new NotificationChannel(CH_ALARM, "Alarme do cronômetro", NotificationManager.IMPORTANCE_HIGH);
        Uri som = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (som == null) som = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        alarme.setSound(som, new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build());
        alarme.enableVibration(true);
        alarme.setVibrationPattern(VIBRAR);
        alarme.setBypassDnd(true);
        nm.createNotificationChannel(alarme);
    }

    @SuppressWarnings("deprecation")
    static Notification.Builder builder(Context c, String canal) {
        return Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, canal) : new Notification.Builder(c);
    }

    static Notification runningNotif(Context c) {
        channels(c);
        String fim = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date(endAt));
        Notification.Builder b = builder(c, CH_RUN)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Cronômetro HPS — contando")
                .setContentText("Termina às " + fim)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(true)
                .setWhen(endAt)
                .setUsesChronometer(true)
                .setColor(ac)
                .setCategory(Notification.CATEGORY_PROGRESS)
                .setContentIntent(openApp(c));
        if (Build.VERSION.SDK_INT >= 24) b.setChronometerCountDown(true);
        return b.build();
    }

    @SuppressWarnings("deprecation")
    static void alarmNotif(Context c) {
        channels(c);
        Notification.Builder b = builder(c, CH_ALARM)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Tempo esgotado")
                .setContentText("Toque para abrir o Cronômetro HPS")
                .setPriority(Notification.PRIORITY_MAX)
                .setCategory(Notification.CATEGORY_ALARM)
                .setAutoCancel(true)
                .setColor(ac)
                .setContentIntent(openApp(c));
        if (sound) {
            b.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
            b.setVibrate(VIBRAR);
        }
        Notification n = b.build();
        if (sound) n.flags |= Notification.FLAG_INSISTENT;
        try {
            ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).notify(NOTIF_ALARM, n);
        } catch (SecurityException ignored) {
        }
    }

    static void cancelAlarmNotif(Context c) {
        ((NotificationManager) c.getApplicationContext().getSystemService(Context.NOTIFICATION_SERVICE)).cancel(NOTIF_ALARM);
    }
}
