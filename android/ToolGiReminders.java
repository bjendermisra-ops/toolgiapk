package com.allinone.pdf.image.tools.calculator;

import android.app.*;
import android.content.*;
import java.time.*;

public final class ToolGiReminders extends BroadcastReceiver {
    private static final String CHANNEL = "toolgi_daily";
    private static final String TICK = "com.allinone.pdf.image.tools.calculator.DAILY_REMINDER";
    private static final int[] HOURS = {9, 14, 20};
    private static final String[] MESSAGES = {
        "Need a smaller photo? Open ToolGi to resize or compress one.",
        "Working with documents? Open ToolGi to find your PDF tools.",
        "Your saved files and everyday calculators are ready in ToolGi."
    };
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("toolgi_reminders", 0); }
    static boolean enabled(Context c) { return prefs(c).getBoolean("enabled", true); }
    static void toggle(Context c) {
        prefs(c).edit().putBoolean("enabled", !enabled(c)).apply();
        reconcile(c);
    }
    static long next(long now, ZoneId zone, int slot) {
        ZonedDateTime local = Instant.ofEpochMilli(now).atZone(zone);
        LocalDate day = local.toLocalDate();
        LocalTime time = LocalTime.of(HOURS[slot], 0);
        if (!day.atTime(time).atZone(zone).isAfter(local)) day = day.plusDays(1);
        return day.atTime(time).atZone(zone).toInstant().toEpochMilli();
    }
    private static boolean allowed(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        NotificationChannel channel = nm.getNotificationChannel(CHANNEL);
        return enabled(c) && nm.areNotificationsEnabled() && channel != null && channel.getImportance() != 0;
    }
    private static PendingIntent alarm(Context c, int slot, long at) {
        Intent i = new Intent(c, ToolGiReminders.class).setAction(TICK).putExtra("slot",slot).putExtra("at",at);
        return PendingIntent.getBroadcast(c, 2320+slot, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
    static void ensure(Context c) {
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        if(nm.getNotificationChannel(CHANNEL)==null){reconcile(c);return;}
        boolean scheduled = PendingIntent.getBroadcast(c,2320,new Intent(c,ToolGiReminders.class).setAction(TICK),
            PendingIntent.FLAG_NO_CREATE|PendingIntent.FLAG_IMMUTABLE)!=null;
        if(allowed(c)!=scheduled)reconcile(c);
    }
    static void reconcile(Context c) {
        c.getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CHANNEL,"Daily tool reminders",NotificationManager.IMPORTANCE_DEFAULT));
        boolean on = allowed(c);
        AlarmManager am = c.getSystemService(AlarmManager.class);
        for(int slot=0;slot<HOURS.length;slot++){
            long at = next(System.currentTimeMillis(),ZoneId.systemDefault(),slot);
            PendingIntent pi = alarm(c,slot,at);
            if(on) am.setWindow(AlarmManager.RTC_WAKEUP,at,15*60_000L,pi);
            else { am.cancel(pi); pi.cancel(); }
        }
    }
    @Override public void onReceive(Context c, Intent intent) {
        if(TICK.equals(intent.getAction())){
            int slot = intent.getIntExtra("slot",-1);
            long at = intent.getLongExtra("at",0), now = System.currentTimeMillis();
            if(slot<0 || slot>=HOURS.length)return;
            long day = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay();
            String key = "last_day_"+slot;
            if(now>=at && now-at<3*3600_000L && prefs(c).getLong(key,-1)!=day && allowed(c)){
                Intent launch=c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
                if(launch!=null){
                    PendingIntent open=PendingIntent.getActivity(c,2310+slot,launch,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
                    Notification n=new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.ic_popup_reminder)
                        .setContentTitle("ToolGi").setContentText(MESSAGES[slot]).setAutoCancel(true).setContentIntent(open).build();
                    c.getSystemService(NotificationManager.class).notify(2310+slot,n);
                    prefs(c).edit().putLong(key,day).apply();
                }
            }
            if(allowed(c)){
                long nextAt=next(now,ZoneId.systemDefault(),slot);
                c.getSystemService(AlarmManager.class).setWindow(AlarmManager.RTC_WAKEUP,nextAt,15*60_000L,alarm(c,slot,nextAt));
            }
            return;
        }
        reconcile(c);
    }
}
