package it.mdovideo.usage;

import android.app.Activity;
import android.content.Intent;
import android.os.*;
import android.webkit.*;
import android.widget.*;
import android.view.*;
import java.util.*;

public final class WebQuotaActivity extends Activity {
    private WebView web;
    private TextView status,address,connect;
    private final Handler h=new Handler(Looper.getMainLooper());
    private boolean destroyed,reading=false;
    private List<QuotaPanel.Reading> verified=Collections.emptyList();
    private final Runnable poll=new Runnable(){
        public void run(){
            if(destroyed)return;
            if(web!=null&&!reading&&WebQuotaReader.usageUrl(web.getUrl())){
                reading=true;
                WebQuotaReader.read(web,r->{
                    reading=false;
                    if(destroyed)return;
                    verified=r;
                    boolean ready=WebQuotaReader.complete(r);
                    connect.setEnabled(ready);connect.setAlpha(ready?1f:.45f);
                    status.setText(ready?"Quote riconosciute. Verifica che sia il tuo account, poi collega.":"Attendo le due percentuali della pagina ufficiale…");
                });
            }
            h.postDelayed(this,2000);
        }
    };
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        WebQuotaSync.pauseForSetup(this);
        LinearLayout root=Fluid.col(this);
        root.setBackgroundColor(Fluid.dark(this)?0xFF131A17:0xFFFFFFFF);
        root.setPadding(Fluid.dp(this,12),Fluid.dp(this,12),Fluid.dp(this,12),Fluid.dp(this,8));
        if(Build.VERSION.SDK_INT>=35)root.setOnApplyWindowInsetsListener((v,i)->{
            android.graphics.Insets in=i.getInsets(WindowInsets.Type.systemBars());
            v.setPadding(in.left+Fluid.dp(this,12),in.top+Fluid.dp(this,12),in.right+Fluid.dp(this,12),in.bottom+Fluid.dp(this,8));return i;
        });
        Fluid.add(root,Fluid.text(this,"Collega ChatGPT",22,Fluid.ink(this),true),0);
        Fluid.add(root,Fluid.text(this,"Accedi nella pagina ufficiale. La sessione WebView resta sul telefono; MDO non legge password o token.",13,Fluid.muted(this),false),4);
        address=Fluid.text(this,"chatgpt.com",12,Fluid.accent(this),true);
        Fluid.add(root,address,4);
        status=Fluid.text(this,"Aprendo Utilizzo e limiti…",13,Fluid.ink(this),false);
        Fluid.add(root,status,4);
        LinearLayout row=Fluid.row(this);
        TextView reload=action("Apri quota",()->{verified=Collections.emptyList();connect.setEnabled(false);web.loadUrl(WebQuotaReader.LEGACY);});
        connect=action("Collega",()->{
            if(!WebQuotaReader.usageUrl(web.getUrl())||!WebQuotaReader.complete(verified))return;
            UsageStore.get(this).clearQuota(); // A new connection may be a different account.
            WebQuotaReader.save(this,verified);
            CookieManager.getInstance().flush();
            WebQuotaSync.connected(this,web.getUrl());
            QuotaAlerts.check(this);
            Toast.makeText(this,"Account collegato · lettura riuscita",Toast.LENGTH_SHORT).show();
            finish();
        });
        connect.setEnabled(false);connect.setAlpha(.45f);
        row.addView(reload,new LinearLayout.LayoutParams(0,-2,1));
        row.addView(connect,new LinearLayout.LayoutParams(0,-2,1));
        Fluid.add(root,row,6);
        try{
            web=WebQuotaReader.create(this);
            web.setWebViewClient(new WebViewClient(){
                @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){
                    if(!r.isForMainFrame())return false;
                    boolean allowed=WebQuotaReader.loginUrl(r.getUrl().toString());
                    if(!allowed)status.setText("Collegamento esterno bloccato. Torna alla pagina quota.");
                    return !allowed;
                }
                @Override public void onPageStarted(WebView w,String url,android.graphics.Bitmap icon){
                    verified=Collections.emptyList();connect.setEnabled(false);
                    android.net.Uri u=android.net.Uri.parse(url);
                    address.setText("Sito: "+(u.getHost()==null?"—":u.getHost()));
                    if(!WebQuotaReader.loginUrl(url)){w.stopLoading();status.setText("Pagina non autorizzata.");return;}
                    status.setText(WebQuotaReader.usageUrl(url)?"Caricamento delle quote…":"Completa l’accesso, poi premi Apri quota.");
                }
                @Override public void onReceivedError(WebView w,WebResourceRequest r,WebResourceError e){
                    if(r.isForMainFrame())status.setText("Pagina non raggiungibile. Riprova con Apri quota.");
                }
                @Override public void onReceivedSslError(WebView w,SslErrorHandler handler,android.net.http.SslError e){
                    handler.cancel();status.setText("Connessione sicura non riuscita.");
                }
            });
            root.addView(web,new LinearLayout.LayoutParams(-1,0,1));
            setContentView(root);web.loadUrl(WebQuotaReader.URL);h.postDelayed(poll,1500);
        }catch(RuntimeException e){status.setText("WebView non disponibile su questo telefono.");setContentView(root);}
    }
    private TextView action(String label,Runnable r){
        TextView t=Fluid.text(this,label,15,Fluid.accent(this),true);t.setGravity(Gravity.CENTER);t.setMinHeight(Fluid.dp(this,48));t.setOnClickListener(v->r.run());return t;
    }
    @Override protected void onDestroy(){
        destroyed=true;h.removeCallbacksAndMessages(null);
        if(web!=null){web.stopLoading();web.destroy();web=null;}
        WebQuotaSync.resumeAfterSetup(this);
        super.onDestroy();
    }
}
