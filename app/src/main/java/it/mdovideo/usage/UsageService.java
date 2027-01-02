package it.mdovideo.usage;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Point;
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
    private View chip;
    private TextView status,refreshButton;
    private QuotaUi.Compact compact;
    private QuotaUi.Tile quotaShort,quotaWeek;
    private boolean compactLayoutLogged,compactDeltaLogged;
    private int debugProbeLogged;
    private long refreshUntil,confirmedUntil;
    private WindowManager.LayoutParams pos;
    private boolean expanded,active,limitVisible,chatSurface;
    private long chatEvidenceAt;
    private int overlayRevision;
    // The compact anchor is independent of the expanded window position.
    // X is the distance from the right edge, as in previous versions.
    private int compactX,compactY,magnetX,magnetY;
    private static final int ANCHOR_VERSION=3;
    // Some ROMs apply a system-bar offset to accessibility windows even when
    // requested coordinates are in screen space. Calibrate only while hidden.
    private int compactCorrectionX,compactCorrectionY;
    private String anchorGeometry="";
    private long lastTargetRootAt;
    private boolean otherApplicationVisible;
    private boolean draggingCompact,docked;
    private boolean overlaySettled,systemPriorityHidden,priorityCheckQueued;
    private long systemClearAt;
    private final Runnable priorityCheck=()->{priorityCheckQueued=false;if(this.serviceAlive)updateSystemPrioritySafely();};
    private final Rect dockGap=new Rect();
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
            try{safeScan();try{WebQuotaSync.maybe(UsageService.this);QuotaAlerts.check(UsageService.this);}catch(RuntimeException e){Diagnostics.failure("sync",e);}}finally{if(serviceAlive)handler.postDelayed(this,active?650:1100);}
        }
    };
    @Override protected void onServiceConnected(){
        super.onServiceConnected();
        store=UsageStore.get(this);
        wm=(WindowManager)getSystemService(WINDOW_SERVICE);
        handler=new Handler(Looper.getMainLooper());
        fastScanQueued=false;priorityCheckQueued=false;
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
            // Chat events drive usage detection. SystemUI events are used ONLY
            // as a signal to re-check window geometry, never notification text,
            // source nodes, titles, extras, or posted notification contents.
            info.packageNames=new String[]{CHAT,"com.android.systemui","com.miui.systemui"};
            try{setServiceInfo(info);}catch(RuntimeException e){
                Diagnostics.failure("configurazione estesa",e);
                info.flags&=~AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
                setServiceInfo(info);
            }
        }
        }catch(RuntimeException e){Diagnostics.failure("configurazione",e);}
        handler.removeCallbacks(tick);
        handler.post(tick);
        WebQuotaSync.schedule(this);
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e){
        try{handleEvent(e);}catch(RuntimeException ex){Diagnostics.failure("evento",ex);if(serviceAlive)queueScan();}
    }
    private void handleEvent(AccessibilityEvent e){
        if(!serviceAlive || e==null || !store.prefs.getBoolean("enabled",true))return;
        int type=e.getEventType();
        boolean chat=CHAT.contentEquals(e.getPackageName()==null?"":e.getPackageName());
        // Window changes, including heads-up notifications, only trigger
        // geometry checks. All non-ChatGPT events return before content access.
        if(type==AccessibilityEvent.TYPE_WINDOWS_CHANGED||(!chat&&
                (type==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED||type==AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)))
            queuePriorityCheck(35);
        if(!chat)return;
        Diagnostics.eventType(type);
        if(type==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || !active){
            queueScan();
            if(!active)return;
        }
        // Settings searches and navigation controls are not chat input. Events
        // still schedule scans so we can detect a return to the conversation.
        if(!chatSurface){queueScan();return;}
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
        Signals.Model detected=now-modelAt<3000?model:Signals.Model.UNKNOWN;
        store.add(detected,method);
        WebQuotaSync.noteSend(this,detected);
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
    private void queuePriorityCheck(long delay){
        if(!serviceAlive||overlay==null||handler==null||priorityCheckQueued)return;
        priorityCheckQueued=true;handler.postDelayed(priorityCheck,delay);
    }
    /** Yield to an overlapping interactive system window, e.g. a heads-up
     * notification. Read its bounds only, never its root, text, or title. */
    private boolean systemWindowOverlaps(Rect target){
        if(target.isEmpty())return false;
        boolean overlap=false;
        for(AccessibilityWindowInfo window:getWindows()){
            try{
                if(window.getType()==AccessibilityWindowInfo.TYPE_SYSTEM){
                    Rect bounds=new Rect();window.getBoundsInScreen(bounds);
                    if(!bounds.isEmpty()&&Rect.intersects(target,bounds))overlap=true;
                }
            }finally{window.recycle();}
        }
        return overlap;
    }
    private void setOverlayTouchable(boolean touchable){
        if(overlay==null||pos==null)return;
        int flags=touchable?pos.flags&~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            :pos.flags|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        if(flags==pos.flags)return;
        pos.flags=flags;
        if(overlay.isAttachedToWindow())try{wm.updateViewLayout(overlay,pos);}catch(RuntimeException ignored){}
    }
    private void updateSystemPrioritySafely(){
        try{updateSystemPriority();}catch(RuntimeException e){Diagnostics.failure("priorità finestre",e);}
    }
    private void updateSystemPriority(){
        LinearLayout current=overlay;
        if(current==null||!current.isAttachedToWindow()||current.getWidth()==0||current.getHeight()==0)return;
        int[] xy=new int[2];current.getLocationOnScreen(xy);
        Rect target=new Rect(xy[0],xy[1],xy[0]+current.getWidth(),xy[1]+current.getHeight());
        if(systemWindowOverlaps(target)){
            systemClearAt=0;
            if(!systemPriorityHidden){
                systemPriorityHidden=true;
                current.animate().cancel();current.setAlpha(0f);setOverlayTouchable(false);
                Diagnostics.popup(false);
                if(BuildConfig.DEBUG)android.util.Log.i("MDOUsageLayout","system_priority_hidden");
            }
            return;
        }
        if(!systemPriorityHidden)return;
        // A brief clear interval avoids flashing through the exit animation
        // of a system banner. Nothing is relocated and no quota sync pauses.
        long now=SystemClock.elapsedRealtime();
        if(systemClearAt==0){systemClearAt=now;queuePriorityCheck(180);return;}
        if(now-systemClearAt<150){queuePriorityCheck(180);return;}
        systemPriorityHidden=false;systemClearAt=0;
        if(overlaySettled){
            setOverlayTouchable(true);current.setAlpha(1f);Diagnostics.popup(true);
            if(BuildConfig.DEBUG)android.util.Log.i("MDOUsageLayout","system_priority_restored");
        }
    }
    private boolean screenAvailable(){
        PowerManager p=(PowerManager)getSystemService(POWER_SERVICE);
        KeyguardManager k=(KeyguardManager)getSystemService(KEYGUARD_SERVICE);
        return p!=null && p.isInteractive() && (k==null||!k.isKeyguardLocked());
    }
    private AccessibilityNodeInfo chatRoot(){
        otherApplicationVisible=false;
        AccessibilityNodeInfo root=getRootInActiveWindow();
        if(root!=null){
            if(CHAT.contentEquals(root.getPackageName()==null?"":root.getPackageName()))return root;
            root.recycle();
        }
        // A keyboard or accessibility window can temporarily be active.
        // Keep the target application underneath it, but never a background
        // target behind another focused/active application.
        AccessibilityNodeInfo found=null,fallback=null;
        for(AccessibilityWindowInfo w:getWindows()){
            try{
                if(w.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION)continue;
                AccessibilityNodeInfo candidate=w.getRoot();
                if(candidate==null)continue;
                boolean target=CHAT.contentEquals(candidate.getPackageName()==null?"":candidate.getPackageName());
                if(target){
                    if((w.isActive()||w.isFocused())&&found==null)found=candidate;
                    else if(fallback==null)fallback=candidate;else candidate.recycle();
                }else{
                    if(w.isActive()||w.isFocused())otherApplicationVisible=true;
                    candidate.recycle();
                }
            }finally{w.recycle();}
        }
        if(found!=null){
            if(fallback!=null)fallback.recycle();
            return found;
        }
        if(otherApplicationVisible){
            if(fallback!=null)fallback.recycle();
            return null;
        }
        return fallback;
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
        updateSystemPriority();
        AccessibilityNodeInfo root=chatRoot();
        if(root==null){
            Diagnostics.reason("nessuna finestra ChatGPT attiva");Diagnostics.missing();
            // Do not blink during a short accessibility-tree handover. An
            // actual foreground app switch still hides immediately.
            if(active&&!otherApplicationVisible&&SystemClock.elapsedRealtime()-lastTargetRootAt<1800L)return;
            deactivate();return;
        }
        lastTargetRootAt=SystemClock.elapsedRealtime();
        try{
            long now=SystemClock.elapsedRealtime();
            if(active && previousTick>0)store.activity(now-previousTick);
            previousTick=now; active=true;
            Diagnostics.reason("ChatGPT in primo piano");
            Rect bounds=new Rect();root.getBoundsInScreen(bounds);
            if(bounds.isEmpty())bounds.set(0,0,getResources().getDisplayMetrics().widthPixels,getResources().getDisplayMetrics().heightPixels);
            lastBounds.set(bounds);
            Scan result=new Scan(bounds);
            walk(root,result,0);
            // The app can remain in the foreground while a drawer or settings
            // covers its chat. In that case the popup must not cover navigation.
            boolean blocked=result.navigationVisible() || result.settingsVisible()
                || (result.quotaHeader&&result.composer.isEmpty());
            boolean hasChat=!result.composer.isEmpty() || result.chatHeader();
            if(blocked)chatEvidenceAt=0;
            else if(hasChat)chatEvidenceAt=now;
            boolean inChat=!blocked&&(hasChat||(chatSurface&&now-chatEvidenceAt<2200L));
            if(!inChat&&chatSurface){
                detector.resetWindow();lastComposer.setEmpty();composerAt=0;lastComposerLength=-1;
            }
            chatSurface=inChat;
            if(inChat){
                // The toolbar is sampled only before creating the popup.
                // Neither scroll animations nor response updates can move it.
                if(overlay==null)updateHeaderDock(result);
                if(store.prefs.getBoolean("overlay",true))showOverlay();else hideOverlay();
            }else{
                dockGap.setEmpty();hideOverlay();
            }
            // Settings > Usage is a distinct, composer-free screen. Only
            // allowlisted semantic labels are used; no screenshots or automation.
            long wall=System.currentTimeMillis();
            java.util.List<QuotaPanel.Reading> readings=result.quotaHeader&&result.composer.isEmpty()
                    ?QuotaPanel.parse(quotaLabels(root,bounds),false,bounds.top,bounds.height(),wall,ZoneId.systemDefault())
                    :java.util.Collections.emptyList();
            for(QuotaPanel.Reading reading:readings)store.saveQuota(reading,wall);
            if(result.quotaHeader&&result.composer.isEmpty())Diagnostics.quota(readings.size());
            if(refreshUntil>now&&!readings.isEmpty()){
                // Confirmation requires a visible, successful reading of both
                // periods, not a notification or a cached number.
                boolean shortRead=false,weekRead=false;
                for(QuotaPanel.Reading reading:readings)if(reading.left>=0){
                    if(reading.period==QuotaPanel.Period.SHORT)shortRead=true;else weekRead=true;
                }
                if(shortRead&&weekRead){refreshUntil=0;confirmedUntil=now+4500;}
            }
            model=result.model; modelAt=now;
            Diagnostics.scan(!result.composer.isEmpty(),result.send,result.stop,result.nodes,result.visible,result.editors,result.controls,result.webViews,root.getChildCount());
            if(inChat&&!result.composer.isEmpty()){
                lastComposer.set(result.composer);composerAt=now;
                if(lastComposerLength>0&&result.editorLength==0)Diagnostics.edit(true);
                lastComposerLength=result.editorLength;
                if(detector.input(result.editorLength,now))record("composer",now);
            }
            if(inChat&&detector.scan(result.send,result.stop,now))record("transition",now);
            WebQuotaSync.observeResponse(this,inChat&&!result.composer.isEmpty(),inChat&&result.stop);
            if(result.exhausted&&(result.reset>wall||result.upgradeAction&&result.newChatAction))result.limit=true;
            UsageStore.Limit priorLimit=store.latestLimit();
            if(result.limit&&(!limitVisible||(result.reset>wall&&(priorLimit==null||priorLimit.reset==0)))){
                if(store.limit(model,result.reset))notifyLimit(model,result.reset);
                WebQuotaSync.request(this,true);
            }
            limitVisible=result.limit;
            redraw();
        }finally{root.recycle();}
    }
    private static final class Scan{
        final Rect bounds,composer=new Rect();
        final java.util.ArrayList<HeaderControl> headerLeft=new java.util.ArrayList<>(),headerRight=new java.util.ArrayList<>();
        int editorLength=-1;
        int nodes,visible,editors,controls,webViews;
        boolean quotaHeader,drawerHome,drawerMore,drawerNew,drawerSettings,drawerChat,drawerClose;
        boolean settingsTitle,settingsSearch,settingsAccount,settingsPersonalize,headerBack;
        boolean navigationVisible(){
            return drawerClose||drawerHome&&(drawerMore||drawerChat||drawerNew&&drawerSettings);
        }
        boolean settingsVisible(){
            return settingsSearch||settingsAccount&&settingsPersonalize||headerBack&&!chatHeader()
                ||settingsTitle&&composer.isEmpty()&&!chatHeader();
        }
        boolean chatHeader(){
            // Back + information buttons on settings are not a chat toolbar.
            for(HeaderControl a:headerLeft)for(HeaderControl b:headerRight)
                if(a.named&&b.named&&b.r.left>a.r.right&&Math.abs(a.r.centerY()-b.r.centerY())<=Math.max(a.r.height(),b.r.height())/2)return true;
            return false;
        }
        boolean send,stop,limit,exhausted,upgradeAction,newChatAction;
        Signals.Model model=Signals.Model.UNKNOWN;
        long reset;
        Scan(Rect b){bounds=new Rect(b);}
    }
    private static final class HeaderControl{
        final Rect r;final boolean named;
        HeaderControl(Rect r,boolean named){this.r=new Rect(r);this.named=named;}
    }
    private void collectHeaderControl(Scan s,AccessibilityNodeInfo n,Rect r,boolean control){
        int w=s.bounds.width();
        if(w<=0||r.top<s.bounds.top-Fluid.dp(this,4)||r.centerY()>s.bounds.top+Fluid.dp(this,124)
                ||r.height()<Fluid.dp(this,22)||r.height()>Fluid.dp(this,100)
                ||r.width()<Fluid.dp(this,20)||r.width()>w*.44f)return;
        float center=(r.centerX()-s.bounds.left)/(float)w;
        boolean left=center<=.27f&&r.left<=s.bounds.left+w*.18f;
        boolean right=center>=.65f&&r.left>=s.bounds.left+w*.49f;
        if(!left&&!right)return;
        String id=n.getViewIdResourceName();
        CharSequence d=n.getContentDescription();
        String sign=(id==null?"":id.toLowerCase(java.util.Locale.ROOT))+" "+(d!=null&&d.length()<90?Signals.normalized(d):"");
        boolean named=left?(sign.contains("sidebar")||sign.contains("drawer")||sign.contains("navigation")||sign.contains("menu")||sign.contains("laterale"))
            :(sign.contains("voice")||sign.contains("audio")||sign.contains("waveform")||sign.contains("more")||sign.contains("opzioni")||sign.contains("overflow")||sign.contains("menu"));
        if(!control&&!named)return;
        java.util.ArrayList<HeaderControl> list=left?s.headerLeft:s.headerRight;
        if(list.size()<32)list.add(new HeaderControl(r,named));
    }
    private void updateHeaderDock(Scan s){
        HeaderControl l=null,r=null;int best=Integer.MAX_VALUE,tolerance=Fluid.dp(this,24);
        for(HeaderControl a:s.headerLeft)for(HeaderControl b:s.headerRight){
            int diff=Math.abs(a.r.centerY()-b.r.centerY());
            if(diff>tolerance||b.r.left-a.r.right<Fluid.dp(this,45))continue;
            int score=diff+(Math.min(a.r.centerY(),b.r.centerY())-s.bounds.top)
                -(a.named?Fluid.dp(this,80):0)-(b.named?Fluid.dp(this,80):0);
            if(score<best){best=score;l=a;r=b;}
        }
        if(l==null||r==null)return;
        int rowY=(l.r.centerY()+r.r.centerY())/2;
        int left=l.r.right,right=r.r.left;
        // Include both right-hand controls and any enclosing clickable group.
        for(HeaderControl a:s.headerLeft)if(Math.abs(a.r.centerY()-rowY)<=tolerance&&a.r.right<right){
            left=Math.max(left,a.r.right);
        }
        for(HeaderControl b:s.headerRight)if(Math.abs(b.r.centerY()-rowY)<=tolerance&&b.r.left>left){
            right=Math.min(right,b.r.left);
        }
        if(right-left>=Fluid.dp(this,45)){
            // Preserve the centerline of the selected toolbar pair. The union
            // of adjacent nodes can include taller/offset accessibility bounds.
            int halfHeight=Math.max(l.r.height(),r.r.height())/2;
            dockGap.set(left,rowY-halfHeight,right,rowY+halfHeight);
        }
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
    private void surfaceLabel(Scan s,CharSequence value,Rect r,boolean editor){
        if(value==null||value.length()>64)return;
        String label=Signals.normalized(value);
        int w=s.bounds.width(),h=s.bounds.height();
        if(w<=0||h<=0)return;
        float y=(r.centerY()-s.bounds.top)/(float)h;
        boolean left=r.left<s.bounds.left+w*.24f&&r.centerX()<s.bounds.left+w*.57f;
        boolean small=r.height()<=Fluid.dp(this,96);
        // Only allowlisted navigation labels at their expected screen positions.
        // Home in the bottom tab bar, or arbitrary conversation text, is not
        // sufficient to hide the overlay.
        if(!editor&&small&&left&&y<.34f){
            if(label.equals("close sidebar")||label.equals("close navigation menu")||label.equals("close navigation drawer")
                ||label.equals("chiudi menu laterale")||label.equals("chiudi barra laterale"))s.drawerClose=true;
            if(label.equals("home"))s.drawerHome=true;
            if(label.equals("altro")||label.equals("more"))s.drawerMore=true;
            if(label.equals("chat")||label.equals("chats"))s.drawerChat=true;
        }
        if(!editor&&small&&y>.55f&&left&&(label.equals("nuova")||label.equals("new")||label.equals("new chat")||label.equals("nuova chat")))s.drawerNew=true;
        if(!editor&&small&&y>.55f&&(label.equals("impostazioni")||label.equals("settings")))s.drawerSettings=true;
        if(!editor&&small&&left&&r.centerY()<=s.bounds.top+Fluid.dp(this,100)
                &&(label.equals("indietro")||label.equals("torna indietro")||label.equals("back")
                ||label.equals("navigate back")||label.equals("navigate up")))s.headerBack=true;
        if(!editor&&small&&r.centerY()<=s.bounds.top+Fluid.dp(this,100)
                &&r.centerX()>s.bounds.left+w*.25f&&r.centerX()<s.bounds.left+w*.75f
                &&(label.equals("impostazioni")||label.equals("settings")))s.settingsTitle=true;
        if(editor&&(label.equals("cerca nelle impostazioni")||label.equals("search settings")
                ||label.equals("search in settings")))s.settingsSearch=true;
        if(!editor&&small&&y<.40f&&label.equals("account"))s.settingsAccount=true;
        if(!editor&&small&&y<.55f&&(label.equals("personalizza chatgpt")||label.equals("customize chatgpt")))s.settingsPersonalize=true;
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
                    if(onScreen&&n.isVisibleToUser()){
                        if(!ed){
                            collectHeaderControl(s,n,r,control);
                            surfaceLabel(s,n.getText(),r,false);
                            surfaceLabel(s,n.getContentDescription(),r,false);
                        }else{
                            // Do not inspect the editor's typed value for
                            // navigation detection; only its accessible hint.
                            surfaceLabel(s,n.getHintText(),r,true);
                            surfaceLabel(s,n.getContentDescription(),r,true);
                        }
                    }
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
                    if(onScreen&&n.isVisibleToUser()&&!ed&&n.getChildCount()==0){
                        CharSequence txt=n.getText();
                        if(txt==null||txt.length()==0)txt=n.getContentDescription();
                        String normalized=Signals.normalized(txt);
                        if(normalized.equals("fai l'upgrade")||normalized.equals("fai l’upgrade")||normalized.equals("upgrade"))s.upgradeAction=true;
                        if(normalized.equals("nuova chat")||normalized.equals("new chat"))s.newChatAction=true;
                        if(!control&&Signals.exhausted(txt)){
                            s.exhausted=true;
                            long reset=Signals.resetAt(txt,System.currentTimeMillis(),ZoneId.systemDefault());
                            if(reset>0)s.reset=reset;
                        }else if(!control&&Signals.explicitResetLabel(txt)){
                            long reset=Signals.resetAt(txt,System.currentTimeMillis(),ZoneId.systemDefault());
                            if(reset>0)s.reset=reset;
                        }else if(!control&&(y<.24f||y>.68f)&&Signals.limit(txt)){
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
        if(active)WebQuotaSync.responseUnavailable(this);
        active=false;chatSurface=false;chatEvidenceAt=0;lastTargetRootAt=0;limitVisible=false;previousTick=0;modelAt=0;model=Signals.Model.UNKNOWN;
        detector.resetWindow();lastComposer.setEmpty();lastBounds.setEmpty();dockGap.setEmpty();composerAt=0;lastComposerLength=-1;hideOverlay();
    }
    private void notifyLimit(Signals.Model m,long reset){
        if(!store.prefs.getBoolean("notifications",true))return;
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return;
        NotificationManager nm=getSystemService(NotificationManager.class);
        NotificationChannel channel=new NotificationChannel("limits","Avvisi limiti",NotificationManager.IMPORTANCE_DEFAULT);
        nm.createNotificationChannel(channel);
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        String msg=reset>0?"Di nuovo operativo: "+QuotaUi.time(reset):"Ripristino non indicato da ChatGPT";
        nm.notify(100,new Notification.Builder(this,"limits").setSmallIcon(R.drawable.ic_usage)
                .setContentTitle(m==Signals.Model.UNKNOWN?"Limite ChatGPT":"Limite ChatGPT · "+m.label).setContentText(msg).setContentIntent(open).setAutoCancel(true).build());
    }
    private void showOverlay(){
        if(overlay!=null)return;
        expanded=false;overlaySettled=false;systemPriorityHidden=false;systemClearAt=0;
        overlay=Fluid.col(this);
        overlay.setBackground(Fluid.bordered(this,0xFF17241F,0xFF729789,20));
        int pad=Fluid.dp(this,13);overlay.setPadding(pad,Fluid.dp(this,11),pad,Fluid.dp(this,11));
        overlay.setElevation(Fluid.dp(this,8));
        pos=new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                |WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,PixelFormat.TRANSLUCENT);
        pos.softInputMode=WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING;
        if(Build.VERSION.SDK_INT>=30){
            pos.setFitInsetsTypes(0);
            pos.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        }
        compactX=store.prefs.getInt("overlay_x",Fluid.dp(this,10));
        compactY=store.prefs.getInt("overlay_y",Fluid.dp(this,68));
        docked=store.prefs.getBoolean("overlay_docked",true);
        draggingCompact=false;
        compactCorrectionX=0;compactCorrectionY=0;
        anchorGeometry=store.prefs.getString("overlay_geometry","");
        rebuildOverlay();
        overlay.setAlpha(0f);
        try{wm.addView(overlay,pos);Diagnostics.popup(true);redraw();settleOverlay(++overlayRevision,0,null);}
        catch(RuntimeException e){Diagnostics.failure("popup",e);Diagnostics.popup(false);overlay=null;chip=null;compact=null;status=null;refreshButton=null;quotaShort=null;quotaWeek=null;}
    }
    private void rebuildOverlay(){
        if(overlay==null)return;
        overlay.removeAllViews();
        overlay.setBackground(Fluid.bordered(this,0xFF17241F,expanded?0xFF729789:0xFF456157,expanded?20:9));
        int pad=Fluid.dp(this,expanded?13:8);overlay.setPadding(pad,Fluid.dp(this,expanded?11:5),pad,Fluid.dp(this,expanded?11:5));
        compact=null;compactLayoutLogged=false;
        if(expanded){
            LinearLayout header=Fluid.col(this);
            Fluid.add(header,Fluid.text(this,"Quota disponibile",20,QuotaUi.OVERLAY_INK,true),0);
            Fluid.add(header,Fluid.text(this,"ChatGPT e Codex · ultimo dato letto",13,QuotaUi.OVERLAY_MUTED,false),2);
            chip=header;
        }else{
            compact=new QuotaUi.Compact(this,Math.max(1,popupFrame().width()-2*pad));
            chip=compact.view;
        }
        chip.setMinimumHeight(Fluid.dp(this,expanded?40:0));
        final boolean panelExpanded=expanded;
        chip.setContentDescription(panelExpanded?"MDO Usage, tocca per ridurre.":"MDO Usage, tocca per espandere. Trascina per spostare.");
        chip.setOnTouchListener(new View.OnTouchListener(){
            float x,y;int sx,sy;boolean moved;
            private void dragTo(MotionEvent e){
                float dx=e.getRawX()-x,dy=e.getRawY()-y;
                if(Math.abs(dx)+Math.abs(dy)>Fluid.dp(UsageService.this,7))moved=true;
                if(moved&&!panelExpanded&&overlay!=null&&!expanded){
                    docked=false;
                    Rect frame=popupFrame();
                    compactX=clamp(sx-Math.round(dx),frame.width()-overlay.getWidth());
                    compactY=clamp(sy+Math.round(dy),frame.height()-overlay.getHeight());
                    placeCompact();
                }
            }
            @Override public boolean onTouch(View v,MotionEvent e){
                switch(e.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:
                        x=e.getRawX();y=e.getRawY();sx=compactX;sy=compactY;moved=false;
                        draggingCompact=!panelExpanded;return true;
                    case MotionEvent.ACTION_MOVE:
                        dragTo(e);
                        return true;
                    case MotionEvent.ACTION_UP:
                        // Android may coalesce the final MOVE. Use the actual
                        // release coordinate so the drop lands under the finger.
                        dragTo(e);
                        draggingCompact=false;
                        if(moved&&!panelExpanded)finishCompactDrag();
                        else if(!moved)v.performClick();
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        draggingCompact=false;
                        if(moved&&!panelExpanded)finishCompactDrag();
                        return true;
                }return true;
            }
        });
        chip.setOnClickListener(v->setExpanded(!panelExpanded));
        overlay.addView(chip,new LinearLayout.LayoutParams(-1,-2));
        status=null;refreshButton=null;quotaShort=null;quotaWeek=null;
        if(expanded){
            LinearLayout body=Fluid.col(this);
            quotaShort=new QuotaUi.Tile(this,QuotaPanel.Period.SHORT,true);
            quotaWeek=new QuotaUi.Tile(this,QuotaPanel.Period.WEEKLY,true);
            Fluid.add(body,quotaShort.view,4);
            View separator=new View(this);separator.setBackgroundColor(0xFF41554B);
            LinearLayout.LayoutParams sep=new LinearLayout.LayoutParams(-1,Fluid.dp(this,1));sep.topMargin=Fluid.dp(this,10);body.addView(separator,sep);
            Fluid.add(body,quotaWeek.view,9);
            status=Fluid.text(this,"",14,QuotaUi.OVERLAY_MUTED,false);
            Fluid.add(body,status,8);
            refreshButton=overlayButton("Aggiorna quota",this::beginQuotaRefresh);
            refreshButton.setBackground(Fluid.rounded(this,0xFF365D4C,13));
            Fluid.add(body,refreshButton,8);
            LinearLayout actions=Fluid.row(this);
            TextView dash=overlayButton("Apri app",()->startActivity(new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
            actions.addView(dash,new LinearLayout.LayoutParams(0,Fluid.dp(this,40),1));
            TextView hide=overlayButton("Riduci",()->setExpanded(false));
            actions.addView(hide,new LinearLayout.LayoutParams(0,Fluid.dp(this,40),1));
            Fluid.add(body,actions,3);
            // Cap the scroll body to the available display rather than hiding
            // controls when Android uses a larger font or landscape layout.
            int available=Math.max(Fluid.dp(this,100),popupFrame().height()-Fluid.dp(this,148));
            ScrollView scroller=new ScrollView(this){
                @Override protected void onMeasure(int w,int h){
                    super.onMeasure(w,View.MeasureSpec.makeMeasureSpec(available,View.MeasureSpec.AT_MOST));
                }
            };
            scroller.setFillViewport(false);scroller.addView(body,new ScrollView.LayoutParams(-1,-2));
            overlay.addView(scroller,new LinearLayout.LayoutParams(-1,-2));
            pos.width=Math.max(1,Math.min(Fluid.dp(this,320),popupFrame().width()-Fluid.dp(this,20)));
            pos.height=WindowManager.LayoutParams.WRAP_CONTENT;
            // WindowManager centers the measured panel within the available frame.
            pos.gravity=Gravity.CENTER;
            pos.x=0;pos.y=0;
        }else{
            pos.width=compact.width+overlay.getPaddingLeft()+overlay.getPaddingRight();
            pos.height=compact.height+overlay.getPaddingTop()+overlay.getPaddingBottom();
            loadOrCreateAnchor();
            setCompactLayoutParams();
        }
        if(overlay.isAttachedToWindow()){
            try{wm.updateViewLayout(overlay,pos);}catch(RuntimeException ignored){}
        }
    }
    private void setExpanded(boolean value){
        if(overlay==null||expanded==value)return;
        draggingCompact=false;
        // Do not expose a frame measured with the old window size/gravity.
        // Android can otherwise briefly draw the expanded panel near the
        // compact anchor and jump to the center on the following layout pass.
        overlaySettled=false;overlay.animate().cancel();overlay.setAlpha(0f);setOverlayTouchable(false);
        expanded=value;
        rebuildOverlay();
        redraw();
        settleOverlay(++overlayRevision,0,null);
    }
    private void settleOverlay(int revision,int attempt,Rect previous){
        LinearLayout current=overlay;
        if(current==null)return;
        current.postDelayed(()->{
            if(overlay!=current||overlayRevision!=revision||!current.isAttachedToWindow())return;
            int[] xy=new int[2];current.getLocationOnScreen(xy);
            Rect actual=new Rect(xy[0],xy[1],xy[0]+current.getWidth(),xy[1]+current.getHeight());
            boolean measured=!actual.isEmpty(),stable=measured&&actual.equals(previous);
            if(measured&&stable&&attempt<6){
                Rect frame=popupFrame();
                if(expanded){
                    int dx=frame.centerX()-actual.centerX(),dy=frame.centerY()-actual.centerY();
                    if(Math.abs(dx)>Fluid.dp(this,3)||Math.abs(dy)>Fluid.dp(this,3)){
                        pos.x+=dx;pos.y+=dy;
                        try{wm.updateViewLayout(current,pos);}catch(RuntimeException ignored){}
                        settleOverlay(revision,attempt+1,null);return;
                    }
                }else if(actual.width()==pos.width&&actual.height()==pos.height){
                    // Validate the actual on-screen rectangle rather than
                    // assuming every Android window manager uses the same
                    // origin. Do this before revealing; never chase a moving
                    // toolbar or repeatedly adjust a visible popup.
                    int wantedLeft=frame.right-compactX-pos.width;
                    int wantedTop=frame.top+compactY;
                    int dx=wantedLeft-actual.left,dy=wantedTop-actual.top;
                    if(Math.abs(dx)>1||Math.abs(dy)>1){
                        compactCorrectionX-=dx; // RIGHT gravity: positive x moves left.
                        compactCorrectionY+=dy;
                        setCompactLayoutParams();
                        try{wm.updateViewLayout(current,pos);}catch(RuntimeException ignored){}
                        if(BuildConfig.DEBUG)android.util.Log.i("MDOUsageLayout","compact_origin_calibrated");
                        settleOverlay(revision,attempt+1,null);return;
                    }
                }
            }
            if((!stable||attempt<2)&&attempt<7){
                settleOverlay(revision,attempt+1,actual);return;
            }
            overlaySettled=true;
            updateSystemPrioritySafely();
            if(!systemPriorityHidden){
                setOverlayTouchable(true);current.animate().alpha(1f).setDuration(100).start();
                Diagnostics.popup(true);
            }
        },attempt==0?55L:40L);
    }
    private void saveCompactPosition(){
        store.prefs.edit().putInt("overlay_x",compactX).putInt("overlay_y",compactY)
            .putBoolean("overlay_docked",docked).putInt("overlay_anchor_version",ANCHOR_VERSION)
            .putString("overlay_geometry",anchorGeometry).putInt("overlay_magnet_x",magnetX)
            .putInt("overlay_magnet_y",magnetY).apply();
    }
    private static int clamp(int value,int max){return Math.max(0,Math.min(value,Math.max(0,max)));}
    /** Physical display coordinates independent of the keyboard and app content. */
    private Rect displayFrame(){
        if(Build.VERSION.SDK_INT>=30)return new Rect(wm.getCurrentWindowMetrics().getBounds());
        android.util.DisplayMetrics metrics=new android.util.DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(metrics);
        return new Rect(0,0,metrics.widthPixels,metrics.heightPixels);
    }
    private Rect popupFrame(){
        Rect frame=displayFrame();
        if(Build.VERSION.SDK_INT>=30){
            android.graphics.Insets insets=wm.getCurrentWindowMetrics().getWindowInsets().getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            frame.inset(insets.left,insets.top,insets.right,insets.bottom);
        }else{
            int id=getResources().getIdentifier("status_bar_height","dimen","android");
            if(id!=0)frame.top+=getResources().getDimensionPixelSize(id);
            int nav=getResources().getIdentifier("navigation_bar_height","dimen","android");
            if(nav!=0)frame.bottom-=getResources().getDimensionPixelSize(nav);
        }
        return frame.isEmpty()?displayFrame():frame;
    }
    private String geometrySignature(){
        Rect full=displayFrame(),safe=popupFrame();
        return full.toShortString()+safe.toShortString()+"/"+getResources().getDisplayMetrics().densityDpi
            +"/"+getResources().getConfiguration().fontScale;
    }
    /** The magnet is a stationary target, sampled once per physical display configuration. */
    private Point dockPosition(Rect frame,int width,int height){
        int cx,cy;
        if(!dockGap.isEmpty()){
            cx=dockGap.centerX();cy=dockGap.centerY();
            if(width>dockGap.width()-Fluid.dp(this,8)){
                cx=frame.centerX();cy=dockGap.bottom+Fluid.dp(this,5)+height/2;
            }
        }else{
            cx=frame.left+Math.round(frame.width()*.43f);
            cy=frame.top+Fluid.dp(this,52);
        }
        return new Point(clamp(frame.right-cx-width/2,frame.width()-width),
                clamp(cy-frame.top-height/2,frame.height()-height));
    }
    private void loadOrCreateAnchor(){
        Rect frame=popupFrame();
        String geometry=geometrySignature();
        boolean stored=store.prefs.getInt("overlay_anchor_version",0)==ANCHOR_VERSION
            &&geometry.equals(store.prefs.getString("overlay_geometry",""))
            &&store.prefs.contains("overlay_magnet_x")&&store.prefs.contains("overlay_magnet_y")
            &&store.prefs.contains("overlay_x")&&store.prefs.contains("overlay_y");
        if(stored){
            magnetX=store.prefs.getInt("overlay_magnet_x",0);
            magnetY=store.prefs.getInt("overlay_magnet_y",0);
        }else{
            Point anchor=dockPosition(frame,pos.width,pos.height);
            magnetX=anchor.x;magnetY=anchor.y;
            if(docked){compactX=magnetX;compactY=magnetY;}
        }
        magnetX=clamp(magnetX,frame.width()-pos.width);magnetY=clamp(magnetY,frame.height()-pos.height);
        compactX=clamp(compactX,frame.width()-pos.width);compactY=clamp(compactY,frame.height()-pos.height);
        anchorGeometry=geometry;
        saveCompactPosition();
    }
    private void finishCompactDrag(){
        if(overlay==null||expanded)return;
        int radius=Fluid.dp(this,36);
        docked=Math.abs(compactX-magnetX)<=radius&&Math.abs(compactY-magnetY)<=radius;
        if(docked){compactX=magnetX;compactY=magnetY;}
        saveCompactPosition();placeCompact();
    }
    private void setCompactLayoutParams(){
        // Layout is relative to the whole display (not resizing app/IME insets).
        Rect frame=popupFrame(),display=displayFrame();
        pos.gravity=Gravity.TOP|Gravity.RIGHT;
        pos.x=display.right-frame.right+compactX+compactCorrectionX;
        pos.y=frame.top-display.top+compactY+compactCorrectionY;
        // Test a real WindowManager layout with artificial ROM-style offsets.
        // This path is compiled out of the signed production APK.
        if(BuildConfig.DEBUG&&store.prefs.getBoolean("debug_overlay_origin",false)){
            pos.x+=Fluid.dp(this,7);
            pos.y+=Fluid.dp(this,24);
        }
    }
    private void placeCompact(){
        if(overlay==null||expanded||pos==null)return;
        int oldX=pos.x,oldY=pos.y,oldGravity=pos.gravity;
        setCompactLayoutParams();
        if((oldX!=pos.x||oldY!=pos.y||oldGravity!=pos.gravity)&&overlay.isAttachedToWindow()){
            try{wm.updateViewLayout(overlay,pos);}catch(RuntimeException ignored){}
            queuePriorityCheck(35);
        }
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration config){
        super.onConfigurationChanged(config);
        if(overlay!=null&&!geometrySignature().equals(anchorGeometry)){
            // Physical rotation/density/font changes are the sole automatic
            // reason to reconstruct the compact window. Sample the new toolbar
            // on the next scan. Keyboard and streaming changes do not qualify.
            dockGap.setEmpty();hideOverlay();queueScan();
        }
    }
    private TextView overlayButton(String label,Runnable action){
        TextView t=Fluid.text(this,label,15,QuotaUi.OVERLAY_INK,true);t.setGravity(Gravity.CENTER);t.setMinHeight(Fluid.dp(this,44));t.setOnClickListener(v->action.run());return t;
    }
    private void beginQuotaRefresh(){
        if(!WebQuotaSync.enabled(this)||"LOGIN".equals(WebQuotaSync.state(this))){
            startActivity(new Intent(this,WebQuotaActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));return;
        }
        WebQuotaSync.request(this,true);
        setExpanded(false);
    }
    private void redraw(){
        if(chip==null||overlay==null)return;
        long now=System.currentTimeMillis(),elapsed=SystemClock.elapsedRealtime();
        UsageStore.Limit l=store.latestLimit();
        boolean warning=l!=null && l.active(now);
        UsageStore.Quota a=store.quota(QuotaPanel.Period.SHORT),b=store.quota(QuotaPanel.Period.WEEKLY);
        boolean refreshing=WebQuotaSync.busy();
        if(compact!=null){
            compact.update(a,b,now,refreshing,warning);
            String spoken="Quota rimanente: 5 ore "+QuotaUi.percent(a,now)+", rinnovo "+QuotaUi.smallTimer(a,now)
                +"; 7 giorni "+QuotaUi.percent(b,now)+", rinnovo "+QuotaUi.smallTimer(b,now)+". "+QuotaUi.shortStatus(a,b,now)+". "+WebQuotaSync.label(this,true)+(warning?". Limite rilevato.":"")+". Tocca per espandere. Trascina per spostare.";
            if(!android.text.TextUtils.equals(chip.getContentDescription(),spoken))chip.setContentDescription(spoken);
            if(BuildConfig.DEBUG){
                int probe=store.prefs.getInt("debug_overlay_probe",0);
                if(probe>0&&probe!=debugProbeLogged){
                    QuotaUi.Compact checked=compact;
                    checked.view.postDelayed(()->{
                        if(compact==checked&&probe!=debugProbeLogged&&store.prefs.getInt("debug_overlay_probe",0)==probe
                            &&a!=null&&b!=null&&checked.layoutValid()&&checked.view.getWidth()==checked.width
                            &&android.text.TextUtils.equals(checked.shortValue.getText(),QuotaUi.percent(a,now))
                            &&android.text.TextUtils.equals(checked.weekValue.getText(),QuotaUi.percent(b,now))
                            &&android.text.TextUtils.equals(checked.shortTimer.getText(),QuotaUi.renewalClock(a.reset,a.precision,now))
                            &&android.text.TextUtils.equals(checked.weekTimer.getText(),QuotaUi.renewalClock(b.reset,b.precision,now))){
                            debugProbeLogged=probe;android.util.Log.i("MDOUsageLayout","compact_probe_valid="+probe);
                        }
                    },180);
                }
            }
            if(BuildConfig.DEBUG&&!compactDeltaLogged&&(!QuotaUi.drop(a,now).isEmpty()||!QuotaUi.drop(b,now).isEmpty())){
                QuotaUi.Compact checked=compact;
                checked.view.postDelayed(()->{
                    if(compact==checked&&!compactDeltaLogged&&checked.layoutValid()
                        &&android.text.TextUtils.equals(checked.shortValue.getText(),QuotaUi.percent(a,now))
                        &&android.text.TextUtils.equals(checked.weekValue.getText(),QuotaUi.percent(b,now))){
                        compactDeltaLogged=true;android.util.Log.i("MDOUsageLayout","compact_percent_update_valid=true");
                    }
                },250);
            }
            if(BuildConfig.DEBUG&&QuotaUi.known(a,now)&&QuotaUi.known(b,now)&&!compactLayoutLogged){
                QuotaUi.Compact checked=compact;
                checked.view.postDelayed(()->{
                    if(compact==checked&&!compactLayoutLogged&&checked.layoutValid()){
                        compactLayoutLogged=true;
                        // Synthetic emulator check; never log percentages or chat text.
                        android.util.Log.i("MDOUsageLayout","compact_layout_valid=true");
                    }
                },250);
            }
        }
        if(quotaShort!=null)quotaShort.update(a,now);
        if(quotaWeek!=null)quotaWeek.update(b,now);
        if(refreshButton!=null)refreshButton.setText(!WebQuotaSync.enabled(this)||"LOGIN".equals(WebQuotaSync.state(this))?"Collega account":refreshing?"Sincronizzazione…":"Sincronizza ora  ↻");
        if(status!=null)status.setText(warning ? "Possibile limite rilevato"+(l.reset>now?" · Ripristino "+QuotaUi.time(l.reset):"")
            :WebQuotaSync.label(this,false)+" · "+QuotaUi.freshness(a,b,now));
    }
    private void hideOverlay(){
        if(overlay!=null){
            ++overlayRevision;overlay.animate().cancel();
            try{wm.removeViewImmediate(overlay);}catch(RuntimeException ignored){}
        }
        overlay=null;chip=null;compact=null;status=null;refreshButton=null;quotaShort=null;quotaWeek=null;expanded=false;draggingCompact=false;
        overlaySettled=false;systemPriorityHidden=false;systemClearAt=0;
        if(handler!=null)handler.removeCallbacks(priorityCheck);
        priorityCheckQueued=false;Diagnostics.popup(false);
    }
    @Override public void onInterrupt(){deactivate();}
    @Override public boolean onUnbind(Intent i){shutdown();return super.onUnbind(i);}
    @Override public void onDestroy(){shutdown();super.onDestroy();}
    private void shutdown(){serviceAlive=false;Diagnostics.disconnected();if(handler!=null)handler.removeCallbacksAndMessages(null);deactivate();}
}

