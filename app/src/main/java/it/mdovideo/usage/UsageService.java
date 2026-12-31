package it.mdovideo.usage;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.*;
import android.view.*;
import android.view.accessibility.*;
import android.widget.*;
import java.time.ZoneId;

public final class UsageService extends AccessibilityService {
    static final String CHAT=BuildConfig.DEBUG?"mdotest.usagefixture":"com.openai.chatgpt";
    private Handler handler;
    private UsageStore store;
    private WindowManager wm;
    private LinearLayout overlay;
    private TextView chip,sub,status;
    private WindowManager.LayoutParams pos;
    private boolean expanded,active,limitVisible;
    private boolean serviceAlive;
    private long previousTick, modelAt, lastScan;
    private Signals.Model model=Signals.Model.UNKNOWN;
    private final Signals.Detector detector=new Signals.Detector();
    private final Runnable tick=new Runnable(){
        @Override public void run(){
            if(!serviceAlive)return;
            scan();
            handler.postDelayed(this,1100);
        }
    };
    @Override protected void onServiceConnected(){
        super.onServiceConnected();
        store=UsageStore.get(this);
        wm=(WindowManager)getSystemService(WINDOW_SERVICE);
        handler=new Handler(Looper.getMainLooper());
        AccessibilityServiceInfo info=getServiceInfo();
        if(info!=null){
            info.eventTypes=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED|AccessibilityEvent.TYPE_WINDOWS_CHANGED
                    |AccessibilityEvent.TYPE_VIEW_CLICKED|AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED;
            info.flags|=AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS|AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
            // Do not receive text-change, key, or notification events. Only inspect the
            // ChatGPT application window; global window-state events are used to hide the overlay.
            setServiceInfo(info);
        }
        serviceAlive=true;
        handler.post(tick);
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e){
        if(!serviceAlive || e==null || !store.prefs.getBoolean("enabled",true))return;
        int type=e.getEventType();
        if(type==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || type==AccessibilityEvent.TYPE_WINDOWS_CHANGED){
            if(handler!=null && SystemClock.elapsedRealtime()-lastScan>200)scan();
        }
        if(type!=AccessibilityEvent.TYPE_VIEW_CLICKED || !CHAT.contentEquals(e.getPackageName()==null?"":e.getPackageName()) || !active)return;
        AccessibilityNodeInfo n=e.getSource();
        if(n==null)return;
        try{
            Rect r=new Rect();n.getBoundsInScreen(r);
            if(isControl(n) && (r.centerY()>getResources().getDisplayMetrics().heightPixels*0.37 || isComposerId(n)) && isSend(n)){
                long now=SystemClock.elapsedRealtime();
                if(detector.tap(now)){
                    store.add(now-modelAt<3000?model:Signals.Model.UNKNOWN,"tap");
                    redraw();
                }
            }
        }finally{n.recycle();}
    }
    private boolean screenAvailable(){
        PowerManager p=(PowerManager)getSystemService(POWER_SERVICE);
        KeyguardManager k=(KeyguardManager)getSystemService(KEYGUARD_SERVICE);
        return p!=null && p.isInteractive() && (k==null||!k.isKeyguardLocked());
    }
    private AccessibilityNodeInfo chatRoot(){
        AccessibilityNodeInfo root=getRootInActiveWindow();
        if(root!=null){
            if(CHAT.contentEquals(root.getPackageName()==null?"":root.getPackageName()))return root;
            root.recycle();
        }
        return null;
    }
    private void scan(){
        lastScan=SystemClock.elapsedRealtime();
        if(!store.prefs.getBoolean("enabled",true) || !screenAvailable()){
            deactivate();return;
        }
        AccessibilityNodeInfo root=chatRoot();
        if(root==null){deactivate();return;}
        try{
            long now=SystemClock.elapsedRealtime();
            if(active && previousTick>0)store.activity(now-previousTick);
            previousTick=now; active=true;
            Rect bounds=new Rect();root.getBoundsInScreen(bounds);
            if(bounds.isEmpty())return;
            Scan result=new Scan(bounds);
            walk(root,result,0);
            model=result.model; modelAt=now;
            if(detector.scan(result.send,result.stop,now))store.add(model,"transition");
            if(result.limit && !limitVisible && store.limit(model,result.reset))notifyLimit(model,result.reset);
            limitVisible=result.limit;
            if(store.prefs.getBoolean("overlay",true))showOverlay(); else hideOverlay();
            redraw();
        }finally{root.recycle();}
    }
    private static final class Scan{
        final Rect bounds;
        int nodes;
        boolean send,stop,limit;
        Signals.Model model=Signals.Model.UNKNOWN;
        long reset;
        Scan(Rect b){bounds=new Rect(b);}
    }
    private boolean isControl(AccessibilityNodeInfo n){
        if(n.isEditable() || !n.isVisibleToUser())return false;
        String cls=n.getClassName()==null?"":n.getClassName().toString();
        return cls.endsWith("Button")||n.isClickable()||isComposerId(n);
    }
    private boolean isComposerId(AccessibilityNodeInfo n){
        String id=n.getViewIdResourceName();
        return id!=null && (id.contains("composer_send_button")||id.contains("composer_stop_button")||id.endsWith("/send_button")||id.endsWith("/stop_generation_button"));
    }
    private boolean isSend(AccessibilityNodeInfo n){return Signals.send(n.getContentDescription(),n.getViewIdResourceName())||Signals.send(n.getText(),n.getViewIdResourceName());}
    private boolean isStop(AccessibilityNodeInfo n){return Signals.stop(n.getContentDescription(),n.getViewIdResourceName())||Signals.stop(n.getText(),n.getViewIdResourceName());}
    private void walk(AccessibilityNodeInfo n,Scan s,int depth){
        if(++s.nodes>500 || depth>26 || !n.isVisibleToUser() || n.isEditable() || n.isPassword())return;
        Rect r=new Rect();n.getBoundsInScreen(r);
        boolean control=isControl(n);
        float y=(r.centerY()-s.bounds.top)/(float)Math.max(1,s.bounds.height());
        if(control && (y>.37f||isComposerId(n))){
            if(isSend(n))s.send=true;
            if(isStop(n))s.stop=true;
        }
        // Model detection is restricted to toolbar controls, never conversation body.
        if(control && y>=0 && y<.22f && s.model==Signals.Model.UNKNOWN){
            Signals.Model found=Signals.model(n.getContentDescription());
            if(found==Signals.Model.UNKNOWN)found=Signals.model(n.getText());
            if(found!=Signals.Model.UNKNOWN)s.model=found;
        }
        // Status-like short labels near screen edges. No raw text is persisted or logged.
        // ChatGPT sometimes exposes notices as ordinary text: these are heuristic signals.
        if(!control && n.getChildCount()==0 && (y<.24f||y>.68f)){
            CharSequence txt=n.getText();
            if(Signals.limit(txt)){
                s.limit=true;
                long reset=Signals.resetAt(txt,System.currentTimeMillis(),ZoneId.systemDefault());
                if(reset>0)s.reset=reset;
            }
        }
        for(int i=0;i<n.getChildCount() && s.nodes<=500;i++){
            AccessibilityNodeInfo child=n.getChild(i);
            if(child!=null){try{walk(child,s,depth+1);}finally{child.recycle();}}
        }
    }
    private void deactivate(){
        active=false;limitVisible=false;previousTick=0;modelAt=0;model=Signals.Model.UNKNOWN;
        detector.resetWindow();hideOverlay();
    }
    private void notifyLimit(Signals.Model m,long reset){
        if(!store.prefs.getBoolean("notifications",true))return;
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return;
        NotificationManager nm=getSystemService(NotificationManager.class);
        NotificationChannel channel=new NotificationChannel("limits","Avvisi limiti",NotificationManager.IMPORTANCE_DEFAULT);
        nm.createNotificationChannel(channel);
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        String msg=reset>0?"Ripristino indicato tra "+Fluid.countdown(reset,System.currentTimeMillis()):"Ripristino non indicato da ChatGPT";
        nm.notify(100,new Notification.Builder(this,"limits").setSmallIcon(R.drawable.ic_usage)
                .setContentTitle("Possibile limite · "+m.label).setContentText(msg).setContentIntent(open).setAutoCancel(true).build());
    }
    private void showOverlay(){
        if(overlay!=null)return;
        expanded=false;
        overlay=Fluid.col(this);
        overlay.setBackground(Fluid.bordered(this,0xF5222D2A,0xFF477262,20));
        int pad=Fluid.dp(this,11);overlay.setPadding(pad,Fluid.dp(this,6),pad,Fluid.dp(this,6));
        overlay.setElevation(Fluid.dp(this,8));
        pos=new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
        pos.gravity=Gravity.TOP|Gravity.RIGHT;
        pos.x=store.prefs.getInt("overlay_x",Fluid.dp(this,10));
        pos.y=store.prefs.getInt("overlay_y",Fluid.dp(this,68));
        rebuildOverlay();
        try{wm.addView(overlay,pos);}catch(RuntimeException ignored){overlay=null;chip=null;sub=null;status=null;}
    }
    private void rebuildOverlay(){
        if(overlay==null)return;
        overlay.removeAllViews();
        chip=Fluid.text(this,"",14,Fluid.GREEN,true);
        chip.setSingleLine(true);chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setContentDescription("MDO Usage, tocca per espandere. Trascina per spostare.");
        chip.setOnTouchListener(new View.OnTouchListener(){
            float x,y;int sx,sy;boolean moved;
            @Override public boolean onTouch(View v,MotionEvent e){
                switch(e.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:x=e.getRawX();y=e.getRawY();sx=pos.x;sy=pos.y;moved=false;return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx=e.getRawX()-x,dy=e.getRawY()-y;
                        if(Math.abs(dx)+Math.abs(dy)>Fluid.dp(UsageService.this,7))moved=true;
                        if(moved){
                            pos.x=Math.max(0,Math.min(getResources().getDisplayMetrics().widthPixels-overlay.getWidth(),sx-(int)dx));
                            pos.y=Math.max(0,Math.min(getResources().getDisplayMetrics().heightPixels-overlay.getHeight()-Fluid.dp(UsageService.this,32),sy+(int)dy));
                            try{wm.updateViewLayout(overlay,pos);}catch(RuntimeException ignored){}
                        }return true;
                    case MotionEvent.ACTION_UP:
                        if(moved)store.prefs.edit().putInt("overlay_x",pos.x).putInt("overlay_y",pos.y).apply();
                        else v.performClick();
                        return true;
                    case MotionEvent.ACTION_CANCEL:return true;
                }return true;
            }
        });
        chip.setOnClickListener(v->{expanded=!expanded;rebuildOverlay();redraw();});
        overlay.addView(chip,new LinearLayout.LayoutParams(-2,Fluid.dp(this,36)));
        sub=null;status=null;
        if(expanded){
            sub=Fluid.text(this,"",14,0xFFF0FFF7,false);
            status=Fluid.text(this,"",12,0xFFC0D6CA,false);
            Fluid.add(overlay,sub,5);Fluid.add(overlay,status,6);
            LinearLayout actions=Fluid.row(this);
            TextView dash=overlayButton("Statistiche",()->startActivity(new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
            actions.addView(dash,new LinearLayout.LayoutParams(0,Fluid.dp(this,40),1));
            TextView hide=overlayButton("Riduci",()->{expanded=false;rebuildOverlay();redraw();});
            actions.addView(hide,new LinearLayout.LayoutParams(0,Fluid.dp(this,40),1));
            Fluid.add(overlay,actions,6);
            overlay.setMinimumWidth(Fluid.dp(this,236));
        }else overlay.setMinimumWidth(0);
        if(overlay.isAttachedToWindow()){
            // When expanding near the left/bottom edge, keep the controls reachable.
            pos.x=Math.max(0,Math.min(pos.x,getResources().getDisplayMetrics().widthPixels-Fluid.dp(this,expanded?250:130)));
            pos.y=Math.max(0,Math.min(pos.y,getResources().getDisplayMetrics().heightPixels-Fluid.dp(this,expanded?260:70)));
            try{wm.updateViewLayout(overlay,pos);}catch(RuntimeException ignored){}
        }
    }
    private TextView overlayButton(String label,Runnable action){
        TextView t=Fluid.text(this,label,13,Fluid.GREEN,true);t.setGravity(Gravity.CENTER);t.setOnClickListener(v->action.run());return t;
    }
    private void redraw(){
        if(chip==null||overlay==null)return;
        UsageStore.Stats s=store.stats(1);
        UsageStore.Limit l=store.latestLimit();
        long now=System.currentTimeMillis();boolean warning=l!=null && l.active(now);
        chip.setText((warning?"◉  ":"●  ")+s.total()+" invii"+(expanded?"  ·  MDO Usage":""));
        chip.setTextColor(warning?Fluid.AMBER:Fluid.GREEN);
        if(sub!=null)sub.setText("Instant  "+s.instant+"   •   Avanzati  "+s.advanced()+"\nAuto / incerto  "+(s.auto+s.unknown)+"   •   "+Fluid.duration(s.millis)+"\nModello: "+model.label);
        if(status!=null)status.setText(warning ? "Possibile limite rilevato\n"+(l.reset>now?"Ripristino: "+Fluid.countdown(l.reset,now):"Orario di ripristino non disponibile"):"Nessun avviso recente · quota non disponibile");
    }
    private void hideOverlay(){
        if(overlay!=null){try{wm.removeViewImmediate(overlay);}catch(RuntimeException ignored){}}
        overlay=null;chip=null;sub=null;status=null;expanded=false;
    }
    @Override public void onInterrupt(){deactivate();}
    @Override public boolean onUnbind(Intent i){shutdown();return super.onUnbind(i);}
    @Override public void onDestroy(){shutdown();super.onDestroy();}
    private void shutdown(){serviceAlive=false;if(handler!=null)handler.removeCallbacksAndMessages(null);deactivate();}
}
