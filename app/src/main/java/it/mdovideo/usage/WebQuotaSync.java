package it.mdovideo.usage;

import android.app.job.*;
import android.content.*;
import android.os.*;
import android.view.View;
import android.webkit.*;
import java.util.*;

// A separate, opt-in, on-device web session. No UI navigation in ChatGPT,
// no private endpoints, no cookie extraction. Android can delay background work.
final class WebQuotaSync {
    static final String KEY="web_sync_enabled", STATE="web_sync_state";
    static final String PENDING="web_pending_send", READY="web_pending_ready";
    static final int JOB_ID=42011;
    private static final Handler h=new Handler(Looper.getMainLooper());
    private static WebView web;
    private static boolean setup, inFlight;
    private static long nextCheck,lastStopSeen;
    private static boolean responding;
    private static long coveredSend,fetchStarted;
    private static Context app;
    private static int generation;
    static boolean enabled(Context c){return UsageStore.get(c).prefs.getBoolean(KEY,false);}
    static String state(Context c){return UsageStore.get(c).prefs.getString(STATE,"OFF");}
    static boolean busy(){return inFlight;}
    static String label(Context c,boolean compact){
        android.content.SharedPreferences p=UsageStore.get(c).prefs;
        if(!p.getBoolean(KEY,false))return compact?"Collega account":"Collega l’account per aggiornare in background.";
        if(inFlight)return "Sincronizzazione…";
        String status=p.getString(STATE,"OFF");
        if("LOGIN".equals(status))return compact?"Accedi di nuovo":"Sessione scaduta: ricollega il tuo account.";
        if("ERROR".equals(status))return compact?"Sync non riuscita":"Lettura web non riuscita; riproverò in automatico.";
        if(p.getLong(PENDING,0)>0)return responding?(compact?"Risposta · sync":"Lettura periodica durante la risposta; ultima lettura dopo la risposta."):(compact?"Agg. in attesa":"Nuova lettura in coda dopo l’invio.");
        long last=p.getLong("web_last_success",0);
        return last>0?"Sync "+QuotaUi.age(last,System.currentTimeMillis()):"In attesa di sync";
    }
    static void connected(Context c,String observedUrl){
        UsageStore.get(c).prefs.edit().putBoolean(KEY,true).putBoolean("web_legacy_route",WebQuotaReader.usageUrl(observedUrl)&&"/codex/settings/usage".equals(android.net.Uri.parse(observedUrl).getPath())).putString(STATE,"OK").remove(PENDING).remove(READY).putLong("web_last_success",System.currentTimeMillis()).putLong("web_last_attempt",System.currentTimeMillis()).apply();
        nextCheck=0;responding=false;lastStopSeen=0;schedule(c);
    }
    static void pauseForSetup(Context c){setup=true;if(inFlight)finish(generation,"ERROR");}
    static void resumeAfterSetup(Context c){setup=false;}
    static void disconnect(Context c){
        UsageStore.get(c).prefs.edit().putBoolean(KEY,false).putString(STATE,"OFF").remove("web_last_success").remove("web_last_attempt").remove(PENDING).remove(READY).apply();
        responding=false;lastStopSeen=0;
        if(inFlight)finish(generation,"OFF");
        JobScheduler js=c.getSystemService(JobScheduler.class);if(js!=null)js.cancel(JOB_ID);
        // Only this application's WebView session; not Chrome or ChatGPT.
        CookieManager.getInstance().removeAllCookies(null);
        CookieManager.getInstance().flush();WebStorage.getInstance().deleteAllData();
    }
    static void schedule(Context c){
        if(!enabled(c))return;
        JobScheduler js=c.getSystemService(JobScheduler.class);
        if(js!=null&&js.getPendingJob(JOB_ID)==null){
            try{js.schedule(new JobInfo.Builder(JOB_ID,new ComponentName(c,QuotaSyncJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(15*60_000L).build());}catch(RuntimeException ignored){}
        }
    }
    /** Call only from the already deduplicated local send detector. */
    static void noteSend(Context c,Signals.Model model){
        if(!enabled(c)||"LOGIN".equals(state(c))||!DynamicSyncPolicy.consumesMaybe(model))return;
        android.content.SharedPreferences p=UsageStore.get(c).prefs;
        long now=System.currentTimeMillis();
        long token=Math.max(now,p.getLong(PENDING,0)+1);
        p.edit().putLong(PENDING,token).putLong(READY,now+DynamicSyncPolicy.NO_RESPONSE_SIGNAL).apply();
        nextCheck=0;
    }
    /** The Stop control is a transient boolean, never a read of response content. */
    static void observeResponse(Context c,boolean composerVisible,boolean stop){
        if(!enabled(c))return;
        android.content.SharedPreferences p=UsageStore.get(c).prefs;
        if(p.getLong(PENDING,0)==0){responding=false;lastStopSeen=0;return;}
        long elapsed=SystemClock.elapsedRealtime();
        if(stop){responding=true;lastStopSeen=elapsed;return;}
        if(responding&&composerVisible&&elapsed-lastStopSeen>=DynamicSyncPolicy.STOP_STABLE){
            responding=false;lastStopSeen=0;
            p.edit().putLong(READY,System.currentTimeMillis()+DynamicSyncPolicy.AFTER_RESPONSE).apply();
            nextCheck=0;
        }else if(responding&&!composerVisible&&elapsed-lastStopSeen>=3_000L)responseUnavailable(c);
    }
    static void responseUnavailable(Context c){
        if(!responding)return;
        responding=false;lastStopSeen=0;
        android.content.SharedPreferences p=UsageStore.get(c).prefs;
        if(p.getLong(PENDING,0)>0)p.edit().putLong(READY,System.currentTimeMillis()+DynamicSyncPolicy.NO_RESPONSE_SIGNAL).apply();
        nextCheck=0;
    }
    static void maybe(Context c){
        long e=SystemClock.elapsedRealtime();
        if(e<nextCheck)return;
        boolean queued=UsageStore.get(c).prefs.getLong(PENDING,0)>0;
        nextCheck=e+(queued?2_000L:10_000L);
        request(c,false);
    }
    static void request(Context c,boolean force){
        if(setup||inFlight||!enabled(c))return;
        UsageStore store=UsageStore.get(c);
        if("LOGIN".equals(state(c)))return;
        long now=System.currentTimeMillis();
        long last=store.prefs.getLong("web_last_attempt",0);
        long pending=store.prefs.getLong(PENDING,0),ready=store.prefs.getLong(READY,0);
        if(!DynamicSyncPolicy.due(now,last,pending,ready,responding,"ERROR".equals(state(c)),force))return;
        coveredSend=DynamicSyncPolicy.pendingReady(now,pending,ready,responding)?pending:0;
        fetchStarted=now;
        app=c.getApplicationContext();
        store.prefs.edit().putLong("web_last_attempt",now).apply();
        inFlight=true;int id=++generation;
        try{
            web=WebQuotaReader.create(app);
            int w=Fluid.dp(app,430),height=Fluid.dp(app,900);
            web.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
            web.layout(0,0,w,height);
            web.setWebViewClient(new WebViewClient(){
                @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){
                    if(!r.isForMainFrame())return false;
                    String url=r.getUrl().toString();
                    if(WebQuotaReader.usageUrl(url))return false;
                    // Never follow sign-in or another page invisibly.
                    h.post(()->finish(id,WebQuotaReader.loginUrl(url)?"LOGIN":"ERROR"));return true;
                }
                @Override public void onPageStarted(WebView v,String url,android.graphics.Bitmap b){
                    if(!WebQuotaReader.usageUrl(url))h.post(()->finish(id,WebQuotaReader.loginUrl(url)?"LOGIN":"ERROR"));
                }
                @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){
                    if(r.isForMainFrame())h.post(()->finish(id,"ERROR"));
                }
                @Override public void onReceivedHttpError(WebView v,WebResourceRequest r,WebResourceResponse e){
                    if(r.isForMainFrame())h.post(()->finish(id,e.getStatusCode()==401||e.getStatusCode()==403?"LOGIN":"ERROR"));
                }
                @Override public void onReceivedSslError(WebView v,SslErrorHandler handler,android.net.http.SslError e){
                    handler.cancel();h.post(()->finish(id,"ERROR"));
                }
            });
            web.loadUrl(store.prefs.getBoolean("web_legacy_route",false)?WebQuotaReader.LEGACY:WebQuotaReader.URL);
            h.postDelayed(()->poll(id,0),2500);
            h.postDelayed(()->finish(id,"ERROR"),35_000);
        }catch(RuntimeException e){finish(id,"ERROR");}
    }
    private static void poll(int id,int n){
        if(!inFlight||id!=generation||web==null)return;
        if(!WebQuotaReader.usageUrl(web.getUrl())){
            if(n<12)h.postDelayed(()->poll(id,n+1),2000);
            return;
        }
        WebQuotaReader.read(web,r->{
            if(!inFlight||id!=generation)return;
            if(complete(r)){
                WebQuotaReader.save(app,r);
                android.content.SharedPreferences prefs=UsageStore.get(app).prefs;
                android.content.SharedPreferences.Editor edit=prefs.edit().putLong("web_last_success",System.currentTimeMillis());
                if(DynamicSyncPolicy.acknowledge(coveredSend,prefs.getLong(PENDING,0),prefs.getLong(READY,0),fetchStarted,responding)){
                    edit.remove(PENDING).remove(READY);responding=false;lastStopSeen=0;
                }
                edit.apply();
                finish(id,"OK");QuotaAlerts.check(app);
            }else if(n<12){h.postDelayed(()->poll(id,n+1),2000);}
            else finish(id,"ERROR");
        });
    }
    private static boolean complete(List<QuotaPanel.Reading> r){return WebQuotaReader.complete(r);}
    private static void finish(int id,String status){
        if(!inFlight||id!=generation)return;
        inFlight=false;
        if(web!=null){try{web.stopLoading();web.destroy();}catch(RuntimeException ignored){}web=null;}
        try{CookieManager.getInstance().flush();}catch(RuntimeException ignored){}
        if(app!=null&&enabled(app))UsageStore.get(app).prefs.edit().putString(STATE,status).apply();
    }
}
