import {createHash} from 'node:crypto';
import {mkdir,cp,readFile,writeFile} from 'node:fs/promises';import {dirname, join} from 'node:path';
import {renderToStaticMarkup} from 'react-dom/server';
import {Document} from '../src/layouts/Document';import {routes} from '../src/pages/routes';import {site} from '../src/content/site';import {Button} from '../src/components/Shared';
const out='dist';
const theme = await readFile('public/assets/theme.js');
const digest=(bytes:Buffer)=>createHash('sha256').update(bytes).digest('hex').slice(0,12);
const themePath = '/assets/theme.'+digest(theme)+'.js';
const interactions=await readFile('public/assets/site-interactions.js');
const interactionsPath='/assets/site-interactions.'+digest(interactions)+'.js';
const contactScript = await readFile('public/contact-form.js');
const contactPath = '/assets/contact-form.'+digest(contactScript)+'.js';
const css = await readFile('src/styles/site.css');
const cssPath = '/assets/site.'+digest(css)+'.css';
const paths=routes.map(r=>r.path);if(new Set(paths).size!==paths.length)throw new Error('duplicate route');
const sitemapPaths=paths.filter(path=>path!=='/developer/');
if(new Set(sitemapPaths).size!==sitemapPaths.length||sitemapPaths.some(path=>!paths.includes(path)))
 throw new Error('Invalid sitemap route');

async function file(name:string,contents:string){await mkdir(dirname(join(out,name)),{recursive:true});await writeFile(join(out,name),contents)}
const markup=(el:React.ReactNode)=>{
 const html=renderToStaticMarkup(el).replace('src="/assets/theme.js"', 'src="'+themePath+'"').replace('src="/assets/site-interactions.js"', 'src="'+interactionsPath+'"').replace('src="/assets/contact-form.js"', 'src="'+contactPath+'"').replace('href="/assets/site.css"', 'href="'+cssPath+'"'),start=html.indexOf('<body>');
 const address=Object.values(site.contact).map(email=>email.replace(/[.*+?^${}()|[\]\\]/g,'\\$&')).join('|');
 const publicMail=new RegExp('<a\\b[^>]*href="mailto:'+ '(?:'+address+')' +'[^"]*"[^>]*>[\\s\\S]*?</a>|'+address,'g');
 // Keep the developer-approved support address readable without Cloudflare’s decoder.
 return '<!doctype html>\n'+html.slice(0,start)+html.slice(start).replace(publicMail, m=>'<!--email_off-->'+m+'<!--/email_off-->')+'\n';
};
await cp('public',out,{recursive:true});
await writeFile(join(out,themePath.slice(1)),theme);
await writeFile(join(out,interactionsPath.slice(1)),interactions);
await writeFile(join(out,contactPath.slice(1)),contactScript);
await writeFile(join(out,'assets/site.css'),css);
await writeFile(join(out,cssPath.slice(1)),css);
for(const route of routes)await file(route.path.slice(1)+'index.html',markup(route.entry));
await file('404.html',markup(<Document title="Page not found" description="This PingMee page could not be found." path="/404.html" notFound><section className="wrap interior"><h1>That page isn’t here.</h1><p>Try the homepage or the support guide.</p><Button link={['Go home','/']}/></section></Document>));
const crawlerDirectives=[
 'User-agent: *',
 'Allow: /',
 '',
 'User-agent: Googlebot',
 'Allow: /',
 '',
 'User-agent: Google-Extended',
 'Allow: /',
 '',
 'User-agent: OAI-SearchBot',
 'Allow: /',
 '',
 'User-agent: Claude-SearchBot',
 'Allow: /',
 '',
 'User-agent: Claude-User',
 'Allow: /',
 '',
 'User-agent: Google-Agent',
 'Allow: /',
 '',
 'User-agent: PerplexityBot',
 'Allow: /',
 '',
 'Sitemap: '+site.origin+'/sitemap.xml',
].join('\n')+'\n';
await file('robots.txt',crawlerDirectives);
await file('sitemap.xml','<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n'+sitemapPaths.map(p=>'<url><loc>'+site.origin+p+'</loc></url>').join('\n')+'\n</urlset>\n');
await file('_redirects',['/index.html / 301', '/offline-alerts /offline/ 301', '/offline-alerts/ /offline/ 301', '/plans /features/ 301', '/plans/ /features/ 301', '/plans.html /features/ 301', '/plans/index.html /features/ 301', '/demo /how-it-works/ 301', '/demo/ /how-it-works/ 301', '/demo.html /how-it-works/ 301', '/demo/index.html /how-it-works/ 301', ...paths.filter(p=>p!=='/').flatMap(p=>[p.slice(0,-1)+' '+p+' 301',p.slice(0,-1)+'.html '+p+' 301'])].join('\n')+'\n');
