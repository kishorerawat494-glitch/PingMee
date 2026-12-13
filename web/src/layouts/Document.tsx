import type {ReactNode} from 'react';
import {Top} from '../components/Shared';
import {Footer} from '../components/Footer';
import {site} from '../content/site';
import {metadataFor,shareImage,structuredData} from '../content/seo';

export function Document({title,description,path,children,script=false,notFound=false}:{title?:string;description?:string;path:string;children:ReactNode;script?:boolean;notFound?:boolean}){
 const meta=notFound?null:metadataFor(path);
 const fullTitle=meta?.title??(title+' | '+site.name);
 const url=site.origin+path;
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
  <link rel="icon" href={site.logo} type="image/png"/><script src="/assets/theme.js"/><link rel="stylesheet" href="/assets/site.css"/>
  {script&&<script type="module" src="/assets/walkthrough.js"/>}
 </head><body><a href="#main" className="skip">Skip to content</a><Top path={path}/><main id="main" tabIndex={-1}>{children}</main><Footer/></body></html>;
}

