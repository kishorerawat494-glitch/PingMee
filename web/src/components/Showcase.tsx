import {homeProof} from '../content/media';
import {PhonePreview} from './Phone';

export function Showcase(){
 const proof=homeProof();
 const fallback=<div className="home-phone-fallback"><PhonePreview quote="Send the invoice at 10:30 am and pay the Wi-Fi bill at 8 pm tomorrow." title="Send the invoice" time="Tomorrow · 10:30 AM" second={{title:'Pay the Wi-Fi bill',time:'Tomorrow · 8:00 PM'}}/></div>;
 if(!proof)return fallback;
 return <div className="home-proof-slot" data-proof-slot>
  <div className={'home-proof-device'+(proof.kind==='video'&&proof.orientation==='landscape'?' is-landscape':'')} data-proof-media>
   {proof.kind==='image'?<img src={proof.src} alt={proof.alt} width={proof.width} height={proof.height} decoding="async"/>:
    <video src={proof.src} poster={proof.poster} aria-label={proof.label} controls muted loop playsInline preload="metadata" data-proof-video/>}
  </div>
  <div data-proof-fallback hidden>{fallback}</div>
 </div>
}
