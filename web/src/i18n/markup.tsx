import type {MessageKey} from './types';
import {message} from './registry';
export const tr=(key:MessageKey)=>message(key);
export const textKey=(key:MessageKey)=>({'data-i18n':key});
export const titleKey=(key:MessageKey)=>({title:tr(key),'data-i18n-title':key});
export const ariaKey=(key:MessageKey)=>({'aria-label':tr(key),'data-i18n-aria-label':key});
export const placeholderKey=(key:MessageKey)=>({placeholder:tr(key),'data-i18n-placeholder':key});
export function Copy({id}:{id:MessageKey}){return <span {...textKey(id)}>{tr(id)}</span>;}
