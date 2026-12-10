package com.pingmee.app.feature.voice;

import java.io.InterruptedIOException;
import java.net.HttpURLConnection;

/** One cancellable token request. Closing never leaves the registered connection behind. */
final class LiveTokenRequest {
    private boolean cancelled;
    private HttpURLConnection connection;

    synchronized void check() throws InterruptedIOException {
        if(cancelled||Thread.currentThread().isInterrupted())throw new InterruptedIOException("Live request cancelled");
    }
    synchronized void attach(HttpURLConnection next)throws InterruptedIOException {
        check();
        if(connection!=null)throw new IllegalStateException("Live request already attached");
        connection=next;
    }
    synchronized void detach(HttpURLConnection expected){
        if(connection==expected)connection=null;
    }
    void cancel(){
        HttpURLConnection active;
        synchronized(this){cancelled=true;active=connection;connection=null;}
        if(active!=null)active.disconnect();
    }
}
