package it.mdovideo.usage;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class MainActivity extends Activity {
    private UsageStore store;
    private LinearLayout content;
    private ScrollView scroll;
    private int period=1;
    private boolean settings=false,activityPage=false;
    private final Handler healthHandler=new Handler(Looper.getMainLooper());
    private String lastHealth="";
    private final QuotaUi.Tile[] quotaTiles=new QuotaUi.Tile[2];
    private String healthKey(){return access()+":"+store.prefs.getBoolean("enabled",true)+":"+Diagnostics.health()+":"+WebQuotaSync.state(this)+":"+WebQuotaSync.busy()+":"+WebQuotaSync.enabled(this)+":"+store.prefs.getLong("web_last_success",0);}
    private final Runnable healthRefresh=new Runnable(){
        public void run(){
            String h=healthKey();
            if(!h.equals(lastHealth)){render();}
            else if(!settings&&!activityPage){
                long n=System.currentTimeMillis();
                for(QuotaPanel.Period p:QuotaPanel.Period.values()){
                    int i=p.ordinal();
                    if(quotaTiles[i]!=null)quotaTiles[i].update(store.quota(p),n);
                }
            }
            healthHandler.postDelayed(this,1500);
        }
    };
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        store=UsageStore.get(this);
        if(b!=null){period=b.getInt("period",1);settings=b.getBoolean("settings");activityPage=b.getBoolean("activityPage");}
        render();
    }
    @Override protected void onResume(){super.onResume();if(store!=null){WebQuotaSync.schedule(this);WebQuotaSync.maybe(this);render();healthHandler.removeCallbacks(healthRefresh);healthHandler.postDelayed(healthRefresh,1500);}}
    @Override protected void onPause(){healthHandler.removeCallbacks(healthRefresh);super.onPause();}
    @Override protected void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);state.putInt("period",period);state.putBoolean("settings",settings);state.putBoolean("activityPage",activityPage);}
    private boolean access(){
        String enabled=Settings.Secure.getString(getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if(enabled==null)return false;
        ComponentName target=new ComponentName(this,UsageService.class);
        for(String s:enabled.split(":"))if(target.equals(ComponentName.unflattenFromString(s)))return true;
        return false;
    }
    private TextView title(String s,int size){return Fluid.text(this,s,size,Fluid.ink(this),true);}
    private TextView note(String s){return Fluid.text(this,s,13,Fluid.muted(this),false);}
    private LinearLayout card(){
        LinearLayout l=Fluid.col(this);Fluid.pad(this,l,17);
        l.setBackground(Fluid.bordered(this,Fluid.panel(this),Fluid.dark(this)?0xFF35413D:0xFFE0E8E2,24));
        Fluid.add(content,l,12);return l;
    }
    private TextView button(String s,boolean filled,Runnable action){
        TextView t=Fluid.text(this,s,14,filled?0xFF0C2C20:Fluid.accent(this),true);
        t.setGravity(Gravity.CENTER);t.setMinHeight(Fluid.dp(this,46));
        t.setPadding(Fluid.dp(this,14),Fluid.dp(this,8),Fluid.dp(this,14),Fluid.dp(this,8));
        t.setBackground(Fluid.rounded(this,filled?Fluid.GREEN:(Fluid.dark(this)?0xFF2C3D36:0xFFE7F2EB),18));
        t.setOnClickListener(v->action.run());return t;
    }
    private void render(){
        lastHealth=healthKey();
        java.util.Arrays.fill(quotaTiles,null);
        int y=scroll==null?0:scroll.getScrollY();
        getWindow().setStatusBarColor(Fluid.bg(this));getWindow().setNavigationBarColor(Fluid.bg(this));
        getWindow().getDecorView().setSystemUiVisibility(Fluid.dark(this)?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        LinearLayout root=Fluid.col(this);root.setBackgroundColor(Fluid.bg(this));
        root.setOnApplyWindowInsetsListener((v,insets)->{
            if(Build.VERSION.SDK_INT>=30){
                android.graphics.Insets a=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                v.setPadding(a.left,a.top,a.right,a.bottom);
            }else v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets;
        });
        scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);
        content=Fluid.col(this);content.setPadding(Fluid.dp(this,20),Fluid.dp(this,22),Fluid.dp(this,20),Fluid.dp(this,18));
        scroll.addView(content,new ScrollView.LayoutParams(-1,-2));root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout nav=Fluid.row(this);nav.setPadding(Fluid.dp(this,18),Fluid.dp(this,8),Fluid.dp(this,18),Fluid.dp(this,10));
        nav.setBackgroundColor(Fluid.bg(this));
        addWeighted(nav,navButton("Quota",!settings&&!activityPage,()->navigate(false,false)));
        addWeighted(nav,navButton("Attività",!settings&&activityPage,()->navigate(false,true)));
        addWeighted(nav,navButton("Impostazioni",settings,()->navigate(true,false)));
        root.addView(nav,new LinearLayout.LayoutParams(-1,-2));
        setContentView(root);root.requestApplyInsets();
        if(settings)renderSettings();else if(activityPage)renderActivity();else renderHome();
        if(y>0)scroll.post(()->scroll.scrollTo(0,y));
    }
    private TextView navButton(String label,boolean selected,Runnable action){
        TextView t=button(label,selected,action);
        t.setTextSize(13);t.setSingleLine(true);
        t.setPadding(Fluid.dp(this,5),Fluid.dp(this,8),Fluid.dp(this,5),Fluid.dp(this,8));
        return t;
    }
    private void navigate(boolean toSettings,boolean toActivity){
        settings=toSettings;activityPage=toActivity;
        if(scroll!=null)scroll.scrollTo(0,0);
        render();
    }
    private void addWeighted(LinearLayout row,View v){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.setMargins(Fluid.dp(this,3),0,Fluid.dp(this,3),0);row.addView(v,p);
    }
    private void renderHome(){
        LinearLayout top=Fluid.row(this);
        TextView header=title("MDO Usage",29);top.addView(header,new LinearLayout.LayoutParams(0,-2,1));
        content.addView(top);
        boolean permission=access(),configured=store.prefs.getBoolean("enabled",true);
        boolean enabled=permission&&configured&&Diagnostics.live();
        boolean statusIssue=!enabled||!store.prefs.getBoolean("overlay",true);
        LinearLayout monitor=statusIssue?card():Fluid.col(this);
        if(!statusIssue)Fluid.add(content,monitor,8);
        String label=!permission?"Accessibilità non autorizzata":!configured?"Monitoraggio in pausa":!Diagnostics.live()?"Servizio Android non attivo":"Monitoraggio attivo";
        Fluid.add(monitor,Fluid.text(this,(enabled?"●  ":"○  ")+label,16,enabled?Fluid.accent(this):Fluid.muted(this),true),0);
        if(!enabled){
            Fluid.add(monitor,note(permission&&configured?"Android ha il permesso, ma il servizio non risponde. Riattiva MDO Usage nelle impostazioni di accessibilità.":"Consenti l’accessibilità e il monitoraggio per mostrare il popup in ChatGPT."),6);
            Fluid.add(monitor,button(permission&&configured?"Riattiva servizio":"Attiva monitoraggio",true,this::enable),12);
        }else if(!store.prefs.getBoolean("overlay",true)){
            Fluid.add(monitor,note("Popup disattivato nelle impostazioni."),6);
            Fluid.add(monitor,button("Mostra popup",false,()->{store.prefs.edit().putBoolean("overlay",true).apply();render();}),8);
        }
        LinearLayout quota=card();
        Fluid.add(quota,title("Quota disponibile",23),0);
        Fluid.add(quota,note("ChatGPT e Codex · ultimo dato letto"),3);
        long quotaNow=System.currentTimeMillis();
        for(QuotaPanel.Period p:QuotaPanel.Period.values()){
            QuotaUi.Tile tile=new QuotaUi.Tile(this,p,false);
            quotaTiles[p.ordinal()]=tile;
            if(p==QuotaPanel.Period.WEEKLY){
                View line=new View(this);line.setBackgroundColor(Fluid.dark(this)?0xFF40504A:0xFFE0E8E2);
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,Fluid.dp(this,1));
                lp.topMargin=Fluid.dp(this,13);quota.addView(line,lp);
            }
            Fluid.add(quota,tile.view,12);
            tile.update(store.quota(p),quotaNow);
        }
        Fluid.add(quota,button(!WebQuotaSync.enabled(this)||"LOGIN".equals(WebQuotaSync.state(this))?"Collega account":"Sincronizza ora",true,this::quotaHelp),16);
        Fluid.add(quota,note(WebQuotaSync.label(this,false)+" · Il rinnovo può essere indicativo."),8);
        LinearLayout about=card();
        Fluid.add(about,title("Come funziona il consumo",18),0);
        Fluid.add(about,note("Le chat di testo Instant non consumano la quota condivisa. Modelli avanzati e attività più complesse possono consumarne quantità diverse."),6);
        UsageStore.Limit l=store.latestLimit();
        long now=System.currentTimeMillis();
        if(l!=null){
            LinearLayout limit=card();
            Fluid.add(limit,title("Avviso di limite",20),0);
            Fluid.add(limit,Fluid.text(this,l.active(now)?"Possibile limite rilevato":"Ultimo avviso rilevato",17,Fluid.dark(this)?Fluid.AMBER:0xFF975A10,true),8);
            Fluid.add(limit,note(l.model.label+" · "+java.time.Instant.ofEpochMilli(l.time).atZone(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd MMM, HH:mm",Locale.ITALIAN))),5);
            Fluid.add(limit,title(l.reset==0?"Ripristino non indicato":Fluid.countdown(l.reset,now),19),6);
            Fluid.add(limit,note("Invii osservati di questo tipo oggi all’avviso: "+l.count),4);
            int[] obs=store.observations(l.model);
            if(obs[0]>=2)Fluid.add(limit,note("Osservazioni storiche: "+obs[1]+"–"+obs[2]+" invii giornalieri locali ("+obs[0]+" avvisi). Non rappresentano la quota."),6);
        }
    }
    private void renderActivity(){
        Fluid.add(content,title("Attività",29),0);
        Fluid.add(content,note("Statistiche di questo telefono, non consumo della quota."),3);
        LinearLayout segmented=Fluid.row(this);segmented.setPadding(0,Fluid.dp(this,13),0,0);
        String[] labels={"Oggi","7 giorni","30 giorni"};int[] values={1,7,30};
        for(int i=0;i<values.length;i++){final int value=values[i];addWeighted(segmented,button(labels[i],period==value,()->{period=value;render();}));}
        content.addView(segmented);
        UsageStore.Stats s=store.stats(period);
        LinearLayout primary=card();
        Fluid.add(primary,note("Invii osservati"),0);
        Fluid.add(primary,title(""+s.total(),36),0);
        Fluid.add(primary,note("Numero di richieste rilevate, non crediti o percentuali"),-2);
        LinearLayout grid=Fluid.row(this);
        grid.addView(metric("Instant",""+s.instant),new LinearLayout.LayoutParams(0,-2,1));
        grid.addView(metric("Avanzati",""+s.advanced()),new LinearLayout.LayoutParams(0,-2,1));
        Fluid.add(primary,grid,14);
        LinearLayout grid2=Fluid.row(this);
        grid2.addView(metric("Auto / incerto",""+(s.auto+s.unknown)),new LinearLayout.LayoutParams(0,-2,1));
        grid2.addView(metric("Tempo in app",Fluid.duration(s.millis)),new LinearLayout.LayoutParams(0,-2,1));
        Fluid.add(primary,grid2,12);
        Fluid.add(primary,note("Thinking "+s.thinking+" · Pro "+s.pro+" · Auto "+s.auto+" · Non identificati "+s.unknown),12);
        if(s.manual>0)Fluid.add(primary,note(s.manual+" invii aggiunti manualmente"),4);
        LinearLayout history=card();
        Fluid.add(history,title("Ultimi giorni",20),0);
        int n=period==30?14:7,max=1;
        for(int i=0;i<n;i++)max=Math.max(max,store.day(i).total());
        for(int i=n-1;i>=0;i--){
            UsageStore.Stats day=store.day(i);
            LinearLayout row=Fluid.row(this);
            String date=LocalDate.now().minusDays(i).format(DateTimeFormatter.ofPattern("dd/MM"));
            TextView dateLabel=note(i==0?"Oggi":date);row.addView(dateLabel,new LinearLayout.LayoutParams(Fluid.dp(this,56),-2));
            LinearLayout track=Fluid.row(this);track.setBackground(Fluid.rounded(this,Fluid.dark(this)?0xFF30423A:0xFFE2ECE5,5));
            if(day.total()>0){
                View bar=new View(this);bar.setBackground(Fluid.rounded(this,Fluid.accent(this),5));track.addView(bar,new LinearLayout.LayoutParams(0,Fluid.dp(this,12),day.total()));
                if(max>day.total())track.addView(new View(this),new LinearLayout.LayoutParams(0,Fluid.dp(this,12),max-day.total()));
            }
            row.addView(track,new LinearLayout.LayoutParams(0,Fluid.dp(this,12),1));
            TextView count=title(""+day.total(),14);count.setGravity(Gravity.RIGHT);row.addView(count,new LinearLayout.LayoutParams(Fluid.dp(this,42),-2));
            Fluid.add(history,row,10);
        }
        LinearLayout correction=card();
        Fluid.add(correction,title("Correggi il conteggio",18),0);
        Fluid.add(correction,note("Se Android non rileva un invio, o lo conta per errore, puoi correggere i dati di oggi."),5);
        LinearLayout controls=Fluid.row(this);
        addWeighted(controls,button("+ Aggiungi",false,this::addManual));
        addWeighted(controls,button("− Ultimo",false,()->new AlertDialog.Builder(this).setTitle("Rimuovere l’ultimo invio di oggi?").setNegativeButton("Annulla",null).setPositiveButton("Rimuovi",(d,w)->{store.removeLastToday();render();}).show()));
        Fluid.add(correction,controls,12);
    }
    private LinearLayout metric(String label,String value){
        LinearLayout l=Fluid.col(this);l.setPadding(0,Fluid.dp(this,3),Fluid.dp(this,7),0);
        l.addView(note(label));Fluid.add(l,title(value,23),2);return l;
    }
    private void quotaHelp(){
        if(!WebQuotaSync.enabled(this)||"LOGIN".equals(WebQuotaSync.state(this))){
            startActivity(new Intent(this,WebQuotaActivity.class));return;
        }
        WebQuotaSync.request(this,true);render();
    }
    private void addManual(){
        Signals.Model[] models=Signals.Model.values();String[] labels=new String[models.length];
        for(int i=0;i<models.length;i++)labels[i]=models[i].label;
        new AlertDialog.Builder(this).setTitle("Modello dell’invio").setItems(labels,(d,w)->{store.add(models[w],"manual");render();}).setNegativeButton("Annulla",null).show();
    }
    private void renderSettings(){
        Fluid.add(content,title("Impostazioni",29),0);
        LinearLayout controls=card();
        Fluid.add(controls,title("Monitoraggio",20),0);
        Fluid.add(controls,note((access()?"Permesso Android concesso":"Permesso Android non concesso")+" · "+Diagnostics.health()),5);
        Fluid.add(controls,button(access()?"Gestisci accessibilità":"Consenti accessibilità",!access(),this::enable),10);
        switchRow(controls,"Monitoraggio automatico","enabled",true);
        switchRow(controls,"Popup dentro ChatGPT","overlay",true);
        switchRow(controls,"Avvisi di quota e rinnovo","notifications",true);
        Fluid.add(controls,note(WebQuotaSync.label(this,false)),8);
        Fluid.add(controls,button("Collega / ricollega account",false,()->startActivity(new Intent(this,WebQuotaActivity.class))),8);
        if(WebQuotaSync.enabled(this))Fluid.add(controls,button("Disconnetti sincronizzazione",false,()->new AlertDialog.Builder(this)
            .setTitle("Disconnettere la sessione web?").setMessage("La sessione WebView locale verrà rimossa. Le chat nell’app ChatGPT non verranno toccate.")
            .setNegativeButton("Annulla",null).setPositiveButton("Disconnetti",(d,w)->{WebQuotaSync.disconnect(this);render();}).show()),8);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            Fluid.add(controls,button("Consenti notifiche",false,()->requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},11)),8);
        Fluid.add(controls,button("Ripristina posizione popup",false,()->{store.prefs.edit().remove("overlay_x").remove("overlay_y").remove("overlay_geometry").remove("overlay_anchor_version").remove("overlay_magnet_x").remove("overlay_magnet_y").putBoolean("overlay_docked",true).apply();Toast.makeText(this,"Posizione ripristinata al prossimo accesso a ChatGPT",Toast.LENGTH_SHORT).show();}),8);
        Fluid.add(controls,button("Apri ChatGPT",true,()->{
            Intent i=getPackageManager().getLaunchIntentForPackage(UsageService.CHAT);
            if(i!=null)startActivity(i);else Toast.makeText(this,"App ChatGPT non installata",Toast.LENGTH_SHORT).show();
        }),8);
        LinearLayout privacy=card();
        Fluid.add(privacy,title("Privacy e precisione",20),0);
        Fluid.add(privacy,note("Il servizio rileva i controlli accessibili, la presenza o lo svuotamento del campo di scrittura e possibili avvisi di ChatGPT. Non conserva il testo digitato. Le altre app vengono considerate soltanto per nascondere il popup. Nessun messaggio, testo degli avvisi, screenshot o credenziale viene salvato. Internet è usato solo per la sincronizzazione web facoltativa, dopo collegamento esplicito. La sessione WebView rimane sul dispositivo; MDO non legge o esporta le credenziali."),8);
        Fluid.add(privacy,note("L’accessibilità può non esporre tutti gli invii e i modelli. Un invio rilevato non equivale necessariamente a una richiesta addebitata. I limiti osservati sono indicativi, e la quota viene letta dalla pagina ufficiale quando la sessione web è collegata, oppure dalla schermata Utilizzo e limiti. L’aggiornamento periodico è sperimentale e Android può ritardarlo."),10);
        Fluid.add(privacy,button("Copia diagnostica",false,()->{
            android.content.ClipboardManager cm=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("MDO Usage diagnostica",Diagnostics.report(access(),store.prefs.getBoolean("enabled",true),store.prefs.getBoolean("overlay",true))));
            Toast.makeText(this,"Diagnostica copiata · nessun testo delle chat",Toast.LENGTH_LONG).show();
        }),10);
        Fluid.add(privacy,button("Cancella storico",false,()->new AlertDialog.Builder(this).setTitle("Cancellare tutto lo storico locale?").setMessage("L’operazione è irreversibile. Le impostazioni rimarranno invariate.").setNegativeButton("Annulla",null).setPositiveButton("Cancella",(d,w)->{store.clear();render();}).show()),12);
        Fluid.add(content,note("MDO Fluid · Android · Nessun abbonamento"),16);
    }
    private void switchRow(LinearLayout card,String label,String key,boolean def){
        Switch sw=new Switch(this);sw.setText(label);sw.setTextColor(Fluid.ink(this));sw.setTextSize(15);
        sw.setMinHeight(Fluid.dp(this,48));sw.setChecked(store.prefs.getBoolean(key,def));
        sw.setOnCheckedChangeListener((v,on)->{store.prefs.edit().putBoolean(key,on).apply();lastHealth=healthKey();});
        Fluid.add(card,sw,8);
    }
    private void enable(){
        if(access()){
            store.prefs.edit().putBoolean("enabled",true).apply();
            if(!Diagnostics.live()){
                new AlertDialog.Builder(this).setTitle("Riattiva MDO Usage")
                    .setMessage("Apri Accessibilità, disattiva MDO Usage e riattivalo. Non serve disinstallare l’app. Lo storico resta salvato.")
                    .setNegativeButton("Annulla",null).setPositiveButton("Apri accessibilità",(d,w)->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))).show();return;
            }
            if(!settings){render();return;}
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));return;
        }
        new AlertDialog.Builder(this).setTitle("Consenti il monitoraggio locale")
            .setMessage("Android chiederà il servizio di accessibilità MDO Usage. Serve per individuare i controlli di ChatGPT e mostrare il contatore sopra l'app. Non inviamo dati, non salviamo messaggi e non eseguiamo azioni a tuo nome. Puoi disattivarlo in ogni momento dalle impostazioni.")
            .setNegativeButton("Non ora",null).setPositiveButton("Apri accessibilità",(d,w)->{
                store.prefs.edit().putBoolean("enabled",true).apply();
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }).show();
    }
}
