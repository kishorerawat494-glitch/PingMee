package com.pingmee.app.feature.voice;

import com.pingmee.app.feature.auth.AccountEvent;
import java.io.InterruptedIOException;
import java.net.HttpURLConnection;
import java.net.URI;

public final class LiveHardeningSmoke {
    private static int checked;
    private static void check(boolean ok){if(!ok)throw new AssertionError("Live hardening assertion "+(checked+1));checked++;}
    private static final class Connection extends HttpURLConnection {
        int disconnects;
        Connection() throws Exception {super(URI.create("https://example.invalid").toURL());}
        public void connect(){}
        public void disconnect(){disconnects++;}
        public boolean usingProxy(){return false;}
    }
    public static void main(String[] args)throws Exception {
        check(AccountEvent.SUCCESS.sessionChanged());
        check(AccountEvent.SIGNED_OUT_LOCAL_ONLY.sessionChanged());
        check(!AccountEvent.DELETION_PENDING.sessionChanged());
        check(AccountEvent.CHECK_EMAIL_CODE.awaitingCode(false));
        check(AccountEvent.INVALID_CODE.awaitingCode(true));
        check(!AccountEvent.SIGNED_OUT.awaitingCode(true));
        check(AccountEvent.rejected("verify_signup",400)==AccountEvent.INVALID_CODE);
        check(AccountEvent.rejected("verify_signup",429)==AccountEvent.RATE_LIMITED);
        check(AccountEvent.rejected("signin",503)==AccountEvent.NETWORK);
        check(AccountEvent.rejected("deletion_status",403)==AccountEvent.DELETION_UNKNOWN);

        LiveTokenRequest cancelledBeforeConnect=new LiveTokenRequest();
        cancelledBeforeConnect.cancel();
        try{cancelledBeforeConnect.attach(new Connection());throw new AssertionError("late attach accepted");}
        catch(InterruptedIOException expected){checked++;}
        LiveTokenRequest activeRequest=new LiveTokenRequest();
        Connection c=new Connection();
        activeRequest.attach(c);
        activeRequest.detach(new Connection());
        activeRequest.cancel();activeRequest.cancel();
        check(c.disconnects==1);
        try{activeRequest.check();throw new AssertionError("cancelled request still active");}
        catch(InterruptedIOException expected){checked++;}
        LiveTokenRequest complete=new LiveTokenRequest();
        c=new Connection();complete.attach(c);complete.detach(c);complete.cancel();
        check(c.disconnects==0);
        LiveTokenRequest interrupted=new LiveTokenRequest();
        Thread.currentThread().interrupt();
        try{interrupted.check();throw new AssertionError("interrupted request still active");}
        catch(InterruptedIOException expected){checked++;}
        finally{Thread.interrupted();}
        System.out.println("PASS: "+checked+" typed account and cancellable Live request assertions");
    }
}
