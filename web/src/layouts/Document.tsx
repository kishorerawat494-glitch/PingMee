import type {ReactNode} from 'react';
import {Top} from '../components/Shared';
import {Footer} from '../components/Footer';
import {site} from '../content/site';
import {DEFAULT_LOCALE} from '../i18n/registry';
import {textKey,tr} from '../i18n/markup';
import {metadataFor,shareImage,structuredData} from '../content/seo';

export function Document({title,description,path,children,notFound=false}:{title?:string;description?:string;path:string;children:ReactNode;notFound?:boolean}){
 const meta=notFound?null:metadataFor(path);
 const fullTitle=meta?.title??(title+' | '+site.name);
 const url=site.origin+path;
 const schema=notFound?null:structuredData(path);
 return <html lang={DEFAULT_LOCALE} data-theme="light"><head>
  <meta charSet="utf-8"/><meta name="viewport" content="width=device-width, initial-scale=1"/>
  <meta name="description" content={meta?.description??description}/><meta name="theme-color" content="#f7f6ff"/><title>{fullTitle}</title>
  {notFound ? <meta name="robots" content="noindex"/> : <>
   <link rel="canonical" href={url}/>
   <meta property="og:locale" content="en_US"/><meta property="og:site_name" content={site.name}/><meta property="og:type" content="website"/>
   <meta property="og:title" content={meta?.socialTitle}/><meta property="og:description" content={meta?.socialDescription}/><meta property="og:url" content={url}/>
   <meta property="og:image" content={site.origin+shareImage.path}/><meta property="og:image:type" content="image/jpeg"/>
   <meta property="og:image:width" content={String(shareImage.width)}/><meta property="og:image:height" content={String(shareImage.height)}/>
   <meta property="og:image:alt" content={shareImage.alt}/><meta name="twitter:card" content="summary_large_image"/>
   <meta name="twitter:title" content={meta?.socialTitle}/><meta name="twitter:description" content={meta?.socialDescription}/>
   <meta name="twitter:image" content={site.origin+shareImage.path}/><meta name="twitter:image:alt" content={shareImage.alt}/>
   {schema&&<script type="application/ld+json" dangerouslySetInnerHTML={{__html: JSON.stringify(schema).replace(/</g,'\\u003c')}}/>}
  </>}
  <link rel="icon" href={site.logo} type="image/png" sizes="512x512"/><link rel="preload" as="font" type="font/woff2" href="/fonts/lora-display-regular.woff2" crossOrigin="anonymous"/><link rel="preload" as="font" type="font/ttf" href="/fonts/manrope-400.ttf" crossOrigin="anonymous"/><script src="/assets/theme.js"/><link rel="stylesheet" href="/assets/site.css"/>
 </head><body><a href="#main" className="skip" {...textKey('skip')}>{tr('skip')}</a><Top path={path}/><main id="main" tabIndex={-1}>{children}</main><Footer/><script src="/assets/site-interactions.js" defer/></body></html>;
}

