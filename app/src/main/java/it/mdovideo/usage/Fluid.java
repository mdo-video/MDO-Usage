package it.mdovideo.usage;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

final class Fluid {
    static final int GREEN=0xFF74E5B2, AMBER=0xFFF9C978;
    static int dp(Context c,float d){return Math.round(d*c.getResources().getDisplayMetrics().density);}
    static boolean dark(Context c){return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;}
    static int bg(Context c){return dark(c)?0xFF111519:0xFFF4F6F5;}
    static int panel(Context c){return dark(c)?0xFF20292A:Color.WHITE;}
    static int ink(Context c){return dark(c)?0xFFF1FAF5:0xFF142A23;}
    static int muted(Context c){return dark(c)?0xFFA8BDB3:0xFF537166;}
    static int accent(Context c){return dark(c)?GREEN:0xFF136748;}
    static GradientDrawable rounded(Context c,int color,int r){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(c,r));return g;
    }
    static GradientDrawable bordered(Context c,int color,int stroke,int r){
        GradientDrawable g=rounded(c,color,r);g.setStroke(dp(c,1),stroke);return g;
    }
    static TextView text(Context c,String s,int size,int color,boolean bold){
        TextView t=new TextView(c);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        t.setFontFeatureSettings("tnum");t.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
        t.setIncludeFontPadding(true);return t;
    }
    static LinearLayout col(Context c){LinearLayout l=new LinearLayout(c);l.setOrientation(LinearLayout.VERTICAL);return l;}
    static LinearLayout row(Context c){LinearLayout l=new LinearLayout(c);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    static void pad(Context c,android.view.View v,int d){int p=dp(c,d);v.setPadding(p,p,p,p);}
    static void add(LinearLayout parent,android.view.View child,int top){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(parent.getContext(),top);parent.addView(child,p);
    }
    static String duration(long m){
        long total=m/60000;
        if(total==0)return (m/1000)+" s";
        return total>=60?(total/60)+" h "+(total%60)+" min":total+" min";
    }
    static String countdown(long reset,long now){
        if(reset<=now)return "Ripristino da verificare";
        long min=Math.max(1,(reset-now+59_999)/60_000);
        return (min>=60?(min/60)+" h ":"")+(min%60)+" min";
    }
}
