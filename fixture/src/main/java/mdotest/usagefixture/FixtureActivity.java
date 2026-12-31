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
        setContentView(l);
    }
}
