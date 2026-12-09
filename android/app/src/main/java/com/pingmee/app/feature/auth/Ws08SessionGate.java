package com.pingmee.app.feature.auth;
import android.content.Context;
import java.util.function.BooleanSupplier;
/** Serializes a WS08 SQLite transaction with WS03 account binding changes. Never performs network I/O. */
public final class Ws08SessionGate {
    private Ws08SessionGate(){}
    public static boolean run(Context c,String owner,String binding,BooleanSupplier work){
        if(owner==null||owner.isEmpty()||binding==null||binding.isEmpty())return false;
        synchronized(AuthSessionGate.LOCK){
            AuthGateway auth=new AuthGateway(c);
            try{return owner.equals(auth.utilityOwner())&&AuthSessionGate.matches(binding,auth.sessionBinding())&&work.getAsBoolean();}
            finally{auth.close();}
        }
    }
}
