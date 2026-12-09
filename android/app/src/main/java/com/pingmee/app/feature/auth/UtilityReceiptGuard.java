package com.pingmee.app.feature.auth;
import java.util.Set;
import java.util.UUID;
/** Strict receipt identity, no truthy/coerced ACKs. Used by AuthGateway before durable dequeue. */
public final class UtilityReceiptGuard {
 private UtilityReceiptGuard(){}
 private static boolean uuid(String s){try{return s!=null&&UUID.fromString(s).toString().equals(s);}catch(IllegalArgumentException e){return false;}}
 public static boolean matches(String owner,String id,String op,String mutation,Object ok,Object version,Object actualOwner,Object actualId,Object actualOp,Object actualMutation){
  return uuid(owner)&&uuid(id)&&uuid(mutation)&&op!=null&&Set.of("insert_expense","edit_expense","delete_expense","insert_note","edit_note","delete_note").contains(op)
   &&Boolean.TRUE.equals(ok)&&Integer.valueOf(3).equals(version)&&owner.equals(actualOwner)&&id.equals(actualId)&&op.equals(actualOp)&&mutation.equals(actualMutation);
 }
}
