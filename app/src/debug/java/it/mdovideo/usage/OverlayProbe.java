package it.mdovideo.usage;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Debug-only synthetic data injection including dates of different lengths. */
public final class OverlayProbe extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i){
        if("it.mdovideo.usage.TEST_ORIGIN".equals(i.getAction())){
            UsageStore.get(c).prefs.edit().putBoolean("debug_overlay_origin",true).apply();
            return;
        }
        if(!"it.mdovideo.usage.TEST_QUOTAS".equals(i.getAction()))return;
        int a=i.getIntExtra("shortPercent",74),b=i.getIntExtra("weekPercent",64);
        int id=i.getIntExtra("probe",0);
        if(id<=0||a<0||a>100||b<0||b>100)return;
        long now=System.currentTimeMillis();
        UsageStore store=UsageStore.get(c);
        long precision=id%2==0?86_400_000L:0;
        store.saveQuota(new QuotaPanel.Reading(QuotaPanel.Period.SHORT,a,now+2*3600_000L,precision),now);
        store.saveQuota(new QuotaPanel.Reading(QuotaPanel.Period.WEEKLY,b,now+6*86400_000L,precision),now);
        // LOGIN deliberately disables all network attempts.
        boolean login=id%2==0;
        store.prefs.edit().putBoolean(WebQuotaSync.KEY,login)
            .putString(WebQuotaSync.STATE,login?"LOGIN":"OFF").putInt("debug_overlay_probe",id).apply();
    }
}
