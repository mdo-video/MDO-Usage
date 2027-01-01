package it.mdovideo.usage;
final class DynamicSyncPolicyTest {
    private static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    public static void main(String[] args){
        long sent=100_000,ready=sent+DynamicSyncPolicy.AFTER_RESPONSE,last=sent-50_000;
        check(!DynamicSyncPolicy.due(sent+3_000,last,sent,ready,false,false,false),"wait for server");
        check(DynamicSyncPolicy.due(ready,last,sent,ready,false,false,false),"send triggers before periodic");
        check(!DynamicSyncPolicy.due(ready,last,sent,ready,true,false,false),"do not trigger during response");
        check(!DynamicSyncPolicy.due(ready,sent,sent,ready,false,false,false),"throttle rapid messages");
        check(DynamicSyncPolicy.due(sent+30_000,sent,sent,ready,false,false,false),"queued send eventually refreshes");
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
