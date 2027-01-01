package it.mdovideo.usage;

import java.util.ArrayDeque;
/** In-memory counters and predefined signal names only. No chat text or snapshots. */
final class Diagnostics {
    private static long scans,editScans,sendScans,stopScans,clicks,candidates,edits,clears,recorded,rootMisses;
    private static boolean lastEdit,lastSend,lastStop;
    private static long allEvents,contentEvents,textEvents,clickEvents,windowEvents;
    private static int maxNodes,maxVisible,maxEditors,maxControls,maxWebViews,maxRootChildren;
    static synchronized void eventType(int type){
        allEvents++;
        switch(type){
            case android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED:contentEvents++;break;
            case android.view.accessibility.AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED:textEvents++;break;
            case android.view.accessibility.AccessibilityEvent.TYPE_VIEW_CLICKED:clickEvents++;break;
            case android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED:windowEvents++;break;
        }
    }
    private static final ArrayDeque<String> trace=new ArrayDeque<>();
    private static void event(String e){
        if(trace.size()>=24)trace.removeFirst();
        trace.addLast(e);
    }
    static synchronized void scan(boolean edit,boolean send,boolean stop,int nodes,int visible,int editors,int controls,int webViews,int rootChildren){
        maxNodes=Math.max(maxNodes,nodes);maxVisible=Math.max(maxVisible,visible);maxEditors=Math.max(maxEditors,editors);
        maxControls=Math.max(maxControls,controls);maxWebViews=Math.max(maxWebViews,webViews);maxRootChildren=Math.max(maxRootChildren,rootChildren);
        scans++;if(edit)editScans++;if(send)sendScans++;if(stop)stopScans++;
        if(edit!=lastEdit||send!=lastSend||stop!=lastStop){
            event("Scansione: campo="+edit+", invia="+send+", stop="+stop);
            lastEdit=edit;lastSend=send;lastStop=stop;
        }
    }
    static synchronized void missing(){rootMisses++;}
    static synchronized void click(boolean candidate,boolean labeled,boolean source){
        clicks++;if(candidate)candidates++;
        event("Tocco: sorgente="+source+", invio="+labeled+", vicino al campo="+candidate);
    }
    static synchronized void edit(boolean clear){
        edits++;if(clear){clears++;event("Campo svuotato");}
    }
    static synchronized void count(String method){recorded++;event("Invio registrato ("+method+")");}
    static synchronized String report(){
        return "MDO Usage "+BuildConfig.VERSION_NAME+" · diagnostica locale\n"
            +"Scansioni ChatGPT: "+scans+"; campo rilevato: "+editScans+"; invia: "+sendScans+"; stop: "+stopScans
            +"\nNodi max: "+maxNodes+"; visibili: "+maxVisible+"; figli radice: "+maxRootChildren+"; editor: "+maxEditors+"; controlli: "+maxControls+"; webview: "+maxWebViews
            +"\nEventi: "+allEvents+"; contenuto: "+contentEvents+"; digitazione: "+textEvents+"; clic: "+clickEvents+"; finestre: "+windowEvents
            +"\nTocchi: "+clicks+"; candidati: "+candidates+"; modifiche campo: "+edits+"; svuotamenti: "+clears
            +"\nInvii confermati: "+recorded+"; scansioni senza finestra: "+rootMisses
            +"\n"+String.join("\n",trace)+"\nNessun testo o contenuto delle chat.";
    }
}
