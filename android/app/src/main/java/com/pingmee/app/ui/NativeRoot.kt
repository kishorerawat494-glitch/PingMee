package com.pingmee.app.ui

import android.os.Build
import com.pingmee.app.R
import androidx.compose.ui.res.stringResource

import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.compose.*
import com.pingmee.app.feature.home.MainActivity
import com.pingmee.app.feature.auth.AccountEvent

import androidx.compose.ui.res.painterResource
import com.pingmee.app.feature.voice.*
import com.pingmee.app.ui.data.*
import com.pingmee.app.ui.screens.*
import com.pingmee.app.ui.theme.LocalPingMeeLayout
import com.pingmee.app.ui.theme.PingMeeLayout
import com.pingmee.app.ui.theme.PingMeeTheme
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.time.Instant
import java.util.function.BooleanSupplier

object NativeRoot {
    @JvmStatic fun install(host: MainActivity):Model {
        val model=ViewModelProvider(host)[Model::class.java]
        model.attach(host)
        host.enableEdgeToEdge()
        host.setContent {
            val prefs by model.prefs.collectAsStateWithLifecycle()
            LaunchedEffect(prefs.dark) {
                host.enableEdgeToEdge(statusBarStyle=SystemBarStyle.auto(android.graphics.Color.TRANSPARENT,android.graphics.Color.TRANSPARENT){prefs.dark},
                    navigationBarStyle=SystemBarStyle.auto(android.graphics.Color.TRANSPARENT,android.graphics.Color.TRANSPARENT){prefs.dark})
            }
            PingMeeTheme(prefs.dark) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val layout = remember(maxWidth) { PingMeeLayout.forWidth(maxWidth.value) }
                    CompositionLocalProvider(LocalPingMeeLayout provides layout) { Content(model) }
                }
            }
        }
        return model
    }
    sealed interface Review {
        val active:BooleanSupplier
        val release:Runnable
        val commands:StructuredVoiceActions
        data class Create(val tasks:List<StructuredVoicePlan.Task>,override val commands:StructuredVoiceActions,
                          override val active:BooleanSupplier,override val release:Runnable):Review
        data class Change(val preview:StructuredVoiceActions.ChangePreview,override val commands:StructuredVoiceActions,
                          override val active:BooleanSupplier,override val release:Runnable):Review
    }
    data class Prefs(val dark:Boolean=false,val liveConsent:Boolean=false,val style:String="Auto")
    data class ActionKey(val group:String,val id:String="")
    data class Voice(val stage:String="",val amplitude:Float=0f,
                     val review:Review?=null,val saved:List<StructuredVoiceActions.Saved> = emptyList(),
                     val undo:StructuredVoiceActions?=null,val canListen:Boolean=true,val failed:Boolean=false,
                     val reviewError:String="",val clarification:String="",
                     val capture:LiveVoiceState.Capture=LiveVoiceState.Capture.OFF,
                     val checking:Boolean=false,val serverChecking:Boolean=false,val guestLimit:Boolean=false,
                     val hasMicSignal:Boolean=false)
    data class Families(val groups:List<Family> = emptyList(),val tasks:List<SharedReminder> = emptyList(),val selected:Family?=null,
                        val members:List<Member> = emptyList(),val code:String="",val loading:Boolean=false,val mediaRevision:Long=0)
    data class AccountMessage(val text:String="",val awaitingCode:Boolean=false,
        val signingIn:Boolean=false,val wrongCredentials:Boolean=false)
    class Model:ViewModel(){
        @Volatile private var host:MainActivity?=null
        @Volatile private var hostScope:CoroutineScope?=null
        private fun launchHost(block:suspend CoroutineScope.()->Unit):Job?=hostScope?.launch(block=block)
        private val _busyActions=MutableStateFlow<Set<ActionKey>>(emptySet())
        val busyActions=_busyActions.asStateFlow()
        val working=MutableStateFlow(false)
        private fun busy(key:ActionKey,value:Boolean){
            _busyActions.update{if(value)it+key else it-key}
            working.value=_busyActions.value.any{it.group=="editor"}
        }
        private var loadJob:Job?=null
        private var familyJob:Job?=null
        private var refreshSequence=0
        private var pendingQuickAdd=false
        val refreshing=MutableStateFlow(false)
        private val _data=MutableStateFlow<AppData?>(null);val data=_data.asStateFlow()
        val prefs=MutableStateFlow(Prefs())
        private val _taskIconRules=MutableStateFlow(TaskIconRules(emptyList()))
        internal val taskIconRules=_taskIconRules.asStateFlow()
        val messages=MutableSharedFlow<String>(extraBufferCapacity=8)
        val routes=MutableSharedFlow<String>(replay=1,extraBufferCapacity=4)
        val voice=MutableStateFlow(Voice())
        val showVoice=MutableStateFlow(false)
        val editor=MutableStateFlow<TaskEditor?>(null)
        private var editorScope:AccountScope?=null
        val families=MutableStateFlow(Families())
        val sharedDetail=MutableStateFlow<SharedReminder?>(null)
        val familyAttribution=MutableStateFlow("")
        val account=MutableStateFlow(AccountMessage())
        data class Todos(val scope:AccountScope?=null,val snapshot:TodoSnapshot?=null,val busy:Boolean=false,val error:String?=null)
        val todos=MutableStateFlow(Todos())
        private var todoJob:Job?=null
        private fun clearTodos(){todoJob?.cancel();todos.value=Todos()}
        fun loadTodos(scope:AccountScope?){
            val h=host?:return
            if(scope==null||_data.value?.scope!=scope)return
            todoJob?.cancel()
            val repo=TodoRepository(h.nativeAuthGateway())
            todos.value=Todos(scope,busy=true)
            todoJob=launchHost{
                try{
                    val result=withContext(Dispatchers.IO){repo.read(scope)}
                    if(host===h&&_data.value?.scope==scope)todos.value=Todos(scope,result)
                }catch(e:CancellationException){throw e}catch(e:Exception){
                    if(host===h&&_data.value?.scope==scope)todos.value=Todos(scope,error=get(R.string.pm_action_unavailable_refresh_and_try_again))
                }
            }
        }
        fun changeTodo(scope:AccountScope,title:String?=null,id:String?=null,remove:Boolean=false,onApplied:()->Unit={}){
            val h=host?:return
            val state=todos.value
            val snapshot=state.snapshot?:return
            if(state.scope!=scope||state.busy||_data.value?.scope!=scope)return
            val repo=TodoRepository(h.nativeAuthGateway())
            todos.value=state.copy(busy=true,error=null)
            todoJob=launchHost{
                try{
                    val (applied,result)=withContext(Dispatchers.IO){repo.change(scope,snapshot,title,id,remove) to repo.read(scope)}
                    if(host===h&&_data.value?.scope==scope){
                        todos.value=Todos(scope,result,error=if(applied)null else get(R.string.pm_action_unavailable_refresh_and_try_again))
                        if(applied)onApplied()
                    }
                }catch(e:CancellationException){throw e}catch(e:Exception){
                    if(host===h&&_data.value?.scope==scope)todos.value=Todos(scope,error=get(R.string.pm_action_unavailable_refresh_and_try_again))
                }
            }
        }
        internal fun utilityStore(scope:AccountScope?):NativeUtilityStore? {
            val h=host?:return null
            if(scope==null||_data.value?.scope!=scope||_data.value?.signedIn!=true)return null
            return NativeUtilityStore(h.nativeAuthGateway(),scope)
        }
        private var focusCheck:Job?=null
        private fun reconcileFocus(scope:AccountScope){
            val h=host?:return
            val store=utilityStore(scope)?:return
            focusCheck?.cancel()
            focusCheck=launchHost{
                try{withContext(Dispatchers.IO){finishFocusIfDue(store,h.applicationContext)}}
                catch(e:CancellationException){throw e}
                catch(e:UtilityException){
                    if(e.kind!=UtilityError.HANDOFF&&e.kind!=UtilityError.ACCOUNT)
                        android.util.Log.w("PingMeeFocus","Focus history reconciliation: "+e.kind.name)
                }
            }
        }
        data class Rescheduling(val scope:AccountScope?=null,val offers:List<RescheduleOffer> = emptyList(),val loading:Boolean=false,
                                val failed:Boolean=false)
        val rescheduling=MutableStateFlow(Rescheduling())
        private var suggestionsJob:Job?=null
        private fun closeSuggestions(){suggestionsJob?.cancel();rescheduling.value=Rescheduling()}
        fun findSuggestions(scope:AccountScope?){
            if(scope==null||_data.value?.scope!=scope)return
            val r=repo()?:return
            suggestionsJob?.cancel()
            rescheduling.value=Rescheduling(scope,loading=true)
            suggestionsJob=launchHost {
                try{
                    val offers=withContext(Dispatchers.IO){r.suggestions(scope)}
                    if(_data.value?.scope==scope)rescheduling.value=Rescheduling(scope,offers)
                }catch(e:CancellationException){throw e}catch(e:Exception){
                    if(_data.value?.scope==scope)rescheduling.value=Rescheduling(scope,failed=true)
                }
            }
        }
        fun applySuggestion(scope:AccountScope,offer:RescheduleOffer){
            if(rescheduling.value.scope==scope&&offer in rescheduling.value.offers)
                command(ActionKey("reschedule",offer.id.toString()),scope,work={r,s->r.applySuggestion(s,offer)},after={findSuggestions(scope)})
        }
        data class Photo(val image:String?=null,val pending:Boolean=false,val error:String?=null)
        val photo=MutableStateFlow(Photo())
        private var photoTag=0
        private var photoScope:AccountScope?=null
        internal fun isProfilePhotoScope(rendered:AccountScope):Boolean = photoScope==rendered && _data.value?.scope==rendered
        fun profilePhoto(operation:String,rendered:AccountScope){
            val h=host?:return
            if(photo.value.pending||_data.value?.scope!=rendered||_data.value?.signedIn!=true||
                !h.nativeAuthGateway().localActionCurrent(rendered.owner,rendered.binding))return
            photoTag=if(photoTag==Int.MAX_VALUE)1 else photoTag+1
            photoScope=rendered
            photo.update{it.copy(pending=true,error=null)}
            h.nativePhoto(photoTag,operation,rendered.owner,rendered.binding)
        }
        fun photoResult(tag:Int,owner:String,image:String?,error:String?){
            val scope=photoScope?:return
            if(tag!=photoTag||owner!=scope.owner||_data.value?.scope!=scope)return
            photo.update{old->Photo(if(error==null)image?.takeIf{it.isNotBlank()} else old.image,false,
                when(error){null,"cancelled"->null;"invalid_photo","photo_too_large"->get(R.string.pm_photo_invalid);else->get(R.string.pm_photo_unavailable)})}
        }
        private fun clearPhoto(){photoScope=null;photo.value=Photo();coverPick=null}
        fun deletion(request:Boolean,rendered:AccountScope){
            if(_data.value?.scope==rendered&&_data.value?.signedIn==true)
                host?.nativeDeletion(request,rendered.owner,rendered.binding)
        }
        fun attach(h:MainActivity){
            if(host===h)return
            host?.let(::detach)
            host=h
            hostScope=CoroutineScope(viewModelScope.coroutineContext+SupervisorJob(viewModelScope.coroutineContext[Job]))
            launchHost {
                val rules=withContext(Dispatchers.IO){loadTaskIconRules(h.applicationContext)}
                if(host===h)_taskIconRules.value=rules
            }
            preferencesChanged();refresh()
        }
        override fun onCleared(){
            host?.let(::detach)
            super.onCleared()
        }
        fun detach(h:MainActivity){
            if(host!==h)return
            hostScope?.cancel();hostScope=null;host=null;_busyActions.value=emptySet();working.value=false
            _taskIconRules.value=TaskIconRules(emptyList())
            _data.value=null;families.value=Families();closeSharedDetail();refreshing.value=false
            closeSuggestions();clearTodos();clearPhoto();focusCheck?.cancel();loadJob?.cancel();familyJob?.cancel()
            dismissReview();voice.value=Voice();showVoice.value=false;editor.value=null;editorScope=null
        }
        private fun get(id:Int):String=host?.let{AppLocale.context(it).getString(id)}?:""
        private fun repo()=host?.let{ReminderRepository(it,it.nativeAuthGateway())}
        fun preferencesChanged(){host?.let{prefs.value=Prefs(it.nativeDark(),it.nativeLiveConsent(),it.nativeVoiceStyle())}}
        fun setDark(d:Boolean){host?.nativeSetDark(d)}
        fun setConsent(b:Boolean){host?.nativeVoicePreferences(b,prefs.value.style)}
        fun setStyle(s:String){host?.nativeVoicePreferences(prefs.value.liveConsent,s)}
        fun refresh(){
            val r=repo()?:return
            val h=host;val g=++refreshSequence
            loadJob?.cancel()
            refreshing.value=true
            loadJob=launchHost {
                try{
                    val next=withContext(Dispatchers.IO){r.load()}
                    if(host!==h||g!=refreshSequence)return@launchHost
                    if(_data.value?.scope!=null&&_data.value?.scope!=next.scope){
                        closeSuggestions();clearTodos();clearPhoto();focusCheck?.cancel();dismissReview();families.value=Families();closeSharedDetail();voice.value=Voice();editor.value=null;editorScope=null
                    }
                    _data.value=next
                    reconcileFocus(next.scope)
                    if(pendingQuickAdd){pendingQuickAdd=false;beginEditor()}
                } catch(e:CancellationException){throw e}
                catch(e:Exception){messages.tryEmit(get(R.string.pm_could_not_refresh_reminders))}
                finally{if(g==refreshSequence)refreshing.value=false}
            }
        }
        fun sync(){host?.nativeRefresh();refresh()}
        internal val eventLanding=MutableStateFlow<String?>(null)
        internal fun openOccasions(kind:String){eventLanding.value=kind;openRoute("events")}
        fun openRoute(r:String){routes.tryEmit(r)}
        fun openWidget(target:String){
            when(target){
                "Tasks"->openRoute("upcoming")
                "QuickAdd"->{openRoute("today");if(_data.value==null)pendingQuickAdd=true else beginEditor()}
                "Today"->openRoute("today")
                "Planner","Events"->openRoute("planner")
                "Todo"->openRoute("todos")
            }
        }
        fun openReminder(id:Long){
            val r=repo()?:return
            val h=host?:return
            launchHost {
                try {
                    val d=withContext(Dispatchers.IO){r.load()}
                    if(host!==h||!h.nativeAuthGateway().localActionCurrent(d.scope.owner,d.scope.binding))return@launchHost
                    if(_data.value?.scope!=null&&_data.value?.scope!=d.scope){refresh();return@launchHost}
                    _data.value=d
                    openRoute("today")
                    d.tasks.firstOrNull{it.id==id&&it.status!="done"}?.let{beginEditor(TaskEditor(it))}
                } catch(e:CancellationException){throw e} catch(e:Exception){messages.tryEmit(get(R.string.pm_reminder_unavailable))}
            }
        }
        fun emailSignInStarted(){
            account.value=AccountMessage(signingIn=true)
        }
        fun dismissWrongCredentials(){
            account.update{it.copy(wrongCredentials=false)}
        }
        fun accountEvent(event:AccountEvent,passwordSignIn:Boolean){
            val prior=_data.value?.scope
            val binding=host?.nativeAuthGateway()?.utilitySessionLeaseV3()
            if(prior!=null&&binding!=prior.binding){
                homeUndoJob?.cancel();homeUndo.value=null
                _data.value=null;closeSuggestions();clearTodos();clearPhoto();dismissReview();editor.value=null;editorScope=null;families.value=Families();closeSharedDetail();voice.value=Voice()
            }
            val label=when(event){
                AccountEvent.SUCCESS -> R.string.pm_signed_in
                AccountEvent.PROFILE_SAVED -> R.string.pm_saved
                AccountEvent.SIGNED_OUT -> R.string.pm_signed_out
                AccountEvent.SIGNED_OUT_LOCAL_ONLY -> R.string.pm_signed_out_local_only
                AccountEvent.CHECK_EMAIL_CODE -> R.string.pm_check_email_code
                AccountEvent.CHECK_EMAIL_RESET -> R.string.pm_check_email_reset
                AccountEvent.INVALID_CREDENTIALS,AccountEvent.INVALID_INPUT -> R.string.pm_check_email_password
                AccountEvent.EMAIL_NOT_CONFIRMED -> R.string.pm_email_not_confirmed
                AccountEvent.INVALID_CODE -> R.string.pm_invalid_code
                AccountEvent.EXTERNAL_SIGN_IN -> R.string.pm_open_external_sign_in
                AccountEvent.SIGN_UP_FAILED -> R.string.pm_signup_failed
                AccountEvent.RESEND_SENT -> R.string.pm_resend_status
                AccountEvent.DELETION_IN_REVIEW -> R.string.pm_deletion_in_review
                AccountEvent.DELETION_PENDING -> R.string.pm_deletion_pending
                AccountEvent.DELETION_NONE -> R.string.pm_deletion_none
                AccountEvent.DELETION_UNKNOWN -> R.string.pm_deletion_unknown
                AccountEvent.RATE_LIMITED -> R.string.pm_too_many_requests
                AccountEvent.NETWORK -> R.string.pm_could_not_connect_check_internet_and_try_again
                AccountEvent.GOOGLE_UNAVAILABLE,AccountEvent.UNAVAILABLE -> R.string.pm_action_unavailable_refresh_and_try_again
                AccountEvent.ACCOUNT_CHANGED -> R.string.pm_account_changed_reopen_this_screen
                AccountEvent.INVALID_LINK -> R.string.pm_auth_link_expired
                AccountEvent.PASSWORD_RESET -> R.string.pm_auth_password_reset
                AccountEvent.PASSWORD_RESET_LOCAL_ONLY -> R.string.pm_auth_password_reset_local_only
                AccountEvent.DELETION_CANCELLED -> R.string.pm_cancel
            }
            account.update{ previous ->
                val wrong=passwordSignIn&&event==AccountEvent.INVALID_CREDENTIALS
                AccountMessage(if(wrong) "" else get(label),
                    event.awaitingCode(previous.awaitingCode),
                    previous.signingIn&&!passwordSignIn&&!event.sessionChanged(),
                    wrong)
            }
            refresh()
        }
        fun auth(action:String,email:String="",value:String=""){
            if(account.value.signingIn)return
            if(action=="google"){host?.nativeGoogleSignIn();return}
            val h=host?:return
            h.nativeAuthAction(action,email,if(action=="logout")h.nativeAuthGateway().sessionBinding() else value)
        }
        fun signUp(email:String,password:String,details:ProfileDetails){
            host?.nativeAccountSignUp(email,password,details.toJson())
        }
        fun updateProfile(scope:AccountScope,details:ProfileDetails){
            if (_data.value?.scope==scope) host?.nativeUpdateProfile(scope.owner,scope.binding,details.toJson())
        }
        fun familyPush(on:Boolean){host?.nativeFamilyPush(on)}
        fun permissions(){host?.nativeReminderNotificationPermission()}
        private fun error(e:Throwable):String{
            android.util.Log.w("PingMeeUi","Action failed: "+e.javaClass.simpleName)
            val key=when(e){
                is com.pingmee.app.feature.reminder.data.ReminderStore.GuestLimitReached -> R.string.pm_guest_reminder_limit
                is java.io.IOException -> R.string.pm_could_not_connect_check_internet_and_try_again
                else -> R.string.pm_action_unavailable_refresh_and_try_again
            }
            return get(key)
        }
        private fun command(key:ActionKey,scope:AccountScope?=_data.value?.scope,work:(ReminderRepository,AccountScope)->String,after:()->Unit={}){
            val s=scope?:return
            val r=repo()?:return
            if(key in _busyActions.value){messages.tryEmit(get(R.string.pm_working));return}
            val h=host
            busy(key,true)
            launchHost {
                try{
                    val result=withContext(Dispatchers.IO){work(r,s)}
                    if(host===h&&_data.value?.scope==s){after();messages.tryEmit(result);sync()}
                }catch(e:CancellationException){throw e}
                 catch(e:Exception){if(host===h&&_data.value?.scope==s)messages.tryEmit(error(e))}
                finally{if(host===h)busy(key,false)}
            }?:busy(key,false)
        }
        var compactEditor by mutableStateOf(false)
            private set
        fun beginEditor(d:TaskEditor=TaskEditor(),compact:Boolean=false){
            val s=_data.value?.scope?:return
            compactEditor=compact
            editorScope=s
            editor.value=d
        }
        fun dismissEditor(){editor.value=null;editorScope=null}
        fun save(d:TaskEditor){command(ActionKey("editor"),editorScope,{r,s->r.save(s,d)},{dismissEditor();if(d.member!=null)loadFamily()})}
        internal val homeUndo=MutableStateFlow<ReminderRepository.CompletionReceipt?>(null)
        private var homeUndoJob:Job?=null
        fun completeOnHome(task:NativeTask){
            var complete:ReminderRepository.CompletionReceipt?=null
            command(ActionKey("task",task.id.toString()),work={r,s->
                complete=r.completeForUndo(s,task)
                get(R.string.pm_marked_done)
            },after={
                homeUndoJob?.cancel()
                homeUndo.value=complete
                homeUndoJob=launchHost{delay(8_000);homeUndo.value=null}
            })
        }
        fun undoHome(){
            val receipt=homeUndo.value?:return
            homeUndoJob?.cancel()
            homeUndo.value=null
            if(_data.value?.scope!=receipt.scope)return
            command(ActionKey("task",receipt.before.id().toString()),receipt.scope,work={r,_->r.undoCompletion(receipt)})
        }
        fun taskAction(task:NativeTask,action:String){command(ActionKey("task",task.id.toString()),work={r,s->r.act(s,task,action)})}
        fun loadFamily(selected:Family?=families.value.selected,loadEverything:Boolean=true){
            val r=repo()?:return;val s=_data.value?.takeIf{it.signedIn}?.scope?:return
            familyJob?.cancel();families.update{it.copy(loading=true,selected=selected,members=if(it.selected==selected)it.members else emptyList(),code=if(it.selected==selected)it.code else "")}
            familyJob=launchHost {
                try{
                    val installed=withContext(Dispatchers.IO){
                        val old=families.value
                        val groups=if(loadEverything)r.families(s) else old.groups
                        val tasks=if(loadEverything)r.shared(s) else old.tasks
                        val group=selected?.let{x->groups.firstOrNull{it.id==x.id}}
                        Families(groups,tasks,group,group?.let{r.members(s,it)}?:emptyList(),if(group==old.selected)old.code else "",false,old.mediaRevision+1)
                    }
                    if(_data.value?.scope==s)families.value=installed
                }catch(e:CancellationException){throw e}
                 catch(e:Exception){if(_data.value?.scope==s){families.update{it.copy(loading=false)};messages.tryEmit(error(e))}}
            }
        }
        private data class CoverPick(val scope: AccountScope, val group: Family)
        private var coverPick: CoverPick? = null

        fun beginFamilyCoverPick(group: Family): Boolean {
            val scope = _data.value?.takeIf { it.signedIn }?.scope ?: return false
            val chosen = families.value.selected ?: return false
            if (coverPick != null || !chosen.owned || chosen.id != group.id || ActionKey("familyPhoto", group.id) in _busyActions.value) return false
            coverPick = CoverPick(scope, chosen)
            return true
        }

        fun finishFamilyCoverPick(uri: android.net.Uri?) {
            val pick = coverPick ?: return
            coverPick = null
            if (uri == null || _data.value?.scope != pick.scope) return
            writeFamilyCover(pick.group, uri)
        }

        fun familyPhotoPickerUnavailable() {
            coverPick = null
            messages.tryEmit(get(R.string.pm_action_unavailable_refresh_and_try_again))
        }

        fun removeFamilyCover(group: Family) = writeFamilyCover(group, null)

        private fun writeFamilyCover(group: Family, uri: android.net.Uri?) {
            val scope = _data.value?.takeIf { it.signedIn }?.scope ?: return
            val chosen = families.value.selected?.takeIf { it.id == group.id && it.owned } ?: return
            command(ActionKey("familyPhoto", chosen.id), scope,
                work = { r, s -> r.writeFamilyCover(s, chosen, uri) },
                after = { families.update { it.copy(mediaRevision = it.mediaRevision + 1) } })
        }

        internal suspend fun familyMedia(scope: AccountScope, groupId: String, memberId: String?): ByteArray? {
            fun visible(): Boolean {
                if (_data.value?.takeIf { it.signedIn }?.scope != scope) return false
                val state = families.value
                return if (memberId == null) state.groups.any { it.id == groupId } || state.selected?.id == groupId
                else state.selected?.id == groupId && state.members.any { it.id == memberId }
            }
            if (!visible()) return null
            val repository = repo() ?: return null
            return try {
                withContext(Dispatchers.IO) { repository.familyMedia(scope,groupId,memberId) }.takeIf { visible() }
            } catch (e: CancellationException) { throw e }
              catch (e: Exception) { null } // Photo unavailability must not hide Family content.
        }

        fun createFamily(label:String)=command(ActionKey("family","create"),work={r,s->r.createFamily(s,label);get(R.string.pm_family_created)},after={loadFamily(null)})
        fun joinFamily(code:String)=command(ActionKey("family","join"),work={r,s->r.joinFamily(s,code);get(R.string.pm_joined_family)},after={loadFamily(null)})
        fun familyCode(g:Family,rotate:Boolean){
            val s=_data.value?.scope?:return
            val r=repo()?:return
            val h=host
            val key=ActionKey("family",g.id)
            if(key in _busyActions.value){messages.tryEmit(get(R.string.pm_working));return}
            busy(key,true)
            launchHost {
                try{
                    val code=withContext(Dispatchers.IO){r.familyCode(s,g,rotate)}
                    if(host===h&&_data.value?.scope==s&&families.value.selected?.id==g.id)families.update{it.copy(code=code)}
                }catch(e:CancellationException){throw e}
                 catch(e:Exception){if(host===h&&_data.value?.scope==s)messages.tryEmit(error(e))}
                finally{if(host===h)busy(key,false)}
            }?:busy(key,false)
        }
        fun openFamilyPush(json:String){
            val r=try{ReminderRepository.sharedRow(org.json.JSONObject(json))}catch(e:Exception){return}
            openRoute("family");openSharedDetail(r)
        }
        fun openSharedDetail(row:SharedReminder){
            val r=repo()?:return;val s=_data.value?.scope?:host?.nativeAuthGateway()?.let{AccountScope(it.utilityOwner(),it.utilitySessionLeaseV3())}?:return
            sharedDetail.value=row;familyAttribution.value=""
            launchHost {
                try{
                    val name=withContext(Dispatchers.IO){r.familyReminderInfo(s,row)}
                    if(sharedDetail.value?.id==row.id&&_data.value?.scope==s)familyAttribution.value=name
                }catch(e:CancellationException){throw e}catch(e:Exception){/* The cached owner-validated notification target is still usable offline. */}
            }
        }
        fun closeSharedDetail(){sharedDetail.value=null;familyAttribution.value=""}
        fun sharedAction(row:SharedReminder,action:String,day:java.time.LocalDate?=null,time:java.time.LocalTime?=null,title:String?=null,notes:String?=null)=
            command(ActionKey("family",row.id),work={r,s->r.sharedAction(s,row,action,day,time,title,notes);get(R.string.pm_family_reminder_updated)},after={closeSharedDetail();loadFamily()})
        fun leaveFamily(group:Family)=command(ActionKey("family",group.id),work={r,s->r.leaveFamily(s,group);get(R.string.pm_left_family)},after={loadFamily(null)})
        fun removeMember(group:Family,m:Member)=command(ActionKey("family",m.id),work={r,s->r.removeMember(s,group,m);get(R.string.pm_member_removed)},after={loadFamily(group)})
        fun allow(m:Member,b:Boolean)=command(ActionKey("family",m.id),work={r,s->r.memberPermission(s,m,b);if(b)get(R.string.pm_assignments_allowed) else get(R.string.pm_assignments_stopped)},after={loadFamily()})
        fun openVoice() {
            if (showVoice.value) return
            voice.value = Voice()
            showVoice.value = true
            if (host?.nativeLiveConsent() == true) listen()
        }
        fun enableVoiceAndListen() {
            val h = host ?: return
            if (!showVoice.value || voice.value.guestLimit || !voice.value.canListen) return
            h.nativeVoicePreferences(true, prefs.value.style)
            if (h.nativeLiveConsent()) listen() else voiceError(LiveVoiceState.Error.CONSENT_REQUIRED)
        }
        fun closeVoice(){showVoice.value=false;dismissReview();host?.nativeStopSpeech();voice.value=Voice()}
        fun listen(){
            val h=host?:return
            if (!showVoice.value || !voice.value.canListen) return
            if (voice.value.guestLimit) return
            if (!h.nativeLiveConsent()) { voiceError(LiveVoiceState.Error.CONSENT_REQUIRED); return }
            dismissReview()
            voice.value=Voice(get(R.string.pm_starting_microphone),canListen=false)
            h.nativeStartLive()
        }
        fun stopVoice(){dismissReview();host?.nativeStopSpeech();voice.update{it.copy(stage=get(R.string.pm_stopped),amplitude=0f,canListen=true,failed=false,capture=LiveVoiceState.Capture.OFF,checking=false,serverChecking=false,clarification="",hasMicSignal=false)}}
        fun voiceError(value:LiveVoiceState.Error){
            dismissReview()
            if(voice.value.guestLimit)return
            val label=when(value){
                LiveVoiceState.Error.SIGN_IN_REQUIRED->R.string.pm_voice_sign_in_required
                LiveVoiceState.Error.GUEST_LIMIT->R.string.pm_guest_speak_blocked
                LiveVoiceState.Error.CONSENT_REQUIRED->R.string.pm_use_cloud_voice
                LiveVoiceState.Error.MICROPHONE_PERMISSION,LiveVoiceState.Error.AUDIO_UNAVAILABLE->R.string.pm_mic_unavailable
                LiveVoiceState.Error.BUSY->R.string.pm_too_many_requests
                LiveVoiceState.Error.STYLE_UNAVAILABLE->R.string.pm_voice_style_unavailable
                LiveVoiceState.Error.NETWORK,LiveVoiceState.Error.PROTOCOL,LiveVoiceState.Error.SERVICE_UNAVAILABLE->R.string.pm_online_voice_unavailable
            }
            voice.update{it.copy(stage=get(label),amplitude=0f,canListen=true,failed=true,capture=LiveVoiceState.Capture.OFF,checking=false,serverChecking=false,clarification="",hasMicSignal=false,
                guestLimit=value==LiveVoiceState.Error.GUEST_LIMIT||value==LiveVoiceState.Error.SIGN_IN_REQUIRED)}
        }
        private fun showGuestLimit(saved:Int,blocked:Int){
            val h=host?:return
            val label=if(saved==0)get(R.string.pm_guest_speak_blocked)
                else com.pingmee.app.ui.AppLocale.context(h).getString(R.string.pm_guest_speak_partial,saved,blocked)
            voice.update{it.copy(stage=label,guestLimit=true,clarification="")}
        }
        fun liveEvents(scope:BooleanSupplier):LiveVoiceState=object:LiveVoiceState {
            override fun guestLimit(saved:Int,blocked:Int){launchHost{if(scope.asBoolean)showGuestLimit(saved,blocked)}}
            override fun error(value:LiveVoiceState.Error){launchHost{if(scope.asBoolean)voiceError(value)}}
            override fun stage(stage:LiveVoiceState.Stage,message:String){
                if(!scope.asBoolean)return
                val ended=stage==LiveVoiceState.Stage.ERROR||stage==LiveVoiceState.Stage.ENDED
                val captureOff=ended||stage==LiveVoiceState.Stage.CONNECTING||stage==LiveVoiceState.Stage.RECONNECTING
                voice.update{it.copy(stage=if(it.guestLimit)it.stage else when(stage){
                    LiveVoiceState.Stage.CONNECTING->get(R.string.pm_connecting)
                    LiveVoiceState.Stage.LISTENING,LiveVoiceState.Stage.IDLE->get(R.string.pm_speak_now)
                    LiveVoiceState.Stage.INTERRUPTED->get(R.string.pm_interrupted_listening)
                    LiveVoiceState.Stage.PLANNING->get(R.string.pm_checking_reminder)
                    LiveVoiceState.Stage.RECONNECTING->get(R.string.pm_reconnecting)
                    LiveVoiceState.Stage.ERROR->get(R.string.pm_online_voice_unavailable)
                    LiveVoiceState.Stage.ENDED->get(R.string.pm_session_ended)
                },canListen=ended,
                    capture=if(captureOff)LiveVoiceState.Capture.OFF else it.capture,
                    amplitude=if(captureOff)0f else it.amplitude,checking=!captureOff&&it.checking,
                    serverChecking=stage==LiveVoiceState.Stage.PLANNING,hasMicSignal=!captureOff&&it.hasMicSignal)}
            }
            override fun inputFeedback(state:LiveVoiceState.Capture,level:Float){
                if(!scope.asBoolean)return
                voice.update{if(it.canListen||it.failed)it else it.copy(capture=state,amplitude=level,
                    hasMicSignal=it.hasMicSignal||state==LiveVoiceState.Capture.DETECTED,
                    clarification=if(state==LiveVoiceState.Capture.DETECTED&&it.capture==LiveVoiceState.Capture.READY)
                        "" else it.clarification)}
            }
            override fun processingReminder(processing:Boolean){
                if(scope.asBoolean)voice.update{if(it.canListen||it.failed)it else it.copy(checking=processing)}
            }
            override fun clarification(question:StructuredVoicePlan.Clarification){if(scope.asBoolean)voice.update{it.copy(clarification=question.question(),stage=get(R.string.pm_your_turn))}}
            override fun reviewCreate(tasks:List<StructuredVoicePlan.Task>,commands:StructuredVoiceActions,active:BooleanSupplier,released:Runnable){
                if(scope.asBoolean&&active.asBoolean)voice.update{it.copy(review=Review.Create(tasks,commands,active,released),stage=get(R.string.pm_review_reminder))}
                else released.run()
            }
            override fun reviewChange(preview:StructuredVoiceActions.ChangePreview,commands:StructuredVoiceActions,active:BooleanSupplier,released:Runnable){
                if(scope.asBoolean&&active.asBoolean)voice.update{it.copy(review=Review.Change(preview,commands,active,released),stage=get(R.string.pm_review_change))}
                else released.run()
            }
            override fun created(tasks:List<StructuredVoiceActions.Saved>,commands:StructuredVoiceActions){
                if(scope.asBoolean)voice.update{it.copy(saved=tasks,undo=commands,clarification="",stage=get(R.string.pm_saved))}
                launchHost { if(scope.asBoolean)sync() }
            }
        }
        fun dismissReview(){val p=voice.value.review;voice.update{it.copy(review=null,reviewError="")};p?.release?.run()}
        fun approveEditedReview(edits:List<VoiceEdit>){
            val review=voice.value.review as? Review.Create?:return
            try{
                require(edits.size==review.tasks.size)
                val now=Instant.now()
                val planned=review.tasks.mapIndexed{i,original->
                    val edit=edits[i]
                    require(edit.title.isNotBlank()&&edit.title.length<=120&&edit.title.none{it.isISOControl()})
                    val due=StructuredVoicePlan.resolve(edit.date,edit.time,original.zone(),now)
                    StructuredVoicePlan.Task(edit.title.trim(),edit.date,edit.time,original.zone(),due,
                        original.repeat(),original.priority(),original.category(),original.language(),original.notes(),
                        if(edit.title.trim()==original.title()) original.announcementText() else "")
                }
                approveReview(planned)
            }catch(e:IllegalArgumentException){voice.update{it.copy(reviewError=get(R.string.pm_check_each_title_and_future_date_time))}}
             catch(e:java.time.DateTimeException){voice.update{it.copy(reviewError=get(R.string.pm_check_each_title_and_future_date_time))}}
        }
        fun approveReview(edited:List<StructuredVoicePlan.Task>?=null){
            val p=voice.value.review?:return
            val h=host?:return
            val key=ActionKey("voice")
            if(key in _busyActions.value){messages.tryEmit(get(R.string.pm_working));return}
            voice.update{it.copy(review=null,reviewError="")}
            busy(key,true)
            launchHost {
                try {
                    val (saved,alarmStatus,blocked)=withContext(Dispatchers.IO){
                        when(p){
                            is Review.Create->p.commands.saveWithLimit(edited?:p.tasks,p.active).let{ Triple(it.rows(),null,it.blocked()) }
                            is Review.Change->Triple(emptyList<StructuredVoiceActions.Saved>(),
                                checkNotNull(p.commands.applyApproved(p.preview,p.active)).alarmStatus(),0)
                        }
                    }
                    if(host===h&&p.active.asBoolean){
                        voice.update{it.copy(saved=saved,undo=p.commands,stage=when{
                            saved.isNotEmpty()->get(R.string.pm_saved)
                            p is Review.Create->get(R.string.pm_that_reminder_already_exists)
                            else->get(R.string.pm_updated)
                        })}
                        if(blocked>0)showGuestLimit(saved.size,blocked)
                        when(p){
                            is Review.Create->h.nativeSpeakApproval(saved,"create",p.tasks.firstOrNull()?.language().orEmpty(),null,blocked)
                            is Review.Change->h.nativeSpeakApproval(saved,p.preview.command().action(),"",alarmStatus,0)
                        }
                        sync()
                    }
                }catch(e:CancellationException){throw e}catch(e:Exception){
                    if(host===h&&p.active.asBoolean)messages.tryEmit(error(e))
                }finally{
                    p.release.run()
                    if(host===h)busy(key,false)
                }
            }?:run{p.release.run();busy(key,false)}
        }
        fun undoVoice(){
            val v=voice.value
            val c=v.undo?:return
            val scope=_data.value?.scope?:return
            val h=host?:return
            val key=ActionKey("voice")
            if(key in _busyActions.value){messages.tryEmit(get(R.string.pm_working));return}
            busy(key,true)
            launchHost {
                try {
                    val ok=withContext(Dispatchers.IO){c.undo(v.saved){_data.value?.scope==scope&&host===h}}
                    if(host===h&&_data.value?.scope==scope){
                        if(ok){voice.update{it.copy(saved=emptyList(),undo=null,stage=get(R.string.pm_reminders_undone))};sync()}
                        else messages.tryEmit(get(R.string.pm_the_reminders_changed_manage_them_in_tasks))
                    }
                }catch(e:CancellationException){throw e}catch(e:Exception){if(host===h)messages.tryEmit(error(e))}
                finally{if(host===h)busy(key,false)}
            }?:busy(key,false)
        }
    }
}
internal val LocalFloatingTabsInset = compositionLocalOf { 0.dp }
private val approvedBottomBarHeight = 61.dp
private val approvedBottomBarTop = 16.dp
private val approvedBottomBarBottom = 8.dp
private val mainBarRoutes = setOf("today", "tasks", "upcoming", "done", "important", "planner", "events")

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun Content(model:NativeRoot.Model){
    val layout=LocalPingMeeLayout.current
    val nav=rememberNavController()
    var utilitiesVisible by remember { mutableStateOf(false) }
    val state by model.data.collectAsStateWithLifecycle()
    val taskIconRules by model.taskIconRules.collectAsStateWithLifecycle()
    val family by model.families.collectAsStateWithLifecycle()
    val editor by model.editor.collectAsStateWithLifecycle()
    val voice by model.voice.collectAsStateWithLifecycle()
    val showVoice by model.showVoice.collectAsStateWithLifecycle()
    val prefs by model.prefs.collectAsStateWithLifecycle()
    val account by model.account.collectAsStateWithLifecycle()
    val busy by model.working.collectAsStateWithLifecycle()
    val snack=remember{SnackbarHostState()}
    LaunchedEffect(Unit){model.messages.collect{snack.showSnackbar(it)}}
    LaunchedEffect(nav) {
        model.routes.collect { destination ->
            if (destination == "utilities") {
                utilitiesVisible=true
                return@collect
            }
            utilitiesVisible=false
            if (nav.currentDestination?.route != destination) {
                nav.navigate(destination) {
                    launchSingleTop = true
                    popUpTo("today") { saveState = true }
                    restoreState = true
                }
            }
        }
    }
    val entry by nav.currentBackStackEntryAsState()
    val route=entry?.destination?.route?:"today"
    val profilePhoto=observeProfilePhoto(state?.takeIf{it.signedIn}?.scope,model)
    val showTabs=route in mainBarRoutes&&!showVoice
    val floatingTabsInset=if(showTabs) approvedBottomBarHeight+approvedBottomBarTop+approvedBottomBarBottom+
        WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding() else 0.dp
    CompositionLocalProvider(LocalTaskIconRules provides taskIconRules,LocalProfilePhoto provides profilePhoto,
        LocalFloatingTabsInset provides floatingTabsInset){
    if(showVoice){
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),contentAlignment=Alignment.TopCenter) {
            Box(Modifier.widthIn(max=layout.contentMax.dp).fillMaxSize()) {
                LiveVoiceSheet(voice,state?.signedIn==true,model)
            }
        }
    } else {
    Box(Modifier.fillMaxSize().then(if(utilitiesVisible&&Build.VERSION.SDK_INT>=Build.VERSION_CODES.S)
        Modifier.blur(12.dp) else Modifier)){
    Scaffold(
        modifier=Modifier.fillMaxSize(),
        contentWindowInsets=if(showTabs) WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal+WindowInsetsSides.Top)
            else ScaffoldDefaults.contentWindowInsets,
        snackbarHost={SnackbarHost(snack,Modifier.padding(bottom=floatingTabsInset))}
    ){ padding->
        Box(Modifier.fillMaxSize().padding(padding),contentAlignment=Alignment.TopCenter) {
        NavHost(
            nav, startDestination = "today", modifier = Modifier.widthIn(max=layout.contentMax.dp).fillMaxSize(),
            enterTransition = { fadeIn(tween(durationMillis = 210, easing = LinearOutSlowInEasing)) },
            exitTransition = { fadeOut(tween(durationMillis = 125)) },
            popEnterTransition = { fadeIn(tween(durationMillis = 210, easing = LinearOutSlowInEasing)) },
            popExitTransition = { fadeOut(tween(durationMillis = 125)) }
        ) {
            composable("today"){ApprovedHomeScreen(state,prefs.dark,model)}
            for(path in listOf("tasks","upcoming","done","important"))composable(path){HomeScreen(path,state,model,prefs.dark)}
            composable("family"){LaunchedEffect(state?.scope){model.loadFamily()};FamilyScreen(state,family,model){nav.popBackStack()}}
            composable("tour"){AppTourScreen(model){nav.popBackStack()}}
            composable("todos"){TodoScreen(state?.takeIf{it.signedIn}?.scope,model){nav.popBackStack()}}
            composable("notes"){val store=remember(state?.scope,state?.signedIn){model.utilityStore(state?.scope)};NotesScreen(store){nav.popBackStack()}}
            composable("expenses"){val store=remember(state?.scope,state?.signedIn){model.utilityStore(state?.scope)};ExpensesScreen(store){nav.popBackStack()}}
            composable("habits"){val store=remember(state?.scope,state?.signedIn){model.utilityStore(state?.scope)};HabitsScreen(store){nav.popBackStack()}}
            composable("focus"){val store=remember(state?.scope,state?.signedIn){model.utilityStore(state?.scope)};FocusScreen(store){nav.popBackStack()}}
            composable("reschedule"){RescheduleScreen(state?.scope,model){nav.popBackStack()}}
            composable("planner"){PlannerScreen(state,model,{nav.popBackStack()})}
            composable("events"){EventsScreen(state,prefs.dark,model)}
            composable("notifications"){NotificationInboxScreen(scope=state?.scope,onBack={nav.popBackStack()})}
            composable("settings"){SettingsScreen(state,prefs,account,model){nav.popBackStack()}}
        }
        }
    }
    if(showTabs)Box(Modifier.align(Alignment.BottomCenter)){
        ApprovedBottomBar(route=route,open=model::openRoute,speak=model::openVoice)
    }
    }
    editor?.let{draft->TaskEditorSheet(draft,family.members.filter{it.canAssign},busy,onDismiss=model::dismissEditor,onSave=model::save,compact=model.compactEditor,alarmData=state,dark=prefs.dark)}
    if(utilitiesVisible){
        val sheet=rememberModalBottomSheetState(skipPartiallyExpanded=true)
        ModalBottomSheet(onDismissRequest={utilitiesVisible=false},sheetState=sheet,
            containerColor=MaterialTheme.colorScheme.surface,sheetMaxWidth=layout.contentMax.dp,
            shape=RoundedCornerShape(topStart=22.dp,topEnd=22.dp)){
            UtilitiesScreen(dark=prefs.dark,close={utilitiesVisible=false}) { toolRoute ->
                utilitiesVisible=false
                nav.navigate(toolRoute){launchSingleTop=true}
            }
        }
    }
    }
    }
}


@Composable private fun ApprovedBottomBar(route:String,open:(String)->Unit,speak:()->Unit){
    val entries = remember { listOf(
        Triple("today", R.string.pm_nav_home, R.drawable.pm_nav_home_outline),
        Triple("tasks", R.string.pm_nav_tasks, R.drawable.pm_nav_tasks_approved),
        Triple("speak", R.string.pm_speak, R.drawable.ic_pingmee_mic),
        Triple("planner", R.string.pm_planner, R.drawable.pm_nav_planner_approved),
        Triple("events", R.string.pm_events, R.drawable.pm_nav_event_ticket)
    ) }
    val selectedRoute=if(route in setOf("upcoming","done","important"))"tasks" else route
    val colors=MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth()
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal+WindowInsetsSides.Bottom))
        .padding(start=12.dp,end=12.dp,bottom=approvedBottomBarBottom,top=approvedBottomBarTop),contentAlignment=Alignment.Center){
        Box(Modifier.widthIn(max=LocalPingMeeLayout.current.bottomBarMax.dp).fillMaxWidth().height(approvedBottomBarHeight)){
            Canvas(Modifier.matchParentSize()){
                val radius=18.dp.toPx()
                val plate=Path().apply { addRoundRect(RoundRect(
                    rect=Rect(0f,0f,size.width,size.height),cornerRadius=CornerRadius(radius))) }
                val center=size.width/2f
                val middle=9.dp.toPx()
                val gap=30.5.dp.toPx()
                val notch=Path().apply { addOval(Rect(center-gap,middle-gap,center+gap,middle+gap)) }
                drawPath(Path.combine(PathOperation.Difference,plate,notch),colors.primaryContainer)
            }
            Row(Modifier.matchParentSize(),verticalAlignment=Alignment.Top){
                entries.forEach{(path,label,icon)->
                    val isVoice=path=="speak";val selected=path==selectedRoute
                    val ink=if(selected||isVoice)colors.primary else colors.onSurfaceVariant
                    val hit=if(isVoice)Modifier.clickable(
                        interactionSource=null, indication=null, role=Role.Button, onClick=speak)
                    else Modifier.selectable(selected=selected, interactionSource=null, indication=null,
                        role=Role.Tab, onClick={if(route!=path)open(path)})
                    Box(Modifier.weight(1f).fillMaxHeight().testTag("pingmee:tab:$path").then(hit)){
                        if(isVoice){
                            Box(Modifier.align(Alignment.TopCenter).offset(y=(-15).dp).size(48.dp)
                                .background(colors.primaryContainer,CircleShape)
                                .border(1.dp,colors.primary,CircleShape),contentAlignment=Alignment.Center){
                                Icon(painterResource(icon),null,Modifier.size(27.dp),tint=ink)
                            }
                        }else{
                            Icon(painterResource(icon),null,Modifier.align(Alignment.TopCenter).padding(top=8.dp).size(25.dp),tint=ink)
                        }
                        Text(stringResource(label),modifier=Modifier.align(Alignment.BottomCenter).padding(start=1.dp,end=1.dp,bottom=11.dp),
                            maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelSmall,
                            textAlign=androidx.compose.ui.text.style.TextAlign.Center,color=ink)
                        if(selected)Box(Modifier.align(Alignment.BottomCenter).padding(bottom=3.dp)
                            .size(width=14.dp,height=2.dp).background(colors.primary,RoundedCornerShape(2.dp)))
                    }
                }
            }
        }
    }
}
