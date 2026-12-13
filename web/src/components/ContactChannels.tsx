import {Icon} from '../assets/icons';
import {site} from '../content/site';

const channels = [
 {heading:'App support', detail:'Get help with a reminder, account or Family invitation.', email:site.contact.support, subject:'PingMee support'},
 {heading:'Business & partnerships', detail:'Write about partnerships, integrations or media enquiries.', email:site.contact.business, subject:'PingMee business enquiry'},
 {heading:'General enquiries', detail:'Ask about PingMee, launch availability or a topic not covered by support.', email:site.contact.enquiry, subject:'PingMee general enquiry'},
];
export function ContactChannels(){
 return <section className="contact-channels" aria-labelledby="contact-channels">
  <h2 id="contact-channels">Choose where to write</h2>
  <div className="contact-channels-grid">{channels.map(({heading,detail,email,subject})=><article className="contact-channel" key={email}>
   <h3>{heading}</h3><p>{detail}</p><a href={'mailto:'+email+'?subject='+encodeURIComponent(subject)}><span>{email}</span><Icon name="arrow" size={16}/></a>
  </article>)}</div>
 </section>;
}
