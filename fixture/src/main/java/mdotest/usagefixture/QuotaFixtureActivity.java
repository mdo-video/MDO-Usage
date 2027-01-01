package mdotest.usagefixture;
import android.app.Activity;
import android.os.Bundle;
import android.widget.*;
/** Synthetic text labels for the parser, not a reconstruction of ChatGPT. */
public class QuotaFixtureActivity extends Activity {
    private void add(LinearLayout parent,String text,int size){
        TextView t=new TextView(this);t.setText(text);t.setTextSize(size);t.setPadding(16,12,16,12);parent.addView(t);
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);
        add(l,"Utilizzo e limiti",26);add(l,"Limite di utilizzo di 5 ore",20);add(l,getIntent().getIntExtra("shortPercent",77)+"% rimanente",18);add(l,"Ripristino tra 4 h e 11 min",15);
        add(l,"Limite di utilizzo settimanale",20);add(l,getIntent().getIntExtra("weekPercent",65)+"% rimanente",18);add(l,"Ripristino tra 6 giorni e 15 h",15);
        setContentView(l);
    }
}
