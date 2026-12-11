package com.pingmee.app.feature.voice;

import android.os.SystemClock;
import com.pingmee.app.feature.auth.AuthGateway;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Foreground, consent-gated by the Activity. Not a live session. */
public final class SpeakTransportWarmup implements AutoCloseable {
    private static final long COOLDOWN_MS=30_000;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private long lastStart=-COOLDOWN_MS;
    private LiveTokenRequest inFlight;
    private boolean closed;

    public synchronized void prepare(AuthGateway auth){
        long now=SystemClock.elapsedRealtime();
        if(closed||inFlight!=null||now-lastStart<COOLDOWN_MS||!GeminiSession.enabled(auth))return;
        lastStart=now;
        var attempt=new LiveTokenRequest();
        inFlight=attempt;
        worker.execute(()->{
            try{GeminiSession.warmTransport(auth,attempt);}
            catch(java.io.IOException|RuntimeException ignored){/* Never block an explicit Speak tap. */}
            finally{synchronized(this){if(inFlight==attempt)inFlight=null;}}
        });
    }

    public synchronized void cancel(){
        if(inFlight!=null)inFlight.cancel();
    }

    @Override public synchronized void close(){
        if(closed)return;
        closed=true;cancel();worker.shutdownNow();
    }
}
