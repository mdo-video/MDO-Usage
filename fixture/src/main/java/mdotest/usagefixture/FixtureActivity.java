package mdotest.usagefixture;
import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
/** Synthetic accessible controls for CI only, not a ChatGPT clone. */
public class FixtureActivity extends Activity {
    private int dp(int d){return Math.round(d*getResources().getDisplayMetrics().density);}
    private Button control(String text,String label){
        Button b=new Button(this);b.setText(text);b.setContentDescription(label);b.setAllCaps(false);
        b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(0,0,0,0);return b;
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);
        FrameLayout root=new FrameLayout(this);
        root.addView(l,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
        Button left=control("L","Open navigation menu"),voice=control("V","Voice mode"),more=control("R","More options");
        row.addView(left,new LinearLayout.LayoutParams(dp(48),dp(52)));
        row.addView(new View(this),new LinearLayout.LayoutParams(0,dp(52),1));
        row.addView(voice,new LinearLayout.LayoutParams(dp(56),dp(52)));
        row.addView(more,new LinearLayout.LayoutParams(dp(48),dp(52)));
        l.addView(row,new LinearLayout.LayoutParams(-1,dp(56)));
        row.post(()->{
            int[] a=new int[2],v=new int[2];left.getLocationOnScreen(a);voice.getLocationOnScreen(v);
            android.util.Log.i("MDOFixtureDock",(a[0]+left.getWidth())+" "+v[0]+" "+(a[1]+left.getHeight()/2));
        });
        Button model=new Button(this);model.setAllCaps(false);model.setText("GPT test Thinking");l.addView(model);
        Button motion=control("Oscillate toolbar","Oscillate toolbar");
        l.addView(motion,new LinearLayout.LayoutParams(-1,dp(48)));
        Handler motionHandler=new Handler(Looper.getMainLooper());
        final boolean[] moving={false};
        Runnable changeToolbar=new Runnable(){
            int phase;
            public void run(){
                if(!moving[0])return;
                phase++;
                row.setTranslationY(dp(phase%2==0?0:18));
                left.getLayoutParams().width=dp(phase%2==0?48:64);left.requestLayout();
                voice.getLayoutParams().width=dp(phase%2==0?56:90);voice.requestLayout();
                motionHandler.postDelayed(this,350);
            }
        };
        motion.setOnClickListener(v->{
            moving[0]=!moving[0];
            if(moving[0])motionHandler.post(changeToolbar);
            else{
                motionHandler.removeCallbacks(changeToolbar);row.setTranslationY(0);
                left.getLayoutParams().width=dp(48);left.requestLayout();
                voice.getLayoutParams().width=dp(56);voice.requestLayout();
            }
        });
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
        // Simulate an in-app navigation panel while the chat's composer still
        // exists in the accessibility tree. No ChatGPT interface is recreated.
        LinearLayout drawer=new LinearLayout(this);
        drawer.setOrientation(LinearLayout.VERTICAL);drawer.setBackgroundColor(0xFFEEEEEE);
        drawer.setClickable(true);drawer.setVisibility(View.GONE);
        Button home=control("Home","Home"),other=control("Altro","Altro");
        drawer.addView(home,new LinearLayout.LayoutParams(-1,dp(52)));
        drawer.addView(other,new LinearLayout.LayoutParams(-1,dp(52)));
        root.addView(drawer,new FrameLayout.LayoutParams(dp(240),-1,Gravity.LEFT));
        left.setOnClickListener(v->drawer.setVisibility(View.VISIBLE));
        home.setOnClickListener(v->drawer.setVisibility(View.GONE));
        setContentView(root);
    }
}
