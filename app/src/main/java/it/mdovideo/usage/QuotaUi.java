package it.mdovideo.usage;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class QuotaUi {
    static final long STALE_AFTER=15*60_000L;
    static final int LOW=0xFFF9C978, CRITICAL=0xFFF18484;
    static ProgressBar bar(Context c){
        ProgressBar b=new ProgressBar(c,null,android.R.attr.progressBarStyleHorizontal);
        b.setMax(100);
        b.setMinimumHeight(Fluid.dp(c,8));
        b.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF52625C));
        return b;
    }
    static boolean stale(UsageStore.Quota q,long now){
        return q==null||q.expired(now)||q.afterActivity||now-q.seen>=STALE_AFTER;
    }
    static boolean known(UsageStore.Quota q,long now){return q!=null&&q.hasPercent(now);}
    static String percent(UsageStore.Quota q,long now){return known(q,now)?q.left+"%":"—";}
    static UsageStore.Quota lowest(UsageStore.Quota a,UsageStore.Quota b,long now){
        if(!known(a,now))a=null;
        if(!known(b,now))b=null;
        return a==null?b:b==null?a:a.left<=b.left?a:b;
    }
    static UsageStore.Quota nextReset(UsageStore.Quota a,UsageStore.Quota b,long now){
        if(a!=null&&a.reset<=now)a=null;
        if(b!=null&&b.reset<=now)b=null;
        return a==null?b:b==null?a:a.reset<=b.reset?a:b;
    }
    static String time(long millis){
        return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd MMM, HH:mm",Locale.ITALIAN));
    }
    static String age(long stamp,long now){
        long min=Math.max(0,(now-stamp)/60_000L);
        if(min==0)return "ora";
        if(min<60)return min+" min fa";
        if(min<1440)return min/60+" h fa";
        return min/1440+" g fa";
    }
    static String countdown(long reset,long now){
        if(reset<=now)return "Rinnovo da verificare";
        long min=Math.max(1,(reset-now+59_999)/60_000);
        return (min>=1440?(min/1440)+" g ":"")+(min%1440>=60?((min%1440)/60)+" h ":"")+(min%60)+" min";
    }
    static String compactCountdown(UsageStore.Quota q,long now){
        long ms=q.reset-now;
        if(ms<=0)return "da verificare";
        if(q.precision>=86400_000L)return "≈ "+((ms+86399999)/86400000)+" g";
        if(q.precision>=3600_000L)return "≈ "+((ms+3599999)/3600000)+" h";
        return (q.precision>0?"≈ ":"")+countdown(q.reset,now);
    }
    static String freshness(UsageStore.Quota a,UsageStore.Quota b,long now){
        if(!known(a,now)||!known(b,now))return "Quota da aggiornare";
        long oldest=Math.min(a.seen,b.seen);
        return (stale(a,now)||stale(b,now)?"Da aggiornare · ":"Letta ")+age(oldest,now);
    }
    static String compactTop(UsageStore.Quota a,UsageStore.Quota b,long now){
        if(!known(a,now)&&!known(b,now))return a==null&&b==null?"Quota da leggere":"Quota da aggiornare";
        return "Residuo  5h "+percent(a,now)+"  ·  7g "+percent(b,now);
    }
    static String compactBottom(UsageStore.Quota a,UsageStore.Quota b,long now){
        if(!known(a,now)&&!known(b,now))return "Tocca per aggiornare";
        UsageStore.Quota r=nextReset(a,b,now);
        String fresh=known(a,now)&&known(b,now)&&!stale(a,now)&&!stale(b,now)
            ?"Letta "+age(Math.min(a.seen,b.seen),now):"Da aggiornare";
        if(r==null)return fresh;
        // Freshness comes first even if the second line must be ellipsized.
        return fresh+" · rinnovo "+compactCountdown(r,now);
    }
    static int valueColor(Context c,UsageStore.Quota q,long now,boolean overlay){
        if(!known(q,now))return overlay?0xFFC0D6CA:Fluid.muted(c);
        if(stale(q,now))return overlay?0xFFD4DCD8:Fluid.muted(c);
        if(q.left<=10)return overlay||Fluid.dark(c)?CRITICAL:0xFFAF3232;
        if(q.left<=25)return overlay||Fluid.dark(c)?LOW:0xFF8C5708;
        return overlay?Fluid.GREEN:Fluid.accent(c);
    }
    /** A purpose-built MDO tile: remaining quota is the most prominent number. */
    static final class Tile {
        final LinearLayout view;
        final TextView label,value,used,renewal,fresh;
        final ProgressBar bar;
        final boolean overlay;
        Tile(Context c,QuotaPanel.Period p,boolean overlay){
            this.overlay=overlay;
            int ink=overlay?0xFFF0FFF7:Fluid.ink(c), muted=overlay?0xFFC0D6CA:Fluid.muted(c);
            view=Fluid.col(c);
            label=Fluid.text(c,p==QuotaPanel.Period.SHORT?"Limite di 5 ore":"Limite settimanale",overlay?12:14,ink,true);
            Fluid.add(view,label,0);
            LinearLayout row=Fluid.row(c);row.setGravity(Gravity.CENTER_VERTICAL);
            value=Fluid.text(c,"—",overlay?29:38,ink,true);
            row.addView(value,new LinearLayout.LayoutParams(-2,-2));
            used=Fluid.text(c,"",overlay?12:14,muted,false);
            used.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams u=new LinearLayout.LayoutParams(0,-2,1);u.leftMargin=Fluid.dp(c,10);row.addView(used,u);
            Fluid.add(view,row,0);
            bar=QuotaUi.bar(c);
            Fluid.add(view,bar,2);
            renewal=Fluid.text(c,"",overlay?12:14,ink,true);
            Fluid.add(view,renewal,4);
            fresh=Fluid.text(c,"",overlay?11:12,muted,false);
            Fluid.add(view,fresh,1);
        }
        void update(UsageStore.Quota q,long now){
            Context c=view.getContext();
            boolean present=known(q,now);
            value.setText(percent(q,now));value.setTextColor(valueColor(c,q,now,overlay));
            used.setText(present?"rimanente\n"+(100-q.left)+"% utilizzato":q==null?"Non ancora letta":q.expired(now)?"Da aggiornare":"Dato non leggibile");
            bar.setVisibility(present?View.VISIBLE:View.GONE);
            if(present){
                bar.setProgress(q.left);
                int color=stale(q,now)?0xFF9BAAA3:q.left<=10?CRITICAL:q.left<=25?LOW:Fluid.GREEN;
                bar.setProgressTintList(ColorStateList.valueOf(color));
            }
            if(q==null){
                renewal.setText("Apri Utilizzo e limiti");
                fresh.setText("La percentuale non è stimata dagli invii.");
            }else{
                renewal.setText(q.reset==0?"Rinnovo non rilevato":q.expired(now)?"Rinnovo da verificare":"Rinnovo tra "+compactCountdown(q,now)+(q.precision==0?" · "+time(q.reset):""));
                fresh.setText((q.afterActivity?"Nuova attività · letta ":stale(q,now)?"Da aggiornare · ":"Letta ")+age(q.seen,now)+" · "+time(q.seen));
            }
        }
    }
}
