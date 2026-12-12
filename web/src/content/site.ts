export const site = {
 name: 'PingMee', origin: 'https://www.pingmeeapp.in', email: 'rawatkishore08@gmail.com',
 logo: '/logos/pingmee.png',
 signature:'Your Personal Reminder',
 developer:'Kishore Rawat', androidAppId:'com.pingmee.app', supportAlias:'support@pingmeeapp.in',
 nav: [['Features','/features/'],['How it works','/how-it-works/'],['Guide','/guide/'],['Plans','/plans/'],['Help','/help/']],
 footer: [['About','/about/'],['Contact','/contact/'],['Developer','/developer/'],['Plans','/plans/'],['Family','/family/'],['Offline reminders','/offline/'],['Privacy','/privacy/'],['Terms','/terms/'],['Delete account','/delete-account/']],
 home: { eyebrow:'Voice reminders for Android', headline:['PingMee', 'Your Personal Reminder'],
     intro:'A call to make later? An errand to remember tomorrow? Say it or type it on Android, then check the time before you save.',
     action:['See how it works','/how-it-works/'], secondary:['Read the guide','/guide/'],
     quote:'“Call Mum tomorrow at 8 pm.”', sampleTitle:'Call Mum', sampleTime:'Tomorrow · 8:00 PM',
     example:{heading:'A plan for Friday, not a note you’ll forget.', detail:'Put the little things before the big thing. An appointment at 10:30 is easier to make when you remember the papers and leave on time.', times:[['THU · 8:00 PM','Pack the papers','Put them by the door.'],['FRI · 9:45 AM','Leave home','Allow time for the trip.'],['FRI · 10:30 AM','Appointment','Keep the original time on your plan.']]},
     workflow:[['01','Speak or type','Try “Call Mum tomorrow at 8 pm.” Or add the task without using the mic.'],['02','Review the reminder','Check the name, date and AM or PM before you save.'],['03','Check that it’s scheduled','A scheduled personal alert can work offline on a powered-on phone.']],
     dataUse:{heading:'Why PingMee asks for account or voice access',detail:'Google Sign-In helps verify who owns a PingMee account. Online voice assistance interprets spoken reminders. The website walkthrough works without signing in or using your microphone.'},
     trust:{heading:'Get help without signing in.', detail:'Read the setup guide, troubleshoot an alert, or request account deletion from this website.', note:'Find setup instructions and help for your Android phone.'}
 }
} as const;
