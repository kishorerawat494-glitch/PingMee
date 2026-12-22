import {Icon} from '../assets/icons';
import {site} from '../content/site';
import {Copy, textKey, tr} from '../i18n/markup';
import {message} from '../i18n/registry';

const channels = [
 {heading:'channelSupport', detail:'channelSupportCopy', email:site.contact.support, subject:'PingMee support'},
 {heading:'channelBusiness', detail:'channelBusinessCopy', email:site.contact.business, subject:'PingMee business enquiry'},
 {heading:'channelGeneral', detail:'channelGeneralCopy', email:site.contact.enquiry, subject:'PingMee general enquiry'},
] as const;
const topics = [
 ['support','topicSupport'],
 ['waitlist','topicWaitlist'],
 ['business','topicBusiness'],
 ['privacy','topicPrivacy'],
 ['general','topicGeneral'],
] as const;

export function ContactChannels(){
 const {officer,email}=site.grievance;
 return <div className="contact-layout">
  <section className="contact-form-card" aria-labelledby="contact-form-title">
   <h2 id="contact-form-title" {...textKey('sendMessage')}>{tr('sendMessage')}</h2>
   <p className="contact-form-intro" {...textKey('contactTip')}>{tr('contactTip')}</p>
   <form action="/api/contact" method="post" data-pingmee-contact aria-describedby="contact-privacy">
    <div className="contact-field"><label htmlFor="contact-name" {...textKey('name')}>{tr('name')}</label><input id="contact-name" name="name" autoComplete="name" maxLength={120} required/></div>
    <div className="contact-field"><label htmlFor="contact-email" {...textKey('email')}>{tr('email')}</label><input id="contact-email" name="email" type="email" autoComplete="email" maxLength={254} required/></div>
    <div className="contact-field"><label htmlFor="contact-topic" {...textKey('topic')}>{tr('topic')}</label><select id="contact-topic" name="topic" required defaultValue=""><option value="" disabled {...textKey('chooseTopic')}>{tr('chooseTopic')}</option>{topics.map(([value,label])=><option key={value} value={value} {...textKey(label)}>{tr(label)}</option>)}</select></div>
    <div className="contact-field"><label htmlFor="contact-message" {...textKey('message')}>{tr('message')}</label><textarea id="contact-message" name="message" rows={6} maxLength={3000} required/></div>
    <div className="contact-trap" aria-hidden="true"><label htmlFor="contact-website" {...textKey('blank')}>{tr('blank')}</label><input id="contact-website" name="website" tabIndex={-1} autoComplete="off"/></div>
    <button className="button" type="submit" disabled {...textKey('contactSubmit')}>{tr('contactSubmit')}</button>
    <p className="fine" id="contact-privacy" {...textKey('contactPrivacy')}>{tr('contactPrivacy')}</p>
    <p className="fine contact-result" data-contact-status role="status" aria-live="polite" aria-atomic="true"></p>
    <p className="fine contact-result" data-contact-error role="alert" aria-atomic="true"></p>
   </form>
   <noscript><p className="fine">{tr('contactNoJs')} <a href={'mailto:'+site.contact.support}>{site.contact.support}</a>.</p></noscript>
   <script defer src="/contact-form.js"/>
  </section>
  <section className="contact-channels" aria-labelledby="contact-channels">
   <h2 id="contact-channels" {...textKey('directEmail')}>{tr('directEmail')}</h2>
   <div className="contact-channels-grid">{channels.map(({heading,detail,email,subject})=><article className="contact-channel" key={email}>
    <h3 {...textKey(heading)}>{tr(heading)}</h3><p {...textKey(detail)}>{tr(detail)}</p><a href={'mailto:'+email+'?subject='+encodeURIComponent(subject)}><span>{email}</span><Icon name="arrow" size={16}/></a>
   </article>)}</div>
   <div className="contact-channel contact-grievance">
    <h3 {...textKey('grievance')}>{tr('grievance')}</h3>
    <p><strong>{officer}</strong>, <Copy id="grievanceDesignation"/> (<Copy id="india"/>).</p>
    <p><Copy id="grievanceContact"/> <a href={'mailto:'+email+'?subject='+encodeURIComponent('Grievance / Privacy Request')}>{email}</a>.</p>
    <p><span data-i18n-grievance>{message('grievanceTiming',{acknowledgement:tr('grievanceAcknowledgement'),resolution:tr('grievanceResolution')})}</span></p>
   </div>
  </section>
 </div>;
}
