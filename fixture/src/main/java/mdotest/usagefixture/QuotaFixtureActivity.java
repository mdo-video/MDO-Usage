package mdotest.usagefixture;
import android.app.Activity;
import android.os.Bundle;
import android.widget.*;
/** Synthetic text labels for the parser, not a reconstruction of ChatGPT. */
public class QuotaFixtureActivity extends Activity {
    private void add(LinearLayout parent,String text,int size){
        TextView t=new TextView(this);t.setText(text);t.setTextSize(size);t.setPadding(16,12,16,12);parent.addView(t);
    }
    private int dp(int d){return Math.round(d*getResources().getDisplayMetrics().density);}
    private Button control(String text,String label){
        Button b=new Button(this);b.setText(text);b.setContentDescription(label);b.setAllCaps(false);
        b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(0,0,0,0);return b;
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row=new LinearLayout(this);row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        Button left=control("L","Navigate back"),voice=control("V","Help"),more=control("R","Information");
        row.addView(left,new LinearLayout.LayoutParams(dp(48),dp(52)));
        row.addView(new android.view.View(this),new LinearLayout.LayoutParams(0,dp(52),1));
        row.addView(voice,new LinearLayout.LayoutParams(dp(56),dp(52)));
        row.addView(more,new LinearLayout.LayoutParams(dp(48),dp(52)));
        l.addView(row,new LinearLayout.LayoutParams(-1,dp(56)));
        row.post(()->{
            int[] a=new int[2],v=new int[2];left.getLocationOnScreen(a);voice.getLocationOnScreen(v);
            android.util.Log.i("MDOFixtureSettings",(a[0]+left.getWidth())+" "+v[0]+" "+(a[1]+left.getHeight()/2));
        });
        if(getIntent().getBooleanExtra("settings",false)){
            add(l,"Impostazioni",26);
            add(l,"Account",20);add(l,"Personalizza ChatGPT",20);
            l.addView(new android.view.View(this),new LinearLayout.LayoutParams(-1,0,1));
            EditText search=new EditText(this);
            search.setHint("Cerca nelle impostazioni");search.setSingleLine(true);
            l.addView(search,new LinearLayout.LayoutParams(-1,-2));
            l.setFocusableInTouchMode(true);l.requestFocus();
            getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            setContentView(l);return;
        }
        add(l,"Utilizzo e limiti",26);add(l,"Limite di utilizzo di 5 ore",20);add(l,getIntent().getIntExtra("shortPercent",77)+"% rimanente",18);add(l,"Ripristino tra 4 h e 11 min",15);
        add(l,"Limite di utilizzo settimanale",20);add(l,getIntent().getIntExtra("weekPercent",65)+"% rimanente",18);add(l,"Ripristino tra 6 giorni e 15 h",15);
        setContentView(l);
    }
}
