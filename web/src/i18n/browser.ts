import type {LocaleCode,MessageKey,MessageParams} from './types';
import {DEFAULT_LOCALE,LOCALE_EVENT,LOCALE_STORAGE_KEY,getLocale,message,resolveInitialLocale} from './registry';

export type LocaleBridge = {code:LocaleCode;message:(key:MessageKey,params?:MessageParams)=>string};
declare global { interface Window { pingmeeLocale?:LocaleBridge } }
const selectors=[['data-i18n',null],['data-i18n-title','title'],['data-i18n-aria-label','aria-label'],['data-i18n-placeholder','placeholder']] as const;
export function initLocale(){
 const select=document.querySelector<HTMLSelectElement>('[data-locale-switch]');
 let stored:string|null=null;
 try {stored=localStorage.getItem(LOCALE_STORAGE_KEY);}catch{}
 const apply=(candidate:string|null,save=false)=>{
  const {code,dir,dictionary}=getLocale(candidate);
  const root=document.documentElement;
  root.lang=code;root.dir=dir;
  const translate=(key:MessageKey,params?:MessageParams)=>message(key,params,code);
  window.pingmeeLocale={code,message:translate};
  for(const [data,attribute] of selectors)for(const node of document.querySelectorAll<HTMLElement>('['+data+']')){
   const key=node.getAttribute(data) as MessageKey;
   if(!Object.hasOwn(dictionary,key))continue;
   if(attribute)node.setAttribute(attribute,translate(key));else node.textContent=translate(key);
  }
  for(const node of document.querySelectorAll<HTMLElement>('[data-i18n-grievance]'))node.textContent=translate('grievanceTiming',{acknowledgement:translate('grievanceAcknowledgement'),resolution:translate('grievanceResolution')});
  for(const node of document.querySelectorAll<HTMLElement>('[data-i18n-base]')){if(code!==DEFAULT_LOCALE)node.lang=DEFAULT_LOCALE;else node.removeAttribute('lang');}
  if(select)select.value=code;
  if(save){try{localStorage.setItem(LOCALE_STORAGE_KEY,code);}catch{}}
  window.dispatchEvent(new Event(LOCALE_EVENT));
 };
 apply(resolveInitialLocale(stored));
 if(select){
  select.hidden=false;
  select.addEventListener('change',()=>apply(select.value,true));
 }
 window.addEventListener('storage',event=>{if(event.key===LOCALE_STORAGE_KEY)apply(event.newValue);});
}
