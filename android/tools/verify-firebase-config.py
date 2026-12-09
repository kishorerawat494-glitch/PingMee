#!/usr/bin/env python3
"""Validate a private client config without printing its contents."""
import json, sys
from pathlib import Path

def valid(data):
    if data.get('project_info',{}).get('project_id')!='pingmee-d2876':return False
    clients=[c for c in data.get('client',[]) if c.get('client_info',{}).get('android_client_info',{}).get('package_name')=='com.pingmee.app']
    return len(clients)==1 and bool(clients[0]['client_info'].get('mobilesdk_app_id')) and any(k.get('current_key') for k in clients[0].get('api_key',[]))
if __name__=='__main__':
    try:
        if not valid(json.loads(Path(sys.argv[1]).read_text())):raise ValueError()
    except Exception:sys.exit('Firebase configuration missing, malformed or mismatched; expected pingmee-d2876 / com.pingmee.app')
    print('PASS Firebase client configuration identity (not backend acceptance)')
