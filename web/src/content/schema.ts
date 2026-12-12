import type { IconName } from '../assets/icons';
export type Link = readonly [string,string];
export type Section={title:string; paragraphs?:string[]; bullets?:string[]; steps?:string[]; links?:Link[]};
export type Page = {
 slug: string; eyebrow: string; title: string; description: string; summary?: string;
 intro?: string; sections?: Section[]; checks?:Link[]; questions?:Section[];
 note?:string; date?:string; contents?:boolean; highlights?:string[]; example?:{label:string;headline:string;detail:string}; actions?:Link[]; type?:'features'|'demo'|'faq'|'plans';
};
export type Feature = {icon:IconName; title:string; description:string; link:Link};
