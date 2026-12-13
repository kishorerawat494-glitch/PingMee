const supportEmail = 'support@pingmeeapp.in';
export const brandTitle = 'PingMee - Your Personal Reminder';
export const productSummary = 'PingMee is a personal reminder app. Speak or type a reminder, see what’s coming up in Planner, and share selected reminders with family.';
export const reminderExample = { request:'Remind me to call Alex tomorrow at 6 pm.', task:'Call Alex', when:'Tomorrow · 6:00 PM' } as const;
export const site = {
 name: 'PingMee', origin: 'https://www.pingmeeapp.in', email: supportEmail,
 contact: {support:supportEmail,business:'business@pingmeeapp.in',enquiry:'enquiry@pingmeeapp.in',admin:'admin@pingmeeapp.in'},
 logo: '/logos/pingmee.png',
 signature:'Your Personal Reminder',
 developer:'Kishore Rawat', androidAppId:'com.pingmee.app',
 deletionTarget:'We aim to complete deletion within 7 calendar days of confirming account ownership.',
 nav: [['Features','/features/'],['How it works','/how-it-works/'],['Guide','/guide/'],['Plans','/plans/'],['Help','/help/']],
 footerGroups: [
  {heading:'Product', links:[['Features','/features/'],['How it works','/how-it-works/'],['Plans','/plans/'],['Family','/family/'],['Offline alerts','/offline/']]},
  {heading:'Support', links:[['Help center','/help/'],['Setup guide','/guide/'],['FAQ','/faq/'],['Contact support','/contact/']]},
  {heading:'Company & privacy', links:[['About PingMee','/about/'],['Developer','/developer/'],['Privacy Policy','/privacy/'],['Terms of Use','/terms/'],['Delete account','/delete-account/']]},
 ],
 home: { headline:['PingMee', 'Your Personal Reminder'],
     intro:productSummary,
     action:['Ask for launch updates','mailto:'+supportEmail+'?subject=PingMee%20Android%20launch%20updates'], secondary:['See how it works','#home-reminder-flow'],
     quote:'“'+reminderExample.request+'”', sampleTitle:reminderExample.task, sampleTime:reminderExample.when,
     example:{heading:'The appointment is at 10:30. Your first reminder is the night before.', detail:'Put your ID and papers by the door on Thursday, then leave at 9:45 on Friday. The Planner keeps those reminders separate from the appointment itself.', times:[['Thu · 8:00 pm','Pack your papers','Put your ID and appointment confirmation by the door.'],['Fri · 9:45 am','Leave home','Allow 45 minutes for the trip and arrival.'],['Fri · 10:30 am','Appointment','Keep the appointment at its original time.']]},
     workflow:[['01','Speak or type','Try “Call Maa tomorrow at 8 pm.” Or add the task without using the mic.'],['02','Check the details','Check the name, date and AM or PM before you save.'],['03','Save it','Check that the alert is scheduled. If Android needs a permission, the app can tell you before you rely on it.']],
     dataUse:{heading:'Why PingMee asks for account or voice access',detail:'Google Sign-In helps verify who owns a PingMee account. Online voice assistance interprets spoken reminders. The website walkthrough works without signing in or using your microphone.'},
     trust:{heading:'Get help without signing in.', detail:'Read the setup guide, troubleshoot an alert, or request account deletion from this website.', note:'Find setup instructions and help for your Android phone.'}
 }
} as const;
