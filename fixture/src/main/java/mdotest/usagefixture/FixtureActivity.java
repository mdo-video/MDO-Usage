package mdotest.usagefixture;
import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.*;
/** Synthetic accessible controls for CI only, not a ChatGPT clone. */
public class FixtureActivity extends Activity {
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);
        Button model=new Button(this);model.setAllCaps(false);model.setText("GPT test Thinking");l.addView(model);
        TextView test=new TextView(this);test.setText("Synthetic accessibility test fixture");test.setGravity(Gravity.CENTER);
        l.addView(test,new LinearLayout.LayoutParams(-1,0,1));
        Button send=new Button(this);send.setAllCaps(false);send.setText("Send message");
        send.setOnClickListener(v->{send.setText("Stop generating");new Handler(Looper.getMainLooper()).postDelayed(()->send.setText("Send message"),2500);});
        l.addView(send,new LinearLayout.LayoutParams(-1,120));
        LinearLayout composer=new LinearLayout(this);
        composer.setOrientation(LinearLayout.HORIZONTAL);
        composer.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        EditText field=new EditText(this);field.setSingleLine(true);field.setHint("Synthetic composer");field.setContentDescription("Synthetic composer");
        composer.addView(field,new LinearLayout.LayoutParams(0,-2,1));
        Button icon=new Button(this);icon.setAllCaps(false);icon.setText("→");
        icon.setOnClickListener(v->field.setText(""));
        composer.addView(icon,new LinearLayout.LayoutParams(120,120));
        l.addView(composer,new LinearLayout.LayoutParams(-1,-2));
        l.setFocusableInTouchMode(true);l.requestFocus();
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        setContentView(l);
    }
}
