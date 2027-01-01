package it.mdovideo.usage;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.View;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class QuotaUi {
    static ProgressBar bar(Context c){
        ProgressBar b=new ProgressBar(c,null,android.R.attr.progressBarStyleHorizontal);
        b.setMax(100);
        b.setMinimumHeight(Fluid.dp(c,8));
        b.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF52625C));
        return b;
    }
    static UsageStore.Quota lowest(UsageStore.Quota a,UsageStore.Quota b,long now){
        if(a!=null&&!a.hasPercent(now))a=null;
        if(b!=null&&!b.hasPercent(now))b=null;
        return a==null?b:b==null?a:a.left<=b.left?a:b;
    }
    static String time(long millis){
        return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd MMM, HH:mm",Locale.ITALIAN));
    }
    static String countdown(long reset,long now){
        if(reset<=now)return "Rinnovo da verificare";
        long min=Math.max(1,(reset-now+59_999)/60_000);
        return (min>=1440?(min/1440)+" g ":"")+(min%1440>=60?((min%1440)/60)+" h ":"")+(min%60)+" min";
    }
    static String compactCountdown(UsageStore.Quota q,long now){
        long ms=q.reset-now;
        if(ms<=0)return "aggiorna";
        if(q.precision>=86400_000L)return "≈ "+((ms+86399999)/86400000)+" g";
        if(q.precision>=3600_000L)return "≈ "+((ms+3599999)/3600000)+" h";
        return (q.precision>0?"≈ ":"")+countdown(q.reset,now);
    }
    static void fill(TextView text,ProgressBar bar,QuotaPanel.Period p,UsageStore.Quota q,long now){
        String title=p.label;
        if(q==null){
            text.setText(title+" · da leggere");
            bar.setVisibility(View.GONE);return;
        }
        boolean percent=q.hasPercent(now);
        String s=title+" · "+(percent?q.left+"% residuo · "+(100-q.left)+"% usato":q.expired(now)?"Da aggiornare":"% non leggibile");
        if(q.reset>0)s+="\n"+(q.expired(now)?"Rinnovo trascorso":"Rinnovo tra "+compactCountdown(q,now))+(q.precision>0?" (indicativo)":" · "+time(q.reset));
        else s+="\nOrario di rinnovo non rilevato";
        s+="\nLetto "+time(q.seen);
        text.setText(s);
        bar.setVisibility(percent?View.VISIBLE:View.GONE);
        if(percent){
            bar.setProgress(q.left);
            bar.setProgressTintList(ColorStateList.valueOf(q.left<=10?0xFFF18484:q.left<=25?Fluid.AMBER:Fluid.GREEN));
        }
    }
}
