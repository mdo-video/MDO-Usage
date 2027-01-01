package it.mdovideo.usage;

import android.content.Context;
import android.net.Uri;
import android.webkit.*;
import org.json.*;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.*;

final class WebQuotaReader {
    static final String URL="https://chatgpt.com/settings/usage";
    static final String LEGACY="https://chatgpt.com/codex/settings/usage";
    interface Result { void accept(List<QuotaPanel.Reading> readings); }
    static boolean usageUrl(String url){
        if(url==null)return false;
        Uri u=Uri.parse(url);
        return "https".equals(u.getScheme())&&"chatgpt.com".equals(u.getHost())&&u.getUserInfo()==null
                &&(u.getPort()==-1||u.getPort()==443)
                &&("/settings/usage".equals(u.getPath())||"/codex/settings/usage".equals(u.getPath()));
    }
    static boolean loginUrl(String url){
        if(url==null)return false;
        Uri u=Uri.parse(url);
        if(!"https".equals(u.getScheme())||u.getUserInfo()!=null||(u.getPort()!=-1&&u.getPort()!=443))return false;
        return Arrays.asList("chatgpt.com","auth.openai.com","auth0.openai.com","accounts.google.com","appleid.apple.com","login.microsoftonline.com","login.live.com").contains(u.getHost());
    }
    static WebView create(Context c){
        WebView w=new WebView(c);
        WebSettings s=w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setGeolocationEnabled(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setSupportMultipleWindows(false);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(w,false);
        return w;
    }
    static void read(WebView w,Result cb){
        if(!usageUrl(w.getUrl())){cb.accept(Collections.emptyList());return;}
        try(java.io.InputStream in=w.getContext().getAssets().open("quota_reader.js")){
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
            byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
            String script="(function(){"+out.toString("UTF-8")+"\nreturn readQuotaDashboard(document);})()";
            w.evaluateJavascript(script,raw->{
                List<QuotaPanel.Reading> readings=new ArrayList<>();
                if(!usageUrl(w.getUrl())){cb.accept(readings);return;}
                try{
                    JSONArray a=new JSONArray(raw);
                    if(a.length()>2){cb.accept(readings);return;}
                    long now=System.currentTimeMillis();
                    Set<QuotaPanel.Period> seen=new HashSet<>();
                    for(int i=0;i<a.length();i++){
                        JSONObject r=a.getJSONObject(i);
                        QuotaPanel.Period p=QuotaPanel.Period.valueOf(r.getString("period"));
                        int left=r.getInt("left");
                        if(left<0||left>100||!seen.add(p))throw new JSONException("Invalid quota");
                        String reset=Signals.normalized(r.optString("reset",""));
                        if(reset.length()>110)reset="";
                        long when=QuotaPanel.readReset(reset,p,now,ZoneId.systemDefault());
                        readings.add(new QuotaPanel.Reading(p,left,when,when>0?QuotaPanel.resetPrecision(reset):0));
                    }
                }catch(Exception e){readings.clear();}
                cb.accept(readings);
            });
        }catch(Exception e){cb.accept(Collections.emptyList());}
    }
    static boolean complete(List<QuotaPanel.Reading> r){
        return r.size()==2&&r.get(0).period!=r.get(1).period;
    }
    static void save(Context c,List<QuotaPanel.Reading> readings){
        long now=System.currentTimeMillis();
        UsageStore s=UsageStore.get(c);
        for(QuotaPanel.Reading r:readings)s.saveQuota(r,now);
    }
}
