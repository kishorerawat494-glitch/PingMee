package com.pingmee.app.feature.reminder.backup;

import java.util.UUID;

/** Local account identity must be a canonical UUID and must match the reminder scope. */
final class PersonalSyncEligibility {
    private PersonalSyncEligibility() {}
    static boolean sameAccount(String owner,String storageOwner){
        if(owner==null||!owner.equals(storageOwner))return false;
        try{return UUID.fromString(owner).toString().equals(owner);}
        catch(IllegalArgumentException invalid){return false;}
    }
}
