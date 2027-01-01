package it.mdovideo.usage;
import android.app.job.*;
import android.os.*;

public final class QuotaSyncJob extends JobService {
    private final Handler h=new Handler(Looper.getMainLooper());
    @Override public boolean onStartJob(JobParameters params){
        if(!WebQuotaSync.enabled(this))return false;
        QuotaAlerts.check(this);
        WebQuotaSync.request(this,false);
        if(!WebQuotaSync.busy())return false;
        h.postDelayed(()->{QuotaAlerts.check(this);jobFinished(params,false);},36_000L);
        return true;
    }
    @Override public boolean onStopJob(JobParameters params){h.removeCallbacksAndMessages(null);return true;}
}
