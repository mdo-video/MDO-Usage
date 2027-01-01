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
        if(q.precision>=3600_000L){long hours=(ms+3599999)/3600000;return "≈ "+(hours>=24?hours/24+" g ":"")+(hours%24)+" h";}
        return (q.precision>0?"≈ ":"")+countdown(q.reset,now);
    }
    static String freshness(UsageStore.Quota a,UsageStore.Quota b,long now){
        if(!known(a,now)||!known(b,now))return "Quota da aggiornare";
        long oldest=Math.min(a.seen,b.seen);
        return (stale(a,now)||stale(b,now)?"Da aggiornare · ":"Letta ")+age(oldest,now);
    }
    static final int OVERLAY_INK=0xFFF7FFFB, OVERLAY_MUTED=0xFFDBE8E2;
    static String smallTimer(UsageStore.Quota q,long now){
        if(q==null||q.reset==0)return "—";
        if(q.expired(now))return "da verificare";
        return compactCountdown(q,now);
    }
    static String shortTimer(UsageStore.Quota q,long now){
        if(q==null||q.reset<=now)return "—";
        long ms=q.reset-now;
        String pre=q.precision>0?"≈":"";
        if(q.precision>=86400_000L)return pre+((ms+86399999)/86400000)+"g";
        if(ms>=86400_000L||q.precision>=3600_000L){
            long h=(ms+3599999)/3600000;
            return pre+(h>=24?h/24+"g ":"")+(h%24)+"h";
        }
        long m=(ms+59999)/60000;
        return pre+(m>=60?m/60+"h ":"")+(m%60)+"m";
    }
    static String shortStatus(UsageStore.Quota a,UsageStore.Quota b,long now){
        if(a==null&&b==null)return "Tocca per leggere la quota";
        if(!known(a,now)||!known(b,now)||stale(a,now)||stale(b,now))return "Da aggiornare · tocca";
        return "Letta "+age(Math.min(a.seen,b.seen),now);
    }
    /** Two large, independent values, rather than a long clipped sentence. */
    static final class Compact {
        final LinearLayout view,columns;
        final TextView title,footer;
        final TextView shortLabel,weekLabel,shortValue,weekValue,shortTimer,weekTimer;
        Compact(Context c){
            view=Fluid.col(c);
            title=Fluid.text(c,"QUOTA RESIDUA",10,OVERLAY_MUTED,true);
            Fluid.add(view,title,0);
            columns=Fluid.row(c);columns.setGravity(Gravity.TOP);
            LinearLayout a=Fluid.col(c),b=Fluid.col(c);
            shortLabel=Fluid.text(c,"5 ore",12,OVERLAY_INK,true);
            weekLabel=Fluid.text(c,"7 giorni",12,OVERLAY_INK,true);
            shortValue=Fluid.text(c,"—",23,OVERLAY_INK,true);
            weekValue=Fluid.text(c,"—",23,OVERLAY_INK,true);
            for(TextView t:new TextView[]{shortValue,weekValue}){
                t.setSingleLine(true);t.setAutoSizeTextTypeUniformWithConfiguration(16,23,1,android.util.TypedValue.COMPLEX_UNIT_SP);
                t.setIncludeFontPadding(false);
                // Fix the height so auto-size adjusts to a narrow screen without wrapping.
                t.setGravity(Gravity.CENTER_VERTICAL|Gravity.LEFT);
            }
            shortTimer=Fluid.text(c,"",11,OVERLAY_MUTED,false);
            weekTimer=Fluid.text(c,"",11,OVERLAY_MUTED,false);
            for(TextView t:new TextView[]{shortLabel,weekLabel,shortTimer,weekTimer})t.setIncludeFontPadding(false);
            Fluid.add(a,shortLabel,0);
            int valueHeight=Fluid.dp(c,29*Math.max(1f,Math.min(1.8f,c.getResources().getConfiguration().fontScale)));
            a.addView(shortValue,new LinearLayout.LayoutParams(-1,valueHeight));
            Fluid.add(a,shortTimer,0);
            Fluid.add(b,weekLabel,0);
            b.addView(weekValue,new LinearLayout.LayoutParams(-1,valueHeight));
            Fluid.add(b,weekTimer,0);
            columns.addView(a,new LinearLayout.LayoutParams(0,-2,1));
            View divider=new View(c);divider.setBackgroundColor(0xFF4B5F56);
            LinearLayout.LayoutParams d=new LinearLayout.LayoutParams(Fluid.dp(c,1),-1);
            d.leftMargin=Fluid.dp(c,6);d.rightMargin=Fluid.dp(c,6);columns.addView(divider,d);
            columns.addView(b,new LinearLayout.LayoutParams(0,-2,1));
            Fluid.add(view,columns,3);
            footer=Fluid.text(c,"",10,OVERLAY_MUTED,true);
            Fluid.add(view,footer,3);
        }
        void update(UsageStore.Quota a,UsageStore.Quota b,long now,boolean refreshing,boolean confirmed){
            Context c=view.getContext();
            set(title,"QUOTA RESIDUA");
            set(shortValue,percent(a,now));set(weekValue,percent(b,now));
            shortValue.setTextColor(valueColor(c,a,now,true));weekValue.setTextColor(valueColor(c,b,now,true));
            set(shortTimer,"↻ "+QuotaUi.shortTimer(a,now));set(weekTimer,"↻ "+QuotaUi.shortTimer(b,now));
            set(footer, WebQuotaSync.enabled(c)?WebQuotaSync.label(c,true):confirmed?"✓ Quota aggiornata":known(a,now)&&known(b,now)?"Letta "+age(Math.min(a.seen,b.seen),now)+" · collega":"Collega account");
            footer.setTextColor(refreshing||stale(a,now)||stale(b,now)?LOW:OVERLAY_MUTED);
        }
        private void set(TextView view,String text){if(!android.text.TextUtils.equals(view.getText(),text))view.setText(text);}
        boolean layoutValid(){
            if(!view.isShown()||view.getWidth()==0)return false;
            for(TextView t:new TextView[]{title,shortLabel,weekLabel,shortValue,weekValue,shortTimer,weekTimer,footer}){
                android.text.Layout l=t.getLayout();
                if(l==null||l.getLineCount()==0||t.getWidth()==0)return false;
                for(int i=0;i<l.getLineCount();i++)if(l.getEllipsisCount(i)!=0||l.getLineWidth(i)>t.getWidth()-t.getPaddingLeft()-t.getPaddingRight()+1)return false;
            }
            return shortValue.getWidth()>0&&weekValue.getWidth()>0;
        }
    }
    static int valueColor(Context c,UsageStore.Quota q,long now,boolean overlay){
        if(!known(q,now))return overlay?OVERLAY_MUTED:Fluid.muted(c);
        if(stale(q,now))return overlay?OVERLAY_MUTED:Fluid.ink(c);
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
            int ink=overlay?OVERLAY_INK:Fluid.ink(c), muted=overlay?OVERLAY_MUTED:Fluid.muted(c);
            view=Fluid.col(c);
            label=Fluid.text(c,p==QuotaPanel.Period.SHORT?"Limite di 5 ore":"Limite settimanale",overlay?15:16,ink,true);
            Fluid.add(view,label,0);
            LinearLayout row=Fluid.row(c);row.setGravity(Gravity.CENTER_VERTICAL);
            value=Fluid.text(c,"—",overlay?36:40,ink,true);
            row.addView(value,new LinearLayout.LayoutParams(-2,-2));
            used=Fluid.text(c,"",overlay?14:15,muted,false);
            used.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams u=new LinearLayout.LayoutParams(0,-2,1);u.leftMargin=Fluid.dp(c,10);row.addView(used,u);
            Fluid.add(view,row,0);
            bar=QuotaUi.bar(c);
            Fluid.add(view,bar,2);
            renewal=Fluid.text(c,"",overlay?15:16,ink,true);
            Fluid.add(view,renewal,4);
            fresh=Fluid.text(c,"",13,muted,false);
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
                renewal.setText("Rinnovo non ancora letto");
                fresh.setText("Quota non ancora letta.");
            }else{
                renewal.setText(q.reset==0?"Rinnovo non rilevato":q.expired(now)?"Rinnovo da verificare":"Rinnovo tra "+compactCountdown(q,now)+(q.precision==0?" · "+time(q.reset):""));
                fresh.setText((stale(q,now)?"Da aggiornare · ":"Letta ")+age(q.seen,now));
                fresh.setContentDescription(fresh.getText()+" · "+time(q.seen));
                fresh.setTextColor(stale(q,now)?(overlay||Fluid.dark(c)?LOW:0xFF8C5708):overlay?OVERLAY_MUTED:Fluid.muted(c));
            }
        }
    }
}
