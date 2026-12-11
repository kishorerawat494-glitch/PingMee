package com.pingmee.app.feature.auth;

import java.util.UUID;

final class DepartureCleanupPolicy {
    private DepartureCleanupPolicy(){}
    static String generation(long now){return now+":"+UUID.randomUUID();}
    static long boundary(String generation){return Long.parseLong(generation.substring(0,generation.indexOf(':')));}
    static boolean mayAcknowledge(String captured,String current){return !captured.isEmpty()&&captured.equals(current);}
    static boolean transientPhoto(String name,long modified,long boundary){
        return name.startsWith("profile-photo-")&&name.endsWith(".tmp")&&modified<=boundary;
    }
}
