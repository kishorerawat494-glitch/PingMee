export const site = {
 name: 'PingMee', origin: 'https://www.pingmeeapp.in', email: 'rawatkishore08@gmail.com',
 logo: '/logos/pingmee.png',
 signature:'Your Personal Reminder',
 developer:'Kishore Rawat', androidAppId:'com.pingmee.app',
 deletionTarget:'We aim to complete deletion within 7 calendar days of confirming account ownership.',
 nav: [['Features','/features/'],['How it works','/how-it-works/'],['Guide','/guide/'],['Plans','/plans/'],['Help','/help/']],
 footer: [['About','/about/'],['Support','/contact/'],['FAQ','/faq/'],['Developer','/developer/'],['Plans','/plans/'],['Family','/family/'],['Offline reminders','/offline/'],['Privacy','/privacy/'],['Terms','/terms/'],['Delete account','/delete-account/']],
 home: { headline:['PingMee', 'Your Personal Reminder'],
     intro:'A call to make later? An errand to remember tomorrow? Say it or type it on Android, then check the time before you save.',
     action:['Ask for launch updates','mailto:rawatkishore08@gmail.com?subject=PingMee%20Android%20launch%20updates'], secondary:['See how it works','/how-it-works/'],
     quote:'“Call Maa tomorrow at 8 pm.”', sampleTitle:'Call Maa', sampleTime:'Tomorrow · 8:00 PM',
     example:{heading:'Get out the door on time, without moving your appointment.', detail:'Your appointment is Friday at 10:30 am. Set two smaller reminders: one to pack what you need the night before, and one to leave with enough travel time.', times:[['Thu · 8:00 pm','Pack your papers','Put your ID and appointment confirmation by the door.'],['Fri · 9:45 am','Leave home','Allow 45 minutes for the trip and arrival.'],['Fri · 10:30 am','Appointment','Keep the appointment at its original time.']]},
     workflow:[['01','Speak or type','Try “Call Maa tomorrow at 8 pm.” Or add the task without using the mic.'],['02','Review the reminder','Check the name, date and AM or PM before you save.'],['03','Check that it’s scheduled','A scheduled personal alert can work offline on a powered-on phone.']],
     dataUse:{heading:'Why PingMee asks for account or voice access',detail:'Google Sign-In helps verify who owns a PingMee account. Online voice assistance interprets spoken reminders. The website walkthrough works without signing in or using your microphone.'},
     trust:{heading:'Get help without signing in.', detail:'Read the setup guide, troubleshoot an alert, or request account deletion from this website.', note:'Find setup instructions and help for your Android phone.'}
 }
} as const;
