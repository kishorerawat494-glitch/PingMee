import {productVideo} from '../content/media';
import {PhonePreview} from './Phone';
import {HeldPhone} from './HeldPhone';
import {site} from '../content/site';
export function Showcase(){const v=productVideo();const h=site.home;return v?<figure className="product-video"><video controls playsInline preload="none" poster={v.poster} aria-label={v.description}><source src={v.mp4} type="video/mp4"/>{v.captions&&<track kind="captions" src={v.captions} srcLang="en" label="English" default/>}Your browser does not support video.</video><figcaption>{v.description}</figcaption></figure>:<HeldPhone><PhonePreview quote={h.quote} title={h.sampleTitle} time={h.sampleTime}/></HeldPhone>}
