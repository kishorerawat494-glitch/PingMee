import type {ReactNode} from 'react';
const icons: Record<string, ReactNode> = {
 mic:<><rect x="9" y="2" width="6" height="13" rx="3"/><path d="M5 10v2a7 7 0 0 0 14 0v-2M12 19v3m-3 0h6"/></>,
 calendar:<><rect x="3" y="5" width="18" height="16" rx="3"/><path d="M8 3v4m8-4v4M3 10h18m-13 5h1m6 0h1m-8 3h1"/></>,
 bell:<><path d="M18 9a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9M10 21a2 2 0 0 0 4 0"/></>,
 people:<><circle cx="9" cy="8" r="3"/><path d="M3 20v-2a6 6 0 0 1 12 0v2m1-14a3 3 0 0 1 0 6m1 3a5 5 0 0 1 4 5"/></>,
 arrow:<path d="M4 12h15m-6-6 6 6-6 6"/>,
 home:<><path d="m3 11 9-8 9 8v9H3z"/><path d="M9 20v-6h6v6"/></>,
 task:<><rect x="4" y="3" width="16" height="18" rx="3"/><path d="m8 12 3 3 5-6"/></>,
 star:<path d="m12 2 3 6 7 1-5 5 1 7-6-3-6 3 1-7-5-5 7-1z"/>,
 play:<path d="m8 5 12 7-12 7z"/>, pause:<path d="M9 5v14m6-14v14"/>,
 replay:<path d="M4 10a8 8 0 1 1 1 8m-1-8V4m0 6h6"/>,
};
export type IconName='mic'|'calendar'|'bell'|'people'|'arrow'|'home'|'task'|'star'|'play'|'pause'|'replay';
export function Icon({name,size=24}:{name:IconName;size?:number}){return <svg aria-hidden="true" width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.65" strokeLinecap="round" strokeLinejoin="round">{icons[name]}</svg>}
