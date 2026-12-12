import type { IconName } from '../assets/icons';
export type Link = readonly [string,string];
export type Page = {
 slug: string; eyebrow: string; title: string; description: string; summary?: string;
 intro?: string; sections?: Array<{title:string; paragraphs?:string[]; steps?:string[]; links?:Link[]}>;
 note?:string; date?:string; contents?:boolean; highlights?:string[]; example?:{label:string;headline:string;detail:string}; actions?:Link[]; type?:'features'|'demo'|'faq';
};
export type Feature = {icon:IconName; title:string; description:string; link:Link};
