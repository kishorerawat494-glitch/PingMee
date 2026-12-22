import {homeProof} from '../content/media';
import {PhonePreview} from './Phone';
import {Copy} from '../i18n/markup';

export function Showcase(){
 const proof=homeProof();
 const fallback=<div className="home-phone-fallback"><PhonePreview localized quote={<Copy id="phoneQuote"/>} title={<Copy id="invoice"/>} time={<Copy id="tomorrowInvoice"/>} second={{title:<Copy id="wifi"/>,time:<Copy id="tomorrowWifi"/>}}/></div>;
 if(!proof)return fallback;
 return <div className="home-proof-slot" data-proof-slot>
  <div className={'home-proof-device'+(proof.kind==='video'&&proof.orientation==='landscape'?' is-landscape':'')} data-proof-media>
   {proof.kind==='image'?<img src={proof.src} alt={proof.alt} width={proof.width} height={proof.height} decoding="async"/>:
    <video src={proof.src} poster={proof.poster} aria-label={proof.label} controls muted loop playsInline preload="metadata" data-proof-video/>}
  </div>
  <div data-proof-fallback hidden>{fallback}</div>
 </div>
}
