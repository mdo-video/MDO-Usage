package it.mdovideo.usage;
final class DynamicSyncPolicyTest {
    private static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    public static void main(String[] args){
        long sent=100_000,ready=sent+DynamicSyncPolicy.AFTER_RESPONSE,last=sent-50_000;
        check(!DynamicSyncPolicy.due(sent+2_000,last,sent,ready,false,false,false),"wait for server");
        check(DynamicSyncPolicy.due(ready,last,sent,ready,false,false,false),"send triggers before periodic");
        check(DynamicSyncPolicy.due(ready,last,sent,ready,true,false,false),"check during response");
        check(!DynamicSyncPolicy.due(sent+2_000,last,sent,ready,true,false,false),"allow server time");
        check(!DynamicSyncPolicy.due(sent+9_000,sent,sent,ready,true,false,false),"live throttle");
        check(DynamicSyncPolicy.due(sent+10_000,sent,sent,ready,true,false,false),"live refresh every 10 seconds");
        check(!DynamicSyncPolicy.due(sent+10_000,sent,sent,ready,true,true,false),"live error backoff");
        check(DynamicSyncPolicy.observedDrop(16,0,500_000,500_000,60_000,100_000,13)==3,"three percentage points");
        check(DynamicSyncPolicy.observedDrop(13,3,500_000,500_000,60_000,120_000,13)==3,"retain unchanged reading");
        check(DynamicSyncPolicy.observedDrop(13,3,500_000,500_000,60_000,120_000,14)==0,"increase clears drop");
        check(DynamicSyncPolicy.observedDrop(13,3,100_000,800_000,60_000,100_001,12)==0,"renewal clears drop");
        check(DynamicSyncPolicy.observedDrop(-1,0,0,500_000,60_000,100_000,13)==0,"no earlier reading");
        check(DynamicSyncPolicy.observedDrop(13,3,500_000,900_000,60_000,100_000,12)==0,"changed renewal window");
        check(!DynamicSyncPolicy.due(ready,sent,sent,ready,false,false,false),"throttle rapid messages");
        check(DynamicSyncPolicy.due(sent+10_000,sent,sent,ready,false,false,false),"queued send eventually refreshes");
        check(!DynamicSyncPolicy.due(sent+30_000,sent,sent,ready,false,true,false),"error backoff");
        check(DynamicSyncPolicy.due(sent+120_000,sent,sent,ready,false,true,false),"retry after backoff");
        check(DynamicSyncPolicy.due(sent+300_000,sent,0,0,false,false,false),"periodic remote usage fallback");
        check(DynamicSyncPolicy.due(sent+10_000,sent,sent,ready,false,true,true),"manual retry");
        check(DynamicSyncPolicy.acknowledge(sent,sent,ready,ready,false),"clear only covered send");
        check(!DynamicSyncPolicy.acknowledge(sent,sent+1,ready,ready,false),"new send stays queued");
        check(!DynamicSyncPolicy.acknowledge(sent,sent,ready,ready-1,false),"early fetch cannot clear event");
        check(!DynamicSyncPolicy.acknowledge(sent,sent,ready,ready,true),"response still running");
        check(!DynamicSyncPolicy.consumesMaybe(Signals.Model.INSTANT),"identified Instant does not trigger");
        check(DynamicSyncPolicy.consumesMaybe(Signals.Model.UNKNOWN),"unknown send triggers");
        System.out.println("DynamicSyncPolicyTest: OK");
    }
}
