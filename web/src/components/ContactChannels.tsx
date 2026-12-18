import {Icon} from '../assets/icons';
import {websiteForms} from '../content/site-forms';
import {site} from '../content/site';

const channels = [
 {heading:'App support', detail:'Get help with a reminder, account or Family invitation.', email:site.contact.support, subject:'PingMee support'},
 {heading:'Business & partnerships', detail:'Write about partnerships, integrations or media enquiries.', email:site.contact.business, subject:'PingMee business enquiry'},
 {heading:'General enquiries', detail:'Ask about PingMee, launch availability or anything else.', email:site.contact.enquiry, subject:'PingMee general enquiry'},
] as const;
const topics = [
 ['support','App support / Bug report'],
 ['waitlist','Launch updates / Waitlist'],
 ['business','Business or Partnership'],
 ['privacy','Account & Privacy'],
 ['general','General enquiry'],
] as const;

export function ContactChannels(){
 const {officer,designation,email,acknowledgement,resolution,location}=site.grievance;
 return <div className="contact-layout">
  <section className="contact-form-card" aria-labelledby="contact-form-title">
   <h2 id="contact-form-title">Send a message</h2>
   <p className="contact-form-intro">Tell us how we can help. All fields are required.</p>
   <form action={websiteForms.endpoint+'?kind=contact'} data-form-key={websiteForms.anonKey} method="post" data-pingmee-contact aria-describedby="contact-privacy">
    <div className="contact-field"><label htmlFor="contact-name">Name</label><input id="contact-name" name="name" autoComplete="name" maxLength={120} required/></div>
    <div className="contact-field"><label htmlFor="contact-email">Email address</label><input id="contact-email" name="email" type="email" autoComplete="email" maxLength={254} required/></div>
    <div className="contact-field"><label htmlFor="contact-topic">Topic</label><select id="contact-topic" name="topic" required defaultValue=""><option value="" disabled>Choose a topic</option>{topics.map(([value,label])=><option key={value} value={value}>{label}</option>)}</select></div>
    <div className="contact-field"><label htmlFor="contact-message">Message</label><textarea id="contact-message" name="message" rows={6} maxLength={3000} required/></div>
    <div className="contact-trap" aria-hidden="true"><label htmlFor="contact-website">Leave this field empty</label><input id="contact-website" name="website" tabIndex={-1} autoComplete="off"/></div>
    <button className="button" type="submit" disabled>Send message</button>
    <p className="fine" id="contact-privacy">Please don't share passwords, OTPs, or sensitive personal reminder details.</p>
    <p className="fine contact-result" data-contact-status role="status" aria-live="polite" aria-atomic="true"></p>
    <p className="fine contact-result" data-contact-error role="alert" aria-atomic="true"></p>
   </form>
   <noscript><p className="fine">This form requires JavaScript. You can still write to <a href={'mailto:'+site.contact.support}>{site.contact.support}</a>.</p></noscript>
   <script defer src="/assets/contact-form.js"/>
  </section>
  <section className="contact-channels" aria-labelledby="contact-channels">
   <h2 id="contact-channels">Write to us directly</h2>
   <div className="contact-channels-grid">{channels.map(({heading,detail,email,subject})=><article className="contact-channel" key={email}>
    <h3>{heading}</h3><p>{detail}</p><a href={'mailto:'+email+'?subject='+encodeURIComponent(subject)}><span>{email}</span><Icon name="arrow" size={16}/></a>
   </article>)}</div>
   <div className="contact-channel contact-grievance">
    <h3>Grievance Officer</h3>
    <p><strong>{officer}</strong>, {designation} ({location}).</p>
    <p>For statutory privacy, content or consumer grievances, write to <a href={'mailto:'+email+'?subject='+encodeURIComponent('Grievance / Privacy Request')}>{email}</a>.</p>
    <p>We acknowledge grievances within <strong>{acknowledgement}</strong> and aim to resolve them within <strong>{resolution}</strong>.</p>
   </div>
  </section>
 </div>;
}
