function authState(){
 try{return JSON.parse(RemindNative.accountInfo?.()||'{}')||{};}catch{return {};}
}
let authMode='signin',authEmail='',authFeedback='',authPending=false,introAccount=false,authVerify=false;
let otpResendAfter=0;
let authEntryChoice=true;
const signupOtpEnabled=()=>!isPreview&&typeof RemindNative.signupCode==='function';
const otpCopyKeys={
 'Check your email to confirm, then sign in.':['Check your email for your verification code.','सत्यापन कोड के लिए अपना ईमेल देखें।'],
 'That code is invalid or expired. Check it or request a new one.':['That code is invalid or expired. Check it or request a new one.','कोड गलत है या उसकी समय-सीमा खत्म हो गई है। उसे जाँचें या नया कोड मँगाएँ।'],
 'If your email is awaiting confirmation, a new message is on its way.':['If your email is awaiting confirmation, a new message is on its way.','अगर ईमेल का सत्यापन बाकी है, तो आपको नया ईमेल मिलेगा।']
};
const authLabel=(en,hi,lang=languageCode)=>lang==='hi'?hi:tIn(en,lang);
function authEntryButtons(lang=languageCode){
 const a=authState();if(!a.configured&&!isPreview)return '';
 if(a.signedIn)return `<button type="button" class="btn soft" id="openEmailAccount" data-auth-entry="signin">${esc(authLabel('Manage account','खाता देखें',lang))}</button>`;
 return `<button type="button" class="btn soft" id="openEmailAccount" data-auth-entry="signin">${esc(authLabel('Login now','अभी लॉग इन करें',lang))}</button>`;
}
function accountCard(){
 const account=authState();
 const canSignIn=!!account.configured||isPreview;
 const d=ownDetails();
 const title=d.name||(account.signedIn?rcopy('PingMee Account','PingMee खाता'):tCopy('Account'));
 const copy=account.signedIn?(account.email||d.email||rcopy('Signed in','लॉग इन है')):(canSignIn
  ?rcopy('Sign in to sync & share reminders.','रिमाइंडर सिंक और शेयर करने के लिए लॉग इन करें।')
  :rcopy('Login is not available in this build.','इस बिल्ड में लॉग इन उपलब्ध नहीं है।'));
 const badge=account.signedIn?`<span class="profile-status-pill">${esc(rcopy('Synced','सिंक है'))}</span>`:canSignIn?`<span class="profile-status-pill is-guest">${esc(rcopy('Guest','गेस्ट'))}</span>`:'';
 return `<section class="pcard account-entry profile-account-panel" data-signed-in="${!!account.signedIn}" aria-labelledby="profileAccountTitle">
 ${profileAvatar('profile-account-identity')}<div class="profile-account-copy"><div class="profile-account-title-row"><h3 id="profileAccountTitle">${esc(title)}</h3>${badge}</div><p>${esc(copy)}</p></div>
 ${canSignIn?authEntryButtons():`<button type="button" class="btn soft" id="openEmailAccount" disabled>${esc(authLabel('Log in','लॉग इन करें'))}</button>`}</section>`;
}
const googleG=`<svg viewBox="0 0 48 48" aria-hidden="true"><path fill="#4285F4" d="M43.61 24.46c0-1.35-.12-2.64-.34-3.9H24v7.38h11a9.4 9.4 0 0 1-4.08 6.16v5.13h6.61c3.87-3.56 6.08-8.72 6.08-14.77Z"/><path fill="#34A853" d="M24 44c5.5 0 10.12-1.83 13.5-4.77l-6.61-5.13c-1.83 1.22-4.15 1.94-6.89 1.94-5.34 0-9.88-3.61-11.5-8.47H5.68v5.3A20 20 0 0 0 24 44Z"/><path fill="#FBBC05" d="M12.5 27.57a12.01 12.01 0 0 1 0-7.14v-5.3H5.68a20 20 0 0 0 0 17.74l6.82-5.3Z"/><path fill="#EA4335" d="M24 11.96c3 0 5.68 1.03 7.8 3.05l5.85-5.85A19.25 19.25 0 0 0 24 4 20 20 0 0 0 5.68 15.13l6.82 5.3c1.62-4.86 6.16-8.47 11.5-8.47Z"/></svg>`;
