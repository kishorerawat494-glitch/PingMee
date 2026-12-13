import type {IconName} from '../assets/icons';
export type Step={tab:string;mode:'speak'|'review'|'list'|'alert'|'family';title:string;body:string;detail:string;primary?:string;icon:IconName};
export type Scenario={id:string;title:string;summary:string;steps:Step[]};
export const scenarios:Scenario[]=[
{id:'speak',title:'Speak a reminder',summary:'Say a task, review the time, save it, then see a sample alert.',steps:[
 {tab:'Speak',mode:'speak',title:'Speak',body:'“Call Maa tomorrow at 8 pm.”',detail:'Sample voice request',primary:'Review reminder',icon:'mic'},
 {tab:'Speak',mode:'review',title:'Review reminder',body:'Call Maa',detail:'Tomorrow · 8:00 PM',primary:'Save reminder',icon:'bell'},
 {tab:'Tasks',mode:'list',title:'Tasks',body:'Call Maa',detail:'Tomorrow · 8:00 PM',primary:'Show sample alert',icon:'task'},
 {tab:'Home',mode:'alert',title:'Reminder due',body:'Call Maa',detail:'8:00 PM · Sample notification',primary:'Mark done',icon:'bell'},
 {tab:'Tasks',mode:'list',title:'Done',body:'Call Maa',detail:'Completed · Nothing else scheduled',icon:'task'},
]},
{id:'manual',title:'Type a task',summary:'Add a task by hand and see it appear in your personal list.',steps:[
 {tab:'Tasks',mode:'review',title:'Add task',body:'Pay ₹650 electricity bill',detail:'Friday · 6:00 PM',primary:'Save task',icon:'task'},
 {tab:'Tasks',mode:'list',title:'Tasks',body:'Pay ₹650 electricity bill',detail:'Friday · 6:00 PM · Saved',icon:'task'},
]},
{id:'planner',title:'Plan your week',summary:'Open Planner, pick a day and see what you need to do before an appointment.',steps:[
 {tab:'Planner',mode:'list',title:'This week',body:'Friday · Appointment',detail:'Three entries for Friday',primary:'Open Friday',icon:'calendar'},
 {tab:'Planner',mode:'list',title:'Friday',body:'9:45 AM · Leave home',detail:'10:30 AM · Appointment',primary:'Open appointment',icon:'calendar'},
 {tab:'Planner',mode:'review',title:'Appointment',body:'Appointment',detail:'Friday · 10:30 AM',icon:'calendar'},
]},
{id:'family',title:'Assign to Family',summary:'Choose a recipient, save the assignment, then see a separate delivery status.',steps:[
 {tab:'Home',mode:'family',title:'Family',body:'Pick up groceries',detail:'Assign to Rohan',primary:'Review assignment',icon:'people'},
 {tab:'Home',mode:'review',title:'Review assignment',body:'Pick up groceries',detail:'Rohan · Today · 6:00 PM',primary:'Send sample reminder',icon:'people'},
 {tab:'Home',mode:'family',title:'Family',body:'Pick up groceries',detail:'Saved · Waiting for the other phone',primary:'Simulate sync',icon:'people'},
 {tab:'Home',mode:'family',title:'Delivered',body:'Pick up groceries',detail:'Rohan’s sample phone · In Received',icon:'people'},
]},
{id:'events',title:'Add an event',summary:'Create a birthday and see it shown as an annual event.',steps:[
 {tab:'Events',mode:'review',title:'Add event',body:'Asha’s birthday',detail:'Birthday · 16 January · Repeats yearly',primary:'Save event',icon:'star'},
 {tab:'Events',mode:'list',title:'Events',body:'Asha’s birthday',detail:'16 January · Repeats yearly',icon:'star'},
]},
];
