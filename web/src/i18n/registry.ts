import type {LocaleMeta,MessageKey,MessageParams,SiteDictionary} from './types';
import * as en from './locales/en';
import * as hi from './locales/hi';
type Supported = LocaleMeta & { dictionary: SiteDictionary };
const locale = <const M extends LocaleMeta>(meta:M,dictionary:SiteDictionary) => ({...meta,dictionary});
export const SUPPORTED_LOCALES = [
  locale(en.meta,en.messages),
  locale(hi.meta,hi.messages),
] as const satisfies readonly Supported[];
export const DEFAULT_LOCALE = SUPPORTED_LOCALES[0].code;
export const LOCALE_STORAGE_KEY = 'pingmee.locale';
export const LOCALE_EVENT = 'pingmee:locale';
const entries = new Map<string,(typeof SUPPORTED_LOCALES)[number]>(SUPPORTED_LOCALES.map(item=>[item.code.toLowerCase(),item]));
export function getLocale(code?:string|null){
 const normalized=code?.trim().toLowerCase().replaceAll('_','-')??'';
 const language=normalized.split('-')[0];
 return entries.get(normalized)??entries.get(language)??SUPPORTED_LOCALES[0];
}
export function getDictionary(code?:string|null):SiteDictionary {return getLocale(code).dictionary;}
export function resolveInitialLocale(persisted?:string|null) {return getLocale(persisted).code;}
export function message(key:MessageKey,params:MessageParams={},code=DEFAULT_LOCALE as string) {
 return getDictionary(code)[key].replace(/\{([a-zA-Z]+)\}/g,(all,name:string)=>Object.hasOwn(params,name)?String(params[name]):all);
}
