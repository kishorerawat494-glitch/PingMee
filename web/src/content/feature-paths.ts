export const featureGuides = [
 {parent:'speak', child:'multiple-voice-reminders', label:'Set several reminders by voice', description:'Separate each action and time, then check every task before saving.'},
 {parent:'reminders', child:'lock-screen-alerts', label:'Fix a missing lock-screen alert', description:'Find out whether the issue is scheduling, notification visibility or spoken audio.'},
 {parent:'planner', child:'plan-around-an-appointment', label:'Plan tasks around an appointment', description:'Organize prep and travel without moving the appointment itself.'},
 {parent:'events', child:'yearly-birthday-reminders', label:'Set up yearly birthday reminders', description:'Keep the recurring date separate from this year’s preparation.'},
 {parent:'family', child:'delivery-status', label:'Check Family reminder delivery', description:'Check the recipient’s copy after an assignment, a time change or a cancellation.'},
 {parent:'offline', child:'test-offline-reminders', label:'Test reminders without internet', description:'Compare an online test with an offline one on the same Android phone.'},
] as const;
