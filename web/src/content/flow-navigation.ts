import type {Link} from './schema';
export type ReadingMode = 'explore' | 'feature' | 'guide' | 'support' | 'policy';
export type NextStep = readonly [label:string,href:string,detail:string];
export type PageFlow = {mode:ReadingMode; next:NextStep[]};
export const pageFlow: Record<string,PageFlow>={
 features:{mode:'explore',next:[['Follow a real example','/how-it-works/','See how adding, checking and sharing a reminder fit together.'],['Set up your phone','/guide/','Start with one reminder you’d like to get out of your head.']]},
 'how-it-works':{mode:'explore',next:[['Set your first reminder','/guide/','Go from the example to a real alert on your own phone.'],['Explore features','/features/','Find the right tool for the next thing you need to remember.']]},
 guide:{mode:'guide',next:[['Test a lock-screen alert','/reminders/lock-screen-alerts/','Use a harmless test before relying on an important reminder.'],['Explore Planner','/planner/','Give preparation its own time without moving the appointment.']]},
 speak:{mode:'feature',next:[['Type instead of speaking','/reminders/','Add the same reminder without using the microphone.'],['Check how it alerts','/offline/','Know which parts need a connection and which already run on your phone.']]},
 reminders:{mode:'feature',next:[['See reminders by day','/planner/','Spot the gaps and clashes before adding another task.'],['Check what works offline','/offline/','Know what your phone can do after you lose signal.']]},
 planner:{mode:'feature',next:[['Keep yearly dates in Events','/events/','Set a repeating occasion without repeating the one-off prep.'],['Set a reminder by voice','/speak/','Say the next step and its time while they’re fresh in your mind.']]},
 events:{mode:'feature',next:[['Set one-off tasks','/reminders/','Keep this year’s errands separate from next year’s event.'],['See the day in Planner','/planner/','Put the occasion and its preparation in the same daily view.']]},
 family:{mode:'feature',next:[['Resolve an invite issue','/help/','Find out what to check if another person can’t join.'],['Understand personal alerts','/offline/','A saved local alert and a newly shared reminder work differently.']]},
 offline:{mode:'feature',next:[['Fix a missing lock-screen alert','/reminders/lock-screen-alerts/','Separate a scheduling problem from a sound or notification problem.'],['Get help with permissions','/help/','Start with what showed up on your phone, or what didn’t.']]},
 'speak/multiple-voice-reminders':{mode:'guide',next:[['Back to Speak','/speak/','See what voice entry needs and when typing may be easier.'],['Check the schedule','/planner/','Make sure the reminders ended up on the intended days.']]},
 'reminders/lock-screen-alerts':{mode:'guide',next:[['Compare online and offline','/offline/test-offline-reminders/','Keep phone settings the same while testing the connection.'],['Contact support','/contact/','Tell us the expected time and what actually appeared.']]},
 'planner/plan-around-an-appointment':{mode:'guide',next:[['Back to Planner','/planner/','See how reminders and events fit into the same day.'],['Keep a yearly occasion','/events/yearly-birthday-reminders/','Use Events for a date you want to remember every year.']]},
 'events/yearly-birthday-reminders':{mode:'guide',next:[['Back to Events','/events/','Review recurring occasions without mixing them into everyday tasks.'],['Add a separate preparation task','/reminders/','Set a date for buying a gift without changing the birthday.']]},
 'family/delivery-status':{mode:'guide',next:[['Back to Family sharing','/family/','See how to share only the reminder you choose.'],['Get help with Family sync','/help/','Check the group, recipient and connection before sending again.']]},
 'offline/test-offline-reminders':{mode:'guide',next:[['Back to offline alerts','/offline/','Check the difference between a local alert and a cloud update.'],['Fix a missing lock-screen alert','/reminders/lock-screen-alerts/','Check what the phone can show and play.']]},
 help:{mode:'support',next:[['Still stuck? Contact support','/contact/','Tell us what happened without sharing private reminders or passwords.'],['New to PingMee? Start here','/guide/','Walk through one test reminder from setup to alert.']]},
 faq:{mode:'support',next:[['Troubleshoot an issue','/help/','If something is broken, start with the symptom you noticed.'],['See how it works','/how-it-works/','Follow a practical example from start to finish.']]},
 contact:{mode:'support',next:[['Find a common fix','/help/','Check alerts, Google Sign-In, sync and invites before writing.'],['Request account deletion','/delete-account/','Use the dedicated steps, even if the app is no longer installed.']]},
 'delete-account':{mode:'policy',next:[['Read the Privacy Policy','/privacy/','See which information is used and what may be retained.'],['Contact support','/contact/','Ask for help if you can’t access the email tied to your account.']]},
 privacy:{mode:'policy',next:[['Request account deletion','/delete-account/','Start a request without opening or reinstalling PingMee.'],['Ask a privacy question','/contact/','Use the public support address and keep credentials private.']]},
 terms:{mode:'policy',next:[['Understand how data is used','/privacy/','Read about account data, voice features and Family sharing.'],['Contact support','/contact/','Ask a question about using PingMee.']]},
 refund:{mode:'policy',next:[['Read Terms of Service','/terms/','Review account rules, alert reliability and consumer rights.'],['Contact support','/contact/','Reach support or the Grievance Officer for billing or cancellation help.']]},
 about:{mode:'explore',next:[['Start with an example','/how-it-works/','See what happens when you save or share a reminder.'],['Get to know the developer','/developer/','Find the app identifier and support details.']]},
 developer:{mode:'support',next:[['Contact PingMee','/contact/','Send an app issue, enquiry or privacy question to the right inbox.'],['Read the Privacy Policy','/privacy/','See how PingMee uses information for its features.']]},
};
export const homeJourney: {label:string;detail:string;link:Link}[]=[
 {label:'1. Capture the thought',detail:'Say it while it’s fresh, or type it when speaking isn’t convenient.',link:['See a reminder being set','/how-it-works/#speak']},
 {label:'2. Check the time',detail:'Review what’s due and when. Give preparation its own reminder if it needs one.',link:['See how Planner works','/planner/']},
 {label:'3. Know what will alert',detail:'Check that your alert is scheduled, or that a reminder you shared reached the other phone.',link:['Check your first alert','/guide/']},
];
