package it.mdovideo.usage;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.time.*;
import java.util.ArrayList;
import java.util.List;

final class UsageStore extends SQLiteOpenHelper {
    private static UsageStore instance;
    final SharedPreferences prefs;
    private long lastPotentialActivity=-1;
    static synchronized UsageStore get(Context c) {
        if (instance == null) instance = new UsageStore(c.getApplicationContext());
        return instance;
    }
    private UsageStore(Context c) {
        super(c,"usage.db",null,1);
        prefs=c.getSharedPreferences("settings",Context.MODE_PRIVATE);
    }
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE requests(id INTEGER PRIMARY KEY AUTOINCREMENT, t INTEGER NOT NULL, model TEXT NOT NULL, method TEXT NOT NULL)");
        db.execSQL("CREATE INDEX requests_t ON requests(t)");
        db.execSQL("CREATE TABLE activity(day TEXT PRIMARY KEY, millis INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE limits(id INTEGER PRIMARY KEY AUTOINCREMENT,t INTEGER NOT NULL,model TEXT NOT NULL,reset INTEGER NOT NULL,daycount INTEGER NOT NULL)");
    }
    @Override public void onUpgrade(SQLiteDatabase db,int a,int b) {}
    static String today() { return LocalDate.now().toString(); }
    static long start(int daysAgo) { return LocalDate.now().minusDays(daysAgo).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(); }
    synchronized void add(Signals.Model model,String method) {
        long now=System.currentTimeMillis();
        getWritableDatabase().execSQL("INSERT INTO requests(t,model,method) VALUES(?,?,?)",
                new Object[]{now,model.name(),method});
        if(model!=Signals.Model.INSTANT)lastPotentialActivity=now;
    }
    synchronized void removeLastToday() {
        getWritableDatabase().execSQL("DELETE FROM requests WHERE id=(SELECT id FROM requests WHERE t>=? ORDER BY id DESC LIMIT 1)",new Object[]{start(0)});
        lastPotentialActivity=-1;
    }
    synchronized void activity(long millis) {
        if (millis<1 || millis>5000) return;
        String date=today();
        SQLiteDatabase db=getWritableDatabase();
        db.execSQL("INSERT OR IGNORE INTO activity(day,millis) VALUES(?,0)",new Object[]{date});
        db.execSQL("UPDATE activity SET millis=millis+? WHERE day=?",new Object[]{millis,date});
    }
    static final class Stats {
        int instant, thinking, pro, auto, unknown, manual;
        long millis;
        int advanced(){return thinking+pro;}
        int total(){return instant+thinking+pro+auto+unknown;}
        int model(Signals.Model m) {
            switch(m){case INSTANT:return instant;case THINKING:return thinking;case PRO:return pro;case AUTO:return auto;default:return unknown;}
        }
    }
    synchronized Stats stats(int days) {
        return statsBetween(start(days-1),start(-1),LocalDate.now().minusDays(days-1).toString(),LocalDate.now().plusDays(1).toString());
    }
    synchronized Stats day(int ago) {
        return statsBetween(start(ago),start(ago-1),LocalDate.now().minusDays(ago).toString(),LocalDate.now().minusDays(ago-1).toString());
    }
    private Stats statsBetween(long from,long to,String first,String end) {
        Stats s=new Stats();
        SQLiteDatabase db=getReadableDatabase();
        try(Cursor c=db.rawQuery("SELECT model,COUNT(*),SUM(CASE WHEN method='manual' THEN 1 ELSE 0 END) FROM requests WHERE t>=? AND t<? GROUP BY model",new String[]{""+from,""+to})) {
            while(c.moveToNext()) {
                int n=c.getInt(1); s.manual+=c.getInt(2);
                switch(c.getString(0)) {
                    case "INSTANT":s.instant=n;break;case "THINKING":s.thinking=n;break;
                    case "PRO":s.pro=n;break;case "AUTO":s.auto=n;break;default:s.unknown+=n;
                }
            }
        }
        try(Cursor c=db.rawQuery("SELECT COALESCE(SUM(millis),0) FROM activity WHERE day>=? AND day<?",new String[]{first,end})) {
            if(c.moveToFirst())s.millis=c.getLong(0);
        }
        return s;
    }
    static final class Limit {
        final long time, reset; final Signals.Model model; final int count;
        Limit(long time,long reset,Signals.Model model,int count){this.time=time;this.reset=reset;this.model=model;this.count=count;}
        boolean active(long now){return reset>now || (reset==0 && now-time<3600_000L);}
    }
    synchronized Limit latestLimit() {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT t,reset,model,daycount FROM limits ORDER BY id DESC LIMIT 1",null)){
            if(c.moveToFirst())return new Limit(c.getLong(0),c.getLong(1),Signals.Model.valueOf(c.getString(2)),c.getInt(3));
        }
        return null;
    }
    synchronized boolean limit(Signals.Model model,long reset) {
        long now=System.currentTimeMillis();
        Limit last=latestLimit();
        if(last!=null && last.model==model && now-last.time<15*60_000L) {
            if(last.reset==0 && reset>now){getWritableDatabase().execSQL("UPDATE limits SET reset=? WHERE id=(SELECT MAX(id) FROM limits)",new Object[]{reset});return true;}
            return false;
        }
        getWritableDatabase().execSQL("INSERT INTO limits(t,model,reset,daycount) VALUES(?,?,?,?)",new Object[]{now,model.name(),reset,stats(1).model(model)});
        return true;
    }
    synchronized int[] observations(Signals.Model m) {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT COUNT(*),MIN(daycount),MAX(daycount) FROM limits WHERE model=? AND daycount>0",new String[]{m.name()})) {
            if(c.moveToFirst())return new int[]{c.getInt(0),c.getInt(1),c.getInt(2)};
        }
        return new int[]{0,0,0};
    }
    static final class Quota {
        final QuotaPanel.Period period; final int left,drop; final long reset,seen,precision;
        final boolean afterActivity;
        Quota(QuotaPanel.Period p,int left,long reset,long seen,long precision,boolean afterActivity,int drop){period=p;this.left=left;this.drop=drop;this.reset=reset;this.seen=seen;this.precision=precision;this.afterActivity=afterActivity;}
        boolean expired(long now){return reset>0&&reset<=now;}
        boolean hasPercent(long now){return left>=0&&!expired(now);}
    }
    private long lastPotentialActivity(){
        if(lastPotentialActivity<0){
            try(Cursor c=getReadableDatabase().rawQuery("SELECT COALESCE(MAX(t),0) FROM requests WHERE model!='INSTANT'",null)){
                lastPotentialActivity=c.moveToFirst()?c.getLong(0):0;
            }
        }
        return lastPotentialActivity;
    }
    private String quotaPrefix(QuotaPanel.Period p){return "quota_"+p.name()+"_";}
    synchronized Quota quota(QuotaPanel.Period p){
        String k=quotaPrefix(p);
        long seen=prefs.getLong(k+"seen",0);
        if(seen==0)return null;
        return new Quota(p,prefs.getInt(k+"left",-1),prefs.getLong(k+"reset",0),seen,prefs.getLong(k+"precision",0),lastPotentialActivity()>seen,prefs.getInt(k+"drop",0));
    }
    synchronized void saveQuota(QuotaPanel.Reading r,long now){
        String k=quotaPrefix(r.period);
        Quota prev=quota(r.period);
        // Keep only the values read together. Never pair a refreshed percent with
        // a reset of an older window or fill in a missing percentage.
        if(prev!=null&&!prev.afterActivity&&r.left==prev.left&&r.precision==prev.precision&&((r.reset==0&&prev.reset==0)||(r.reset>0&&prev.reset>now&&Math.abs(r.reset-prev.reset)<Math.max(90_000,r.precision)))&&now-prev.seen<30_000)return;
        long reset=r.reset;
        if(prev!=null&&r.precision==prev.precision&&reset>0&&prev.reset>now&&Math.abs(reset-prev.reset)<Math.max(90_000,r.precision))reset=prev.reset;
        int drop=prev==null?0:DynamicSyncPolicy.observedDrop(prev.left,prev.drop,prev.reset,reset,Math.max(prev.precision,r.precision),now,r.left);
        prefs.edit().putInt(k+"drop",drop).putInt(k+"left",r.left).putLong(k+"reset",reset).putLong(k+"seen",now).putLong(k+"precision",r.precision).apply();
    }
    synchronized void clearQuota(){
        SharedPreferences.Editor e=prefs.edit();
        for(QuotaPanel.Period p:QuotaPanel.Period.values()){
            String k=quotaPrefix(p);
            e.remove(k+"left").remove(k+"reset").remove(k+"seen").remove(k+"precision").remove(k+"drop");
        }
        e.apply();
    }
    synchronized void clear() {
        clearQuota();lastPotentialActivity=-1;
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{db.delete("requests",null,null);db.delete("activity",null,null);db.delete("limits",null,null);db.setTransactionSuccessful();}
        finally{db.endTransaction();}
    }
}
