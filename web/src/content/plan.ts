export const plans = [
 {name:'Free',label:'For everyday reminders',state:'Core plan',description:'For keeping track of your own tasks and sharing a reminder when you need to.',
  items:['Voice or typed reminders','On-device alerts, subject to Android settings','Tasks, Planner and Events','Basic Family sharing'],featured:false},
 {name:'PingMee Plus',label:'A shared schedule for the whole household',state:'Planned · not on sale',description:'Keep regular pickups, errands and appointments in one place without sharing anyone’s personal task list.',
  items:['Larger Family groups','A shared weekly planner','Recurring Family assignments'],featured:true}
] as const;
