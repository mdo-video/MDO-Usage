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
    private LinearLayout quotaCards;
    private TextView quotaShort,quotaWeek;
    private android.widget.ProgressBar barShort,barWeek;
    private WindowManager.LayoutParams pos;
    private boolean expanded,active,limitVisible;
    private boolean serviceAlive;
    private long previousTick, modelAt, lastScan;
    private final Rect lastComposer=new Rect(), lastBounds=new Rect();
    private long composerAt;
    private int lastComposerLength=-1;
    private boolean fastScanQueued;
    private final Runnable fastScan=()->{fastScanQueued=false;if(serviceAlive)safeScan();};
    private Signals.Model model=Signals.Model.UNKNOWN;
    private final Signals.Detector detector=new Signals.Detector();
    private final Runnable tick=new Runnable(){
        @Override public void run(){
            if(!serviceAlive)return;
            Diagnostics.beat();
            try{safeScan();}finally{if(serviceAlive)handler.postDelayed(this,active?650:1100);}
        }
    };
    @Override protected void onServiceConnected(){
        super.onServiceConnected();
        store=UsageStore.get(this);
        wm=(WindowManager)getSystemService(WINDOW_SERVICE);
        handler=new Handler(Looper.getMainLooper());
        fastScanQueued=false;
        serviceAlive=true;
        Diagnostics.connected();
        try{
        AccessibilityServiceInfo info=getServiceInfo();
        if(info!=null){
            info.eventTypes=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED|AccessibilityEvent.TYPE_WINDOWS_CHANGED
                    |AccessibilityEvent.TYPE_VIEW_CLICKED|AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                    |AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED|AccessibilityEvent.TYPE_VIEW_FOCUSED;
            info.flags|=AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS|AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                        |AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
            // Events are limited to the target app. The periodic foreground check
            // also hides the overlay when another app is opened.
            info.packageNames=new String[]{CHAT};
            try{setServiceInfo(info);}catch(RuntimeException e){
                Diagnostics.failure("configurazione estesa",e);
                info.flags&=~AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
                setServiceInfo(info);
            }
        }
        }catch(RuntimeException e){Diagnostics.failure("configurazione",e);}
        handler.removeCallbacks(tick);
        handler.post(tick);
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e){
        try{handleEvent(e);}catch(RuntimeException ex){Diagnostics.failure("evento",ex);if(serviceAlive)queueScan();}
    }
    private void handleEvent(AccessibilityEvent e){
        if(!serviceAlive || e==null || !store.prefs.getBoolean("enabled",true)
                || !CHAT.contentEquals(e.getPackageName()==null?"":e.getPackageName()))return;
        int type=e.getEventType();
        Diagnostics.eventType(type);
        if(type==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || !active){
            queueScan();
            if(!active)return;
        }
        long now=SystemClock.elapsedRealtime();
        if(type==AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED){
            AccessibilityNodeInfo n=e.getSource();
            if(n!=null){
                try{
                    Rect r=new Rect();n.getBoundsInScreen(r);
                    if(editor(n)&&composerGeometry(r,lastBounds)){
                        lastComposer.set(r);composerAt=now;
                        int len=editorLength(n);
                        // Only the length/empty state is used. Never copy or save editor text.
                        Diagnostics.edit(lastComposerLength>0&&len==0);
                        lastComposerLength=len;
                        if(detector.input(len,now))record("composer",now);
                    }
                }finally{n.recycle();}
            }
            queueScan();return;
        }
        if(type==AccessibilityEvent.TYPE_VIEW_CLICKED){
            boolean eventSend=Signals.send(e.getContentDescription(),null);
            boolean eventStop=Signals.stop(e.getContentDescription(),null);
            for(CharSequence label:e.getText()){
                // Match only the exact known control names; nothing is copied to storage.
                eventSend|=Signals.send(label,null);eventStop|=Signals.stop(label,null);
            }
            AccessibilityNodeInfo n=e.getSource();
            if(n==null){
                Diagnostics.click(false,eventSend,false);
                if(eventSend&&!eventStop&&detector.tap(now))record("tap",now);
                queueScan();return;
            }
            try{
                Rect r=new Rect();n.getBoundsInScreen(r);
                boolean send=eventSend,stop=eventStop;
                if((r.centerY()>lastBounds.top+lastBounds.height()*.35f||isComposerId(n)) && !editor(n)){
                    // Compose can emit an event from an unlabeled descendant instead
                    // of the clickable parent. Look at a bounded neighborhood.
                    send|=controlSignal(n,true,2);stop|=controlSignal(n,false,2);
                    if(!send&&!stop){
                        AccessibilityNodeInfo parent=n.getParent();
                        if(parent!=null){try{
                            Rect pr=new Rect();parent.getBoundsInScreen(pr);
                            if(pr.width()<=Math.max(1,lastBounds.width())*.45f && pr.height()<=Fluid.dp(this,100)){
                                send=controlSignal(parent,true,2);stop=controlSignal(parent,false,2);
                            }
                        }finally{parent.recycle();}}
                    }
                }
                boolean candidate=!send&&!stop&&!editor(n)&&nearComposerEnd(r,now)&&detector.recentInput(now);
                Diagnostics.click(candidate,send,true);
                if((send&&!stop)||(eventSend&&!eventStop)){if(detector.tap(now))record("tap",now);}
                else if(candidate){if(detector.candidate(now))record("composer",now);}
            }finally{n.recycle();}
            queueScan();return;
        }
        // Response controls can change in between the regular scans; throttle events
        // generated when the assistant is streaming instead of polling each character.
        if(type==AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED||type==AccessibilityEvent.TYPE_VIEW_FOCUSED)queueScan();
    }
    private void queueScan(){
        if(handler==null||fastScanQueued)return;
        long delay=Math.max(100,300-(SystemClock.elapsedRealtime()-lastScan));
        fastScanQueued=true;handler.postDelayed(fastScan,delay);
    }
    private void record(String method,long now){
        store.add(now-modelAt<3000?model:Signals.Model.UNKNOWN,method);
        Diagnostics.count(method);redraw();
    }
    private boolean editor(AccessibilityNodeInfo n){
        if(n.isPassword())return false;
        String cls=n.getClassName()==null?"":n.getClassName().toString();
        return n.isEditable()||cls.endsWith("EditText")||
                n.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT);
    }
    private int editorLength(AccessibilityNodeInfo n){
        if(n.isShowingHintText())return 0;
        CharSequence value=n.getText();
        if(value!=null&&n.getHintText()!=null&&android.text.TextUtils.equals(value,n.getHintText()))return 0;
        return value==null?0:value.length();
    }
    private boolean composerGeometry(Rect r,Rect frame){
        if(frame.isEmpty()||r.isEmpty())return false;
        return r.width()>=frame.width()*.22f && r.centerY()>frame.top+frame.height()*.30f;
    }
    private boolean nearComposerEnd(Rect r,long now){
        if(lastComposer.isEmpty()||lastBounds.isEmpty()||now-composerAt>5000||r.isEmpty())return false;
        // A small right-edge control aligned with the actual editable composer.
        // Exclude full-screen parent events, message actions and the left attachment area.
        int max=Fluid.dp(this,110), vertical=Fluid.dp(this,78);
        return r.width()<=max && r.height()<=max
            && r.centerX()>=lastBounds.left+lastBounds.width()*.72f
            && r.centerX()>=lastComposer.centerX()
            && r.centerY()>=lastComposer.top-vertical && r.centerY()<=lastComposer.bottom+vertical;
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
        // In some Android/IME combinations the active root is the keyboard or
        // accessibility overlay. Only accept an active/focused application window.
        AccessibilityNodeInfo found=null;
        for(AccessibilityWindowInfo w:getWindows()){
            try{
                if(found==null&&w.getType()==AccessibilityWindowInfo.TYPE_APPLICATION&&(w.isActive()||w.isFocused())){
                    AccessibilityNodeInfo candidate=w.getRoot();
                    if(candidate!=null){
                        if(CHAT.contentEquals(candidate.getPackageName()==null?"":candidate.getPackageName()))found=candidate;
                        else candidate.recycle();
                    }
                }
            }finally{w.recycle();}
        }
        return found;
    }
    private void safeScan(){
        try{scan();}catch(RuntimeException e){
            Diagnostics.failure("scansione",e);
            Diagnostics.reason("errore scansione, nuovo tentativo automatico");
            deactivate();
        }
    }
    private void scan(){
        lastScan=SystemClock.elapsedRealtime();
        if(!store.prefs.getBoolean("enabled",true)){
            Diagnostics.reason("monitoraggio disattivato");deactivate();return;
        }
        if(!screenAvailable()){
            Diagnostics.reason("schermo non interattivo");deactivate();return;
        }
        AccessibilityNodeInfo root=chatRoot();
        if(root==null){Diagnostics.reason("nessuna finestra ChatGPT attiva");Diagnostics.missing();deactivate();return;}
        try{
            long now=SystemClock.elapsedRealtime();
            if(active && previousTick>0)store.activity(now-previousTick);
            previousTick=now; active=true;
            Diagnostics.reason("ChatGPT in primo piano");
            // Do not wait for the full accessibility tree before displaying the overlay.
            if(store.prefs.getBoolean("overlay",true))showOverlay(); else hideOverlay();
            Rect bounds=new Rect();root.getBoundsInScreen(bounds);
            if(bounds.isEmpty())bounds.set(0,0,getResources().getDisplayMetrics().widthPixels,getResources().getDisplayMetrics().heightPixels);
            lastBounds.set(bounds);
            Scan result=new Scan(bounds);
            walk(root,result,0);
            // Settings > Usage is a distinct, composer-free screen. Only
            // allowlisted semantic labels are used; no screenshots or automation.
            long wall=System.currentTimeMillis();
            java.util.List<QuotaPanel.Reading> readings=result.quotaHeader&&result.composer.isEmpty()
                    ?QuotaPanel.parse(quotaLabels(root,bounds),false,bounds.top,bounds.height(),wall,ZoneId.systemDefault())
                    :java.util.Collections.emptyList();
            for(QuotaPanel.Reading reading:readings)store.saveQuota(reading,wall);
            if(result.quotaHeader&&result.composer.isEmpty())Diagnostics.quota(readings.size());
            model=result.model; modelAt=now;
            Diagnostics.scan(!result.composer.isEmpty(),result.send,result.stop,result.nodes,result.visible,result.editors,result.controls,result.webViews,root.getChildCount());
            if(!result.composer.isEmpty()){
                lastComposer.set(result.composer);composerAt=now;
                if(lastComposerLength>0&&result.editorLength==0)Diagnostics.edit(true);
                lastComposerLength=result.editorLength;
                if(detector.input(result.editorLength,now))record("composer",now);
            }
            if(detector.scan(result.send,result.stop,now))record("transition",now);
            if(result.limit && !limitVisible && store.limit(model,result.reset))notifyLimit(model,result.reset);
            limitVisible=result.limit;
            redraw();
        }finally{root.recycle();}
    }
    private static final class Scan{
        final Rect bounds,composer=new Rect();
        int editorLength=-1;
        int nodes,visible,editors,controls,webViews;
        boolean quotaHeader;
        boolean send,stop,limit;
        Signals.Model model=Signals.Model.UNKNOWN;
        long reset;
        Scan(Rect b){bounds=new Rect(b);}
    }
    private boolean isControl(AccessibilityNodeInfo n){
        if(editor(n))return false;
        String cls=n.getClassName()==null?"":n.getClassName().toString();
        return cls.endsWith("Button")||n.isClickable()||isComposerId(n);
    }
    private boolean isComposerId(AccessibilityNodeInfo n){
        String id=n.getViewIdResourceName();
        return id!=null && (id.contains("composer_send_button")||id.contains("composer_stop_button")||id.endsWith("/send_button")||id.endsWith("/stop_generation_button")||id.endsWith("/send_message")||id.endsWith("/stop_response"));
    }
    private boolean isSend(AccessibilityNodeInfo n){return Signals.send(n.getContentDescription(),n.getViewIdResourceName())||Signals.send(n.getText(),n.getViewIdResourceName());}
    private boolean isStop(AccessibilityNodeInfo n){return Signals.stop(n.getContentDescription(),n.getViewIdResourceName())||Signals.stop(n.getText(),n.getViewIdResourceName());}
    private boolean controlSignal(AccessibilityNodeInfo n,boolean send,int depth){
        if(editor(n)||n.isPassword())return false;
        if(send?isSend(n):isStop(n))return true;
        if(depth<=0||n.getChildCount()>8)return false;
        for(int i=0;i<n.getChildCount();i++){
            AccessibilityNodeInfo c=n.getChild(i);
            if(c!=null){try{if(controlSignal(c,send,depth-1))return true;}finally{c.recycle();}}
        }
        return false;
    }
    private void walk(AccessibilityNodeInfo root,Scan s,int ignored){
        // Breadth-first traversal: even an invisible/unimportant wrapper can
        // contain valid virtual children. Only on-screen target controls qualify.
        java.util.ArrayDeque<AccessibilityNodeInfo> queue=new java.util.ArrayDeque<>();
        queue.add(AccessibilityNodeInfo.obtain(root));
        try{
            while(!queue.isEmpty()&&s.nodes<1000){
                AccessibilityNodeInfo n=queue.removeFirst();
                try{
                    s.nodes++;
                    if(n.isPassword())continue;
                    Rect r=new Rect();n.getBoundsInScreen(r);
                    boolean onScreen=!r.isEmpty()&&Rect.intersects(r,s.bounds);
                    if(n.isVisibleToUser())s.visible++;
                    if(!s.quotaHeader&&onScreen&&n.isVisibleToUser()&&!n.isEditable()
                            &&r.centerY()<=s.bounds.top+s.bounds.height()*.30f){
                        CharSequence text=n.getText(),desc=n.getContentDescription();
                        s.quotaHeader=(text!=null&&text.length()<40&&QuotaPanel.header(Signals.normalized(text)))
                            ||(desc!=null&&desc.length()<40&&QuotaPanel.header(Signals.normalized(desc)));
                    }
                    CharSequence cls=n.getClassName();
                    if(cls!=null&&cls.toString().contains("WebView"))s.webViews++;
                    boolean ed=editor(n);if(ed)s.editors++;
                    boolean control=!ed&&isControl(n);if(control)s.controls++;
                    if(onScreen&&ed&&composerGeometry(r,s.bounds)&&(s.composer.isEmpty()||r.centerY()>s.composer.centerY())){
                        s.composer.set(r);s.editorLength=editorLength(n);
                    }
                    float y=(r.centerY()-s.bounds.top)/(float)Math.max(1,s.bounds.height());
                    if(onScreen&&control&&(y>.35f||isComposerId(n))&&r.height()<=Fluid.dp(this,140)){
                        if(controlSignal(n,true,2))s.send=true;
                        if(controlSignal(n,false,2))s.stop=true;
                    }
                    if(onScreen&&control&&y>=0&&y<.22f&&r.height()<=Fluid.dp(this,100)&&s.model==Signals.Model.UNKNOWN){
                        Signals.Model found=Signals.model(n.getContentDescription());
                        if(found==Signals.Model.UNKNOWN)found=Signals.model(n.getText());
                        if(found!=Signals.Model.UNKNOWN)s.model=found;
                    }
                    if(onScreen&&!ed&&!control&&n.getChildCount()==0&&(y<.24f||y>.68f)){
                        CharSequence txt=n.getText();
                        if(Signals.limit(txt)){
                            s.limit=true;
                            long reset=Signals.resetAt(txt,System.currentTimeMillis(),ZoneId.systemDefault());
                            if(reset>0)s.reset=reset;
                        }
                    }
                    if(!ed){
                        for(int i=n.getChildCount()-1;i>=0&&queue.size()+s.nodes<1000;i--){
                            AccessibilityNodeInfo child=n.getChild(i);
                            if(child!=null)queue.addLast(child);
                        }
                    }
                }finally{n.recycle();}
            }
        }finally{
            while(!queue.isEmpty())queue.removeFirst().recycle();
        }
    }
    private java.util.ArrayList<QuotaPanel.Line> quotaLabels(AccessibilityNodeInfo root,Rect bounds){
        java.util.ArrayList<QuotaPanel.Line> labels=new java.util.ArrayList<>();
        java.util.ArrayDeque<AccessibilityNodeInfo> q=new java.util.ArrayDeque<>();
        q.add(AccessibilityNodeInfo.obtain(root));int visited=0;
        try{
            while(!q.isEmpty()&&visited<400&&labels.size()<100){
                AccessibilityNodeInfo n=q.removeFirst();visited++;
                try{
                    Rect r=new Rect();n.getBoundsInScreen(r);
                    if(!n.isEditable()&&!n.isPassword()&&n.isVisibleToUser()&&!r.isEmpty()&&Rect.intersects(r,bounds)){
                        String text=Signals.normalized(n.getText()),desc=Signals.normalized(n.getContentDescription());
                        if(QuotaPanel.candidate(text))labels.add(new QuotaPanel.Line(text,r.centerX(),r.centerY()));
                        if(!desc.equals(text)&&QuotaPanel.candidate(desc))labels.add(new QuotaPanel.Line(desc,r.centerX(),r.centerY()));
                    }
                    for(int i=0;i<n.getChildCount()&&visited+q.size()<400;i++){
                        AccessibilityNodeInfo child=n.getChild(i);if(child!=null)q.addLast(child);
                    }
                }finally{n.recycle();}
            }
        }finally{while(!q.isEmpty())q.removeFirst().recycle();}
        return labels;
    }
    private void deactivate(){
        active=false;limitVisible=false;previousTick=0;modelAt=0;model=Signals.Model.UNKNOWN;
        detector.resetWindow();lastComposer.setEmpty();lastBounds.setEmpty();composerAt=0;lastComposerLength=-1;hideOverlay();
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
        try{wm.addView(overlay,pos);Diagnostics.popup(true);redraw();}
        catch(RuntimeException e){Diagnostics.failure("popup",e);Diagnostics.popup(false);overlay=null;chip=null;sub=null;status=null;}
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
        sub=null;status=null;quotaCards=null;quotaShort=null;quotaWeek=null;barShort=null;barWeek=null;
        if(expanded){
            quotaCards=Fluid.col(this);
            quotaShort=Fluid.text(this,"",13,0xFFF0FFF7,true);
            quotaWeek=Fluid.text(this,"",13,0xFFF0FFF7,true);
            barShort=QuotaUi.bar(this);barWeek=QuotaUi.bar(this);
            Fluid.add(quotaCards,quotaShort,5);Fluid.add(quotaCards,barShort,3);
            Fluid.add(quotaCards,quotaWeek,8);Fluid.add(quotaCards,barWeek,3);
            Fluid.add(overlay,quotaCards,2);
            sub=Fluid.text(this,"",14,0xFFF0FFF7,false);
            status=Fluid.text(this,"",12,0xFFC0D6CA,false);
            Fluid.add(overlay,sub,5);Fluid.add(overlay,status,6);
            LinearLayout actions=Fluid.row(this);
            TextView dash=overlayButton("Statistiche",()->startActivity(new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
            actions.addView(dash,new LinearLayout.LayoutParams(0,Fluid.dp(this,40),1));
            TextView hide=overlayButton("Riduci",()->{expanded=false;rebuildOverlay();redraw();});
            actions.addView(hide,new LinearLayout.LayoutParams(0,Fluid.dp(this,40),1));
            Fluid.add(overlay,actions,6);
            pos.width=Math.min(Fluid.dp(this,315),getResources().getDisplayMetrics().widthPixels-Fluid.dp(this,24));
        }else pos.width=WindowManager.LayoutParams.WRAP_CONTENT;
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
        UsageStore.Quota a=store.quota(QuotaPanel.Period.SHORT),b=store.quota(QuotaPanel.Period.WEEKLY);
        UsageStore.Quota low=QuotaUi.lowest(a,b,now);
        String compact=low==null?(a!=null||b!=null?"Quota da aggiornare":s.total()+" invii"):low.period.label+" · "+low.left+"% letto"+(low.reset>now?" · "+QuotaUi.compactCountdown(low,now):"");
        chip.setText((warning?"◉  ":"●  ")+(expanded?"MDO Usage":compact));
        chip.setTextColor(warning||(low!=null&&low.left<=20)?Fluid.AMBER:Fluid.GREEN);
        if(quotaShort!=null)QuotaUi.fill(quotaShort,barShort,QuotaPanel.Period.SHORT,a,now);
        if(quotaWeek!=null)QuotaUi.fill(quotaWeek,barWeek,QuotaPanel.Period.WEEKLY,b,now);
        if(sub!=null)sub.setText(s.total()+" invii oggi · Instant "+s.instant+"   •   Avanzati  "+s.advanced()+"\nAuto / incerto  "+(s.auto+s.unknown)+"   •   "+Fluid.duration(s.millis)+"\nModello: "+model.label);
        if(status!=null)status.setText(warning ? "Possibile limite rilevato\n"+(l.reset>now?"Ripristino: "+Fluid.countdown(l.reset,now):"Orario di ripristino non disponibile"):(a==null&&b==null?"Apri Impostazioni → Utilizzo e limiti per leggere la quota.":"Quota: ultimo dato letto da Utilizzo e limiti; non in tempo reale."));
    }
    private void hideOverlay(){
        if(overlay!=null){try{wm.removeViewImmediate(overlay);}catch(RuntimeException ignored){}}
        overlay=null;chip=null;sub=null;status=null;quotaCards=null;quotaShort=null;quotaWeek=null;barShort=null;barWeek=null;expanded=false;Diagnostics.popup(false);
    }
    @Override public void onInterrupt(){deactivate();}
    @Override public boolean onUnbind(Intent i){shutdown();return super.onUnbind(i);}
    @Override public void onDestroy(){shutdown();super.onDestroy();}
    private void shutdown(){serviceAlive=false;Diagnostics.disconnected();if(handler!=null)handler.removeCallbacksAndMessages(null);deactivate();}
}
