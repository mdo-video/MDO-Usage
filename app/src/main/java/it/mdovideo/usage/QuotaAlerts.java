package it.mdovideo.usage;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;

final class QuotaAlerts {
    private static long lastCheck;
    static void check(Context c){
        long now=System.currentTimeMillis();
        if(now-lastCheck<30_000)return;lastCheck=now;
        UsageStore store=UsageStore.get(c);
        if(!store.prefs.getBoolean("notifications",true))return;
        if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return;
        for(QuotaPanel.Period p:QuotaPanel.Period.values()){
            UsageStore.Quota q=store.quota(p);
            if(q==null||q.expired(now))continue;
            String name=p==QuotaPanel.Period.SHORT?"5 ore":"7 giorni";
            // Avoid declaring a nearly exhausted quota from an old reading.
            if(q.hasPercent(now)&&now-q.seen<QuotaUi.STALE_AFTER&&q.left<=20&&!q.afterActivity){
                int threshold=q.left<=10?10:20;
                alert(c,store,q,"low"+threshold,"Quota "+name+": "+q.left+"% rimanente",
                    q.reset>now?"Rinnovo "+QuotaUi.smallTimer(q,now):"Rinnovo non rilevato",200+p.ordinal()*10+threshold/10);
            }
            long ahead=q.reset-now;
            if(ahead>0&&q.precision<=3600_000L&&ahead<=(q.precision>=3600_000L?3600_000:30*60_000L)){
                alert(c,store,q,"renew","Rinnovo quota "+name+" vicino",
                    "Tra "+QuotaUi.smallTimer(q,now)+(q.precision>0?" (indicativo)":""),220+p.ordinal());
            }
        }
    }
    private static void alert(Context c,UsageStore s,UsageStore.Quota q,String type,String title,String message,int id){
        long now=System.currentTimeMillis();
        String key="alert_"+q.period+"_"+type;
        long old=s.prefs.getLong(key,0);
        long stamp=q.reset>0?q.reset:q.seen;
        if(old>0&&(q.reset>0?Math.abs(stamp-old)<Math.max(120_000L,q.precision):now-old<q.period.duration))return;
        s.prefs.edit().putLong(key,stamp).apply();
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        if(nm==null)return;
        nm.createNotificationChannel(new NotificationChannel("quota_alerts","Quota e rinnovi",NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open=PendingIntent.getActivity(c,1,new Intent(c,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        nm.notify(id,new Notification.Builder(c,"quota_alerts").setSmallIcon(R.drawable.ic_usage).setContentTitle(title).setContentText(message).setContentIntent(open).setAutoCancel(true).build());
    }
}
