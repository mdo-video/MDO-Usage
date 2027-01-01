package it.mdovideo.usage;

/** Pure scheduling policy: a detected send is only a wake-up signal, never a quota estimate. */
final class DynamicSyncPolicy {
    static final long PERIODIC=5*60_000L, MIN_DYNAMIC=30_000L, RETRY=2*60_000L;
    static final long AFTER_RESPONSE=8_000L, NO_RESPONSE_SIGNAL=25_000L, STOP_STABLE=1_500L;
    static boolean consumesMaybe(Signals.Model model){return model!=Signals.Model.INSTANT;}
    static boolean pendingReady(long now,long sent,long ready,boolean responding){
        return sent>0&&ready>0&&now>=ready&&!responding;
    }
    static boolean due(long now,long lastAttempt,long sent,long ready,boolean responding,boolean error,boolean force){
        long elapsed=lastAttempt<=0||lastAttempt>now?Long.MAX_VALUE:now-lastAttempt;
        if(force)return elapsed>=10_000L;
        if(error&&elapsed<RETRY)return false;
        return elapsed>=PERIODIC || (elapsed>=MIN_DYNAMIC&&pendingReady(now,sent,ready,responding));
    }
    // A reply sent during a web fetch must remain pending for a subsequent reading.
    static boolean acknowledge(long captured,long current,long ready,long started,boolean responding){
        return captured>0&&captured==current&&pendingReady(started,captured,ready,responding);
    }
}
