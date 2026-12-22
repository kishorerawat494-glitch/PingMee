import {createRoot} from 'react-dom/client';
import type {LocaleCode} from '../i18n/types';
import {DEFAULT_LOCALE,LOCALE_EVENT} from '../i18n/registry';
import {PricingView,type AuthState} from '../components/Pricing';
import {fallbackCatalog,type BillingCycle} from './catalog';
import {loadCatalog} from './client';
import type {PublicConfig} from './config';
declare const __PINGMEE_PUBLIC_CONFIG__:PublicConfig|null;
export function mountPricing(host:HTMLElement){
 const root=createRoot(host);
 let catalog=fallbackCatalog,cycle:BillingCycle='monthly',locale:LocaleCode=window.pingmeeLocale?.code??DEFAULT_LOCALE,account:AuthState|undefined;
 const config=__PINGMEE_PUBLIC_CONFIG__;
 const draw=()=>root.render(<PricingView catalog={catalog} locale={locale} cycle={cycle} onCycle={value=>{cycle=value;draw();}} account={account}/>);
 window.addEventListener(LOCALE_EVENT,()=>{locale=window.pingmeeLocale?.code??DEFAULT_LOCALE;draw();});
 draw();
 if(!config)return;
 void loadCatalog(config).then(value=>{catalog=value;draw();});
 if(!config.signIn)return;
 void import('./auth').then(({startWebAuth})=>{
  let state=false;
  const client=startWebAuth(config,()=>locale,signedIn=>{state=signedIn;refresh();});
  const refresh=(pending=false,failed=false)=>{
   account={signedIn:state,pending,failed,toggle(){refresh(true);void client.toggle().then(()=>refresh(),()=>refresh(false,true));}};
   draw();
  };
  refresh();
 },()=>{ /* Optional auth failure must not block catalog browsing. */ });
}
