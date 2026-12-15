import {productVideo} from '../content/media';
import {PhonePreview} from './Phone';
import {HeldPhone} from './HeldPhone';
export function Showcase(){const v=productVideo();return v?<figure className="product-video"><video controls playsInline preload="none" poster={v.poster} aria-label={v.description}><source src={v.mp4} type="video/mp4"/>{v.captions&&<track kind="captions" src={v.captions} srcLang="en" label="English" default/>}Your browser does not support video.</video><figcaption>{v.description}</figcaption></figure>:<HeldPhone><PhonePreview quote="Send the invoice at 10:30 am and pay the Wi-Fi bill at 8 pm tomorrow." title="Send the invoice" time="Tomorrow · 10:30 AM" second={{title:'Pay the Wi-Fi bill',time:'Tomorrow · 8:00 PM'}}/></HeldPhone>}
