import type {ReactNode} from 'react';
import {Top} from '../components/Shared';
import {Footer} from '../components/Footer';
import {site} from '../content/site';
import {searchTitle,shareImage,structuredData} from '../content/seo';

// Phase 0 review draft. Per-route social copy can later move into the route registry.
const socialByPath: Record<string,string> = {
  "/": "Say what you need to remember, then check the time before you save.",
  "/features/": "See what each part of PingMee does, from voice input to alerts and Family reminders.",
  "/how-it-works/": "Follow a sample reminder from the first words to the scheduled alert.",
  "/guide/": "Getting started? Set one reminder and check that your phone can alert you.",
  "/family/": "Send someone a reminder without sharing your whole task list.",
  "/offline/": "Find out what your Android phone can still remind you about when it loses its connection.",
  "/speak/": "Say your reminder out loud, then review the action and time before saving.",
  "/reminders/": "Understand the difference between saving a task and scheduling an alert.",
  "/planner/": "Put the things you need to do before an appointment on your plan.",
  "/events/": "Keep important dates and the things you need to do before them in view.",
  "/help/": "Track down why a reminder didn’t ring or why an account won’t sync.",
  "/privacy/": "Read how PingMee handles personal data and where to ask a privacy question.",
  "/terms/": "Read the terms that apply when you use PingMee.",
  "/delete-account/": "Find the steps to request deletion of a PingMee account.",
  "/contact/": "Find the right PingMee email address for support or a business enquiry.",
  "/faq/": "Get quick answers about reminders, sharing and your account.",
  "/about/": "Why PingMee starts with a simple idea: remember the task, not another screen.",
  "/plans/": "See what is currently offered and what is only being considered for Plus.",
  "/developer/": "Find out who develops PingMee and where to send an app enquiry.",
  "/speak/multiple-voice-reminders/": "Say two things you need to do, then check the time for each one.",
  "/reminders/lock-screen-alerts/": "Check whether a missing alert was scheduled, shown or played.",
  "/planner/plan-around-an-appointment/": "Set reminders to get ready and leave on time without moving your appointment.",
  "/events/yearly-birthday-reminders/": "Set a birthday reminder to repeat each year and keep one-off prep separate.",
  "/family/delivery-status/": "See what a Family delivery status tells you, and what it doesn’t.",
  "/offline/test-offline-reminders/": "Try a scheduled reminder on the same phone with and without internet."
};

export function Document({title,description,path,children,script=false,notFound=false,socialDescription}:{title:string;description:string;path:string;children:ReactNode;script?:boolean;notFound?:boolean;socialDescription?:string}){
 const fullTitle=searchTitle(path,title);
 const url=site.origin+path;
 const preview=socialDescription ?? socialByPath[path];
 if (!notFound && (!preview?.trim() || preview.trim()===description.trim())) throw new Error('Add distinct social copy for '+path);
 const existingSchema=notFound?null:structuredData(path);
 // Do not claim an incorporated company, store offer or reviews before verification.
 const schema=path==='/'&&!notFound?{
  '@context':'https://schema.org',
  '@graph':[
   {'@type':'Person','@id':site.origin+'/developer/#publisher',name:site.developer,url:site.origin+'/developer/'},
   {'@type':'WebSite','@id':site.origin+'/#website',name:site.name,url, publisher:{'@id':site.origin+'/developer/#publisher'}}
  ]
 }:existingSchema;
 return <html lang="en"><head>
  <meta charSet="utf-8"/><meta name="viewport" content="width=device-width, initial-scale=1"/>
  <meta name="description" content={description}/><meta name="theme-color" content="#f7f6ff"/><title>{fullTitle}</title>
  {notFound ? <meta name="robots" content="noindex"/> : <>
   <link rel="canonical" href={url}/>
   <meta property="og:site_name" content={site.name}/><meta property="og:type" content="website"/>
   <meta property="og:title" content={fullTitle}/><meta property="og:description" content={preview}/><meta property="og:url" content={url}/>
   <meta property="og:image" content={site.origin+shareImage.path}/><meta property="og:image:type" content="image/jpeg"/>
   <meta property="og:image:width" content={String(shareImage.width)}/><meta property="og:image:height" content={String(shareImage.height)}/>
   <meta property="og:image:alt" content={shareImage.alt}/><meta name="twitter:card" content="summary_large_image"/>
   <meta name="twitter:title" content={fullTitle}/><meta name="twitter:description" content={preview}/>
   <meta name="twitter:image" content={site.origin+shareImage.path}/><meta name="twitter:image:alt" content={shareImage.alt}/>
   {schema&&<script type="application/ld+json" dangerouslySetInnerHTML={{__html: JSON.stringify(schema).replace(/</g,'\\u003c')}}/>}
  </>}
  <link rel="icon" href={site.logo} type="image/png"/><script src="/assets/theme.js"/><link rel="stylesheet" href="/assets/site.css"/>
  {script&&<script type="module" src="/assets/walkthrough.js"/>}
 </head><body><a href="#main" className="skip">Skip to content</a><Top path={path}/><main id="main" tabIndex={-1}>{children}</main><Footer/></body></html>;
}

