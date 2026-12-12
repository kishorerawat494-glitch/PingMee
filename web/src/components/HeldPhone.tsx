import type {ReactNode} from 'react';

export function HeldPhone({children}:{children:ReactNode}) {
 return <div className="held-phone">
  <svg className="grip-back" viewBox="-29 0 371 556" preserveAspectRatio="none" aria-hidden="true" focusable="false">
   <defs>
    <linearGradient id="grip-skin" x1="0" y1="0" x2="1" y2="1">
     <stop offset="0" stopColor="#f8c9a8"/><stop offset=".53" stopColor="#dd997c"/><stop offset="1" stopColor="#a75651"/>
    </linearGradient>
    <linearGradient id="grip-fingers" x1="0" y1="0" x2="1" y2="1">
     <stop offset="0" stopColor="#f6c3a5"/><stop offset="1" stopColor="#b96e5e"/>
    </linearGradient>
    <linearGradient id="grip-sleeve" x1="0" y1="0" x2="1" y2="1">
     <stop offset="0" stopColor="#51408c"/><stop offset="1" stopColor="#261946"/>
    </linearGradient>
   </defs>
   <path d="M253 248c36 1 60 29 67 66 6 31 12 61 13 98 1 33-8 60-10 91l11 31-69 10-13-44c-14-30-43-46-50-78-8-36-11-84 2-125 7-22 24-43 49-49Z" fill="url(#grip-skin)" stroke="#a85e58" strokeWidth="1.5"/>
   <path d="M262 494c19 8 39 8 62 1l14 43c2 7-3 13-10 14l-58 4c-6 0-11-4-13-10l-10-40c-1-7 7-13 15-12Z" fill="url(#grip-sleeve)"/>
   <path d="M256 507c23 4 46 3 70-5" fill="none" stroke="#8168ba" strokeWidth="2" strokeLinecap="round" opacity=".65"/>
   <path d="M14 246c-31-5-42 2-41 17 0 11 11 19 25 19l25 1 3-26Zm2 47c-24-8-39-2-39 12 0 11 10 20 25 20l26 3 1-25Zm5 48c-23-7-38-1-38 12 0 11 9 18 22 19l25 2 3-24Z" fill="url(#grip-fingers)" stroke="#b57461" strokeWidth="1.5"/>
   <path d="M-22 261c2-8 9-11 21-10m-16 57c4-7 12-9 21-6m-13 49c4-4 9-5 16-3" fill="none" stroke="#ffe8d2" strokeWidth="2.5" strokeLinecap="round" opacity=".57"/>
  </svg>
  {children}
  <svg className="grip-front" viewBox="-29 0 371 556" preserveAspectRatio="none" aria-hidden="true" focusable="false">
   <path d="M321 350c-4-18-15-43-27-61-6-9-14-11-21-8-9 4-10 14-6 22l13 27c4 10 2 17 1 29-2 15 1 34 11 48 9 13 21 19 28 19 13-18 10-48 1-76Z" fill="url(#grip-skin)" stroke="#a85e58" strokeWidth="1.5"/>
   <path d="M270 294c-1-5 3-9 7-10 5-1 9 3 12 9l5 10c1 3-1 6-5 7l-6 1c-3-1-5-4-6-7Z" fill="#f4beaa" stroke="#c48475" strokeWidth="1.1"/>
   <path d="M288 329c5 0 10 2 13 6m-15 26c4 3 8 8 9 14" fill="none" stroke="#af645c" strokeWidth="1.5" opacity=".63" strokeLinecap="round"/>
  </svg>
 </div>;
}
