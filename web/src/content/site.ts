const supportEmail = 'support@pingmeeapp.in';
type LaunchConfig = { mode:'waitlist'|'play'; label:string; href:string; actionLabel:string };
// Only switch to Play after the public listing opens without signing in.
export const launch:LaunchConfig = {mode:'waitlist',label:'Get Early Access',href:'/#early-access',actionLabel:'Notify me on launch'};
export const brandTitle = 'PingMee - Your Personal Reminder';
export const productSummary = 'Speak or type what you need to remember. Check each reminder’s time, plan ahead and share selected reminders with family using PingMee.';
export const reminderExample = { request:'Remind me to call Alex tomorrow at 6 pm.', task:'Call Alex', when:'Tomorrow · 6:00 PM' } as const;
export const site = {
 name: 'PingMee', origin: 'https://www.pingmeeapp.in', email: supportEmail,
 contact: {support:supportEmail,business:'business@pingmeeapp.in',enquiry:'enquiry@pingmeeapp.in',admin:'admin@pingmeeapp.in'},
 logo: '/logos/pingmee.png',
 signature:'Your Personal Reminder',
 developer:'Kishore Rawat', androidAppId:'com.pingmee.app',
 grievance:{officer:'Kishore Rawat',designation:'Grievance & Data Protection Officer',email:supportEmail,location:'India',acknowledgement:'24 hours',resolution:'15 days'},
 deletionTarget:'We aim to complete deletion within 7 calendar days of confirming account ownership.',
 nav: [['Features','/features/'],['How it works','/how-it-works/'],['Guide','/guide/'],['Help','/help/'],['Pricing','/pricing/']],
 footerGroups: [
  {heading:'Product', links:[['Features','/features/'],['How it works','/how-it-works/'],['Family','/family/'],['Offline alerts','/offline/'],['Pricing','/pricing/']]},
  {heading:'Support', links:[['Help center','/help/'],['Setup guide','/guide/'],['FAQ','/faq/'],['Contact support','/contact/']]},
  {heading:'Company & privacy', links:[['About PingMee','/about/'],['Developer','/developer/'],['Privacy Policy','/privacy/'],['Terms of Use','/terms/'],['Refund Policy','/refund/'],['Delete account','/delete-account/']]},
 ],
 home: { headline:['PingMee', 'Your Personal Reminder'],
     intro:productSummary,
     action:['Find a use for PingMee','#home-use-cases'], secondary:['See how it works','#home-reminder-flow'],
     quote:'“'+reminderExample.request+'”', sampleTitle:reminderExample.task, sampleTime:reminderExample.when,
     example:{heading:'The appointment is at 10:30. Your first reminder is the night before.', detail:'Put your ID and papers by the door on Thursday, then leave at 9:45 on Friday. The Planner keeps those reminders separate from the appointment itself.', times:[['Thu · 8:00 pm','Pack your papers','Put your ID and appointment confirmation by the door.'],['Fri · 9:45 am','Leave home','Allow 45 minutes for the trip and arrival.'],['Fri · 10:30 am','Appointment','Keep the appointment at its original time.']]},
     workflow:[['01','Speak or type','Try “Call Maa tomorrow at 8 pm.” Or add the task without using the mic.'],['02','Check the details','Check the name, date and AM or PM before you save.'],['03','Save it','Check that the alert is scheduled. If Android needs a permission, the app can tell you before you rely on it.']],
     dataUse:{heading:'Why PingMee asks for account or voice access',detail:'Google Sign-In helps verify who owns a PingMee account. Online voice assistance interprets spoken reminders. The website walkthrough works without signing in or using your microphone.'},
     trust:{heading:'Get help without signing in.', detail:'Read the setup guide, troubleshoot an alert, or request account deletion from this website.', note:'Find setup instructions and help for your Android phone.'}
 }
} as const;
