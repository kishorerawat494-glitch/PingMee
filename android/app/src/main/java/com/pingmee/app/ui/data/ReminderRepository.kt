package com.pingmee.app.ui.data

import com.pingmee.app.R

import android.content.Context
import com.pingmee.app.feature.auth.AuthGateway
import com.pingmee.app.feature.family.alarm.FamilyPushSettings
import com.pingmee.app.feature.family.data.FamilyGateway
import com.pingmee.app.feature.reminder.alarm.AlarmMode
import com.pingmee.app.feature.reminder.alarm.AlertEngine
import com.pingmee.app.feature.reminder.data.ReminderStore
import com.pingmee.app.feature.reminder.data.Ws08SchedulePolicy
import com.pingmee.app.feature.reminder.model.ReminderOrder
import com.pingmee.app.feature.reminder.model.ReminderWireRules
import com.pingmee.app.feature.reminder.data.PersonalAlarmMetadata
import com.pingmee.app.feature.voice.StructuredVoicePlan
import org.json.JSONArray
import org.json.JSONObject
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.UUID

data class AccountScope(val owner: String, val binding: String)
data class NativeTask(val id: Long, val rev: Int, val title: String, val due: Long, val status: String,
                      val repeat: String, val priority: String, val category: String, val notes: String,
                      val eventType: String, val alarm: Boolean, val anchor:Long, val zone:ZoneId, val advanceDays:Int)
data class TaskEditor(val existing: NativeTask? = null, val title: String = existing?.title.orEmpty(),
                      val notes: String = existing?.notes.orEmpty(),
                      val day: LocalDate = existing?.let { editorTime(it).toLocalDate() }
                          ?: ZonedDateTime.now().plusHours(1).toLocalDate(),
                      val time: LocalTime = existing?.let { editorTime(it).toLocalTime() }
                          ?: ZonedDateTime.now().plusHours(1).toLocalTime().withSecond(0).withNano(0),
                      val repeat: String = existing?.repeat ?: "Once", val priority: String = existing?.priority ?: "Normal",
                      val category: String = existing?.category ?: "Personal", val alarm: Boolean = existing?.alarm ?: true,
                      val eventType:String = existing?.eventType.orEmpty(), val advanceDays:Int = existing?.advanceDays ?: 0,
                      val member: Member? = null, val requestId: String = UUID.randomUUID().toString())
private fun editorTime(task:NativeTask):ZonedDateTime =
    if(task.eventType.isNotEmpty()) Instant.ofEpochMilli(task.anchor).atZone(task.zone)
    else Instant.ofEpochMilli(task.due).atZone(ZoneId.systemDefault())
data class VoiceEdit(val title:String,val date:LocalDate,val time:LocalTime)
data class Family(val id: String, val label: String, val owned: Boolean)
data class Member(val groupId: String, val id: String, val name: String, val canAssign: Boolean, val canSendToMe: Boolean)
data class RescheduleOffer(val id:Long,val title:String,val currentDue:Long,val fromZone:ZoneId,val proposedDue:Long,
                           val zone:ZoneId,val scheduleVersion:String,val repeat:String)
data class SharedReminder(val id: String, val taskKey: String, val title: String, val notes: String,
                          val due: Instant?, val direction: String, val revision: Int, val status:String, val delivery:String, val timezone:ZoneId?, val scheduleMode:String="")
data class AppData(val scope: AccountScope, val tasks: List<NativeTask>, val signedIn: Boolean, val configured: Boolean,
                   val email: String, val familyPushAvailable: Boolean, val familyPush: FamilyPushSettings.Status,
                   val exactAlarms: Boolean, val notifications: Boolean, val profile: ProfileDetails = ProfileDetails(),
                   val fullScreenAlarms: Boolean = true)

class ReminderRepository(context: Context, private val auth: AuthGateway) {
    private val app = context.applicationContext
    private fun get(id:Int)=com.pingmee.app.ui.AppLocale.context(app).getString(id)
    private fun scope() = AccountScope(auth.utilityOwner(), auth.utilitySessionLeaseV3())
    private fun current(s: AccountScope) = auth.localActionCurrent(s.owner, s.binding)
    private fun verify(s: AccountScope) { check(current(s)) { get(R.string.pm_account_changed_reopen_this_screen) } }
    fun load(): AppData {
        val s = scope()
        val status = auth.status()
        val rows = if (current(s)) ReminderStore(app,s.owner,s.binding).use { db ->
            db.all().map { NativeTask(it.id(),it.rev(),it.title(),it.due(),it.state(),it.repeat,ReminderWireRules.storedPriority(it.priority),it.category,it.notes,it.eventType,it.alarm.alarm(),it.anchor,safeZoneId(it.zone),it.advanceDays) }
        } else emptyList()
        val profile = if (status.optBoolean("signedIn")) ProfileDetails.fromJson(auth.signedInProfileDetails(s.owner,s.binding)) else ProfileDetails()
        check(s==scope()) { get(R.string.pm_account_changed_refreshing_tasks) }
        return AppData(s,rows,status.optBoolean("signedIn"),auth.configured(),status.optString("email"),
            FamilyPushSettings.available(app),FamilyPushSettings.registrationStatus(app,auth.familyOwner()),AlertEngine.exact(app),AlertEngine.allowed(app),profile,AlarmMode.fullScreenAllowed(app))
    }
    fun save(s: AccountScope, d: TaskEditor): String {
        verify(s)
        val title=d.title.trim(); val zone=ZoneId.systemDefault()
        require(title.isNotBlank()&&title.length<=120) { get(R.string.pm_enter_a_title_of_up_to_120_characters) }
        require(d.notes.length<=1000) { get(R.string.pm_notes_can_contain_up_to_1_000_characters) }
        require(d.repeat in repeats&&d.priority in priorities&&d.category in categories)
        if(d.eventType.isNotEmpty())return saveEvent(s,d,title)
        val due=try { StructuredVoicePlan.resolve(d.day,d.time,zone,Instant.now()) }
            catch(e:Exception){throw IllegalArgumentException(get(R.string.pm_pick_a_future_date_and_an_unambiguous_local_time))}
        if(d.member!=null){
            require(d.existing==null&&d.repeat=="Once") { get(R.string.pm_family_assignments_support_a_new_one_time_reminder) }
            require(d.member.canAssign)
            familyCall(s,"assign",JSONObject().put("group_id",d.member.groupId).put("member_id",d.member.id)
                .put("id",d.requestId).put("title",title).put("notes",d.notes).put("kind","reminder")
                .put("due_at",Instant.ofEpochMilli(due).toString()).put("time_zone",zone.id))
            return com.pingmee.app.ui.AppLocale.context(app).getString(R.string.pm_assigned_to_1_s,d.member.name)
        }
        return ReminderStore(app,s.owner,s.binding).use { store ->
            val key=ReminderOrder.key(due,title,d.category)
            require(store.voiceSnapshot(s.owner).none{it.id()!=d.existing?.id&&it.state()!="done"&&ReminderOrder.key(it.due(),it.title(),it.category)==key}) {
                get(R.string.pm_that_reminder_already_exists)
            }
            val original=d.existing?.let { selected ->
                val row=store.get(selected.id)
                check(row!=null&&row.rev()==selected.rev&&row.eventType.isEmpty()) { get(R.string.pm_this_reminder_changed_reopen_it) }
                row
            }
            verify(s)
            val id=if(original==null)store.addAssistantReminder(s.owner,title,due,due,d.repeat,zone.id,d.priority,d.category,"",0,d.notes,
                com.pingmee.app.feature.reminder.data.PersonalAlarmMetadata(d.alarm,false,false,true,0L,0L)){current(s)}
            else {
                val keep=d.repeat!="Once"&&d.repeat==original.repeat&&due==original.due()
                val old=original.alarm
                val metadata=PersonalAlarmMetadata(d.alarm,d.alarm&&old.voice(),d.alarm&&old.spokenType(),old.fullScreen(),0L,0L)
                check(store.editWithAlarm(original,s.owner,s.binding,title,due,if(keep)original.anchor else due,d.repeat,
                    if(keep)safeZoneId(original.zone).id else zone.id,d.priority,d.category,"",0,d.notes,metadata)){
                    get(R.string.pm_this_reminder_changed_reopen_it)
                }
                original.id()
            }
            verify(s)
            if(original!=null){
                try{AlertEngine.clear(app,id)}catch(cleanup:RuntimeException){
                    android.util.Log.w("PingMeeAlerts","Prior alert cleanup failed; scheduling replacement")
                }
            }
            val alarm=AlertEngine.schedule(app,store.get(id))
            when(alarm){"inexact"->get(R.string.pm_saved_android_may_deliver_the_alert_later)
                "blocked","failed"->get(R.string.pm_saved_enable_alerts_or_check_android_permissions);else->get(R.string.pm_reminder_saved)}
        }
    }
    private fun saveEvent(s:AccountScope,d:TaskEditor,title:String):String {
        require(d.eventType in eventTypes&&d.advanceDays in eventAdvance&&d.repeat in listOf("Once","Yearly")&&d.member==null)
        val repeat=if(EventDefaults.requiresYearly(d.eventType)) "Yearly" else d.repeat
        return ReminderStore(app,s.owner,s.binding).use { store ->
            val previous=d.existing?.let { selected ->
                val row=store.get(selected.id)
                check(row!=null&&row.rev()==selected.rev&&row.eventType.isNotEmpty()&&row.state()!="done"){
                    get(R.string.pm_this_reminder_changed_reopen_it)
                }
                row
            }
            val local=d.day.atTime(d.time)
            val oldZone=previous?.let{safeZoneId(it.zone)}
            val zone=if(previous!=null&&oldZone!=null&&com.pingmee.app.feature.reminder.data.PlanRules.sameWallTime(previous.anchor,oldZone.id,local))
                oldZone else ZoneId.systemDefault()
            val offsets=zone.rules.getValidOffsets(local)
            require(offsets.size==1){get(R.string.pm_pick_a_future_date_and_an_unambiguous_local_time)}
            val anchor=local.atOffset(offsets.single()).toInstant().toEpochMilli()
            val now=System.currentTimeMillis()
            val due=com.pingmee.app.feature.reminder.data.PlanRules.eventAlert(anchor,d.advanceDays,zone.id,now,repeat=="Yearly")
            require(due>now){get(R.string.pm_pick_a_future_date_and_an_unambiguous_local_time)}
            verify(s)
            val id=if(previous==null)store.addAssistantReminder(s.owner,title,due,anchor,repeat,zone.id,"Normal","Personal",d.eventType,d.advanceDays,d.notes,
                com.pingmee.app.feature.reminder.data.PersonalAlarmMetadata(false,false,false,true,0L,0L)){current(s)}
            else {
                check(store.editWithAlarm(previous,s.owner,s.binding,title,due,anchor,repeat,zone.id,"Normal","Personal",d.eventType,d.advanceDays,d.notes,PersonalAlarmMetadata(false,false,false,true,0,0))){
                    get(R.string.pm_this_reminder_changed_reopen_it)
                }
                verify(s)
                AlertEngine.clear(app,previous.id())
                previous.id()
            }
            verify(s)
            when(AlertEngine.schedule(app,store.get(id))) {
                "inexact"->get(R.string.pm_saved_android_may_deliver_the_alert_later)
                "blocked","failed"->get(R.string.pm_saved_enable_alerts_or_check_android_permissions)
                else->get(R.string.pm_event_saved)
            }
        }
    }
    private fun slotRows(rows:List<ReminderStore.Reminder>)=rows.map{
        Ws08SchedulePolicy.Row(it.id(),it.due(),it.anchor,it.repeat,safeZoneId(it.zone).id,it.state(),it.eventType,it.advanceDays)
    }
    fun suggestions(s:AccountScope):List<RescheduleOffer>{
        verify(s)
        val now=System.currentTimeMillis()
        val zone=ZoneId.systemDefault()
        return ReminderStore(app,s.owner,s.binding).use{db ->
            val snapshot=db.all()
            val version=ReminderStore.scheduleVersion(snapshot)
            val rows=slotRows(snapshot)
            val until=now+14*86_400_000L
            val start=Instant.ofEpochMilli(now).atZone(zone).toLocalDateTime().withSecond(0).withNano(0)
            val first=start.plusMinutes((15-start.minute%15).toLong())
            val eligible=snapshot.asSequence().filter{it.eventType.isEmpty()&&it.state()!="done"&&it.due()<=until}
                .sortedBy{it.due()}.filter{it.due()<=now||!Ws08SchedulePolicy.available(it.id(),it.due(),it.anchor,it.repeat,safeZoneId(it.zone).id,rows,now)}.take(8)
            val result=eligible.mapNotNull{item ->
                var local=maxOf(first,Instant.ofEpochMilli(item.due()).atZone(zone).toLocalDateTime()
                    .withSecond(0).withNano(0).let{it.plusMinutes((15-it.minute%15).toLong())})
                var proposed:Long?=null
                // 14 calendar days on a quarter-hour grid, capped independently of recurrence.
                for(step in 0 until 14*96){
                        val offset=zone.rules.getValidOffsets(local).singleOrNull()
                        val displayHour=local.toLocalTime()
                        if(offset!=null&&displayHour>=LocalTime.of(8,0)&&displayHour<=LocalTime.of(20,30)){
                            val instant=local.atOffset(offset).toInstant().toEpochMilli()
                            if(instant>until)break
                            if(Ws08SchedulePolicy.available(item.id(),instant,instant,item.repeat,zone.id,rows,now)){proposed=instant;break}
                        }
                        local=local.plusMinutes(15)
                }
                proposed?.let{RescheduleOffer(item.id(),item.title(),item.due(),safeZoneId(item.zone),it,zone,version,item.repeat)}
            }.toList()
            verify(s);result
        }
    }
    fun applySuggestion(s:AccountScope,offer:RescheduleOffer):String{
        verify(s)
        return ReminderStore(app,s.owner,s.binding).use{db ->
            val row=db.get(offer.id)
            check(row!=null&&row.eventType.isEmpty()&&row.state()!="done"&&
                offer.zone==ZoneId.systemDefault()&&db.rescheduleVerified(row,s.owner,s.binding,offer.scheduleVersion,
                    row.title(),offer.proposedDue,offer.proposedDue,row.repeat,offer.zone.id,ReminderWireRules.storedPriority(row.priority),row.category,row.eventType,
                    row.advanceDays,row.notes)){get(R.string.pm_reminder_changed_refresh_and_try_again)}
            verify(s)
            AlertEngine.clear(app,offer.id)
            when(AlertEngine.schedule(app,db.get(offer.id))){
                "inexact"->get(R.string.pm_saved_android_may_deliver_the_alert_later)
                "blocked","failed"->get(R.string.pm_saved_enable_alerts_or_check_android_permissions)
                else->get(R.string.pm_reminder_saved)
            }
        }
    }
    internal data class CompletionReceipt(val scope:AccountScope, val before:ReminderStore.Reminder, val after:ReminderStore.Reminder)
    internal fun completeForUndo(s:AccountScope,item:NativeTask):CompletionReceipt{
        verify(s)
        return ReminderStore(app,s.owner,s.binding).use { store ->
            val original=store.get(item.id)
            check(original!=null&&original.rev()==item.rev&&original.state()!="done") { get(R.string.pm_reminder_changed_refresh_and_try_again) }
            val now=System.currentTimeMillis()
            val next=if(original.repeat=="Once")original.due() else AlertEngine.nextAfter(original,maxOf(now,original.due()))
            check(store.completeExplicit(original,s.binding,next,now)){get(R.string.pm_reminder_changed)}
            val updated=store.get(item.id)
            check(updated!=null&&updated.rev()==original.rev()+1){get(R.string.pm_reminder_changed_refresh_and_try_again)}
            AlertEngine.clear(app,original.id())
            if(updated.state()!="done")AlertEngine.schedule(app,updated)
            CompletionReceipt(s,original,updated)
        }
    }
    internal fun undoCompletion(receipt:CompletionReceipt):String {
        val s=receipt.scope
        verify(s)
        return ReminderStore(app,s.owner,s.binding).use { store ->
            check(store.undoExplicitCompletion(receipt.before,receipt.after,s.binding)){get(R.string.pm_reminder_changed)}
            AlertEngine.clear(app,receipt.before.id())
            AlertEngine.schedule(app,store.get(receipt.before.id()))
            get(R.string.pm_saved)
        }
    }
    fun act(s:AccountScope, item:NativeTask, action:String): String {
        verify(s)
        return ReminderStore(app,s.owner,s.binding).use { store ->
            val r=store.get(item.id)
            check(r!=null&&r.rev()==item.rev&&r.state()!="done") { get(R.string.pm_reminder_changed_refresh_and_try_again) }
            verify(s)
            val now=System.currentTimeMillis()
            when(action){
                "complete"-> {
                    val next=if(r.repeat=="Once")r.due() else AlertEngine.nextAfter(r,maxOf(now,r.due()))
                    check(store.completeExplicit(r,s.binding,next,now)){get(R.string.pm_reminder_changed)}
                    AlertEngine.clear(app,r.id());if(r.repeat!="Once")AlertEngine.schedule(app,store.get(r.id()))
                    get(R.string.pm_marked_done)
                }
                "snooze"-> {
                    require(r.eventType.isEmpty()){get(R.string.pm_only_reminders_can_be_snoozed)}
                    val due=now+5*60_000
                    val ok=if(r.state()=="notified")store.snooze(r,due) else
                       store.edit(r,r.title(),due,r.anchor,r.repeat,r.zone,r.priority,r.category,r.eventType,r.advanceDays,r.notes)
                    check(ok){get(R.string.pm_reminder_changed)}
                    AlertEngine.clear(app,r.id());AlertEngine.schedule(app,store.get(r.id()));get(R.string.pm_snoozed_for_5_minutes)
                }
                "delete"-> {
                    check(store.delete(r)){get(R.string.pm_reminder_changed)};AlarmMode.select(app,r.id(),false)
                    AlertEngine.clear(app,r.id());get(R.string.pm_reminder_deleted)
                }
                else->error(get(R.string.pm_unsupported_action))
            }
        }
    }
    private fun familyCall(s:AccountScope, action:String, args:JSONObject=JSONObject()): Any? {
        verify(s)
        check(auth.status().optBoolean("signedIn")){get(R.string.pm_sign_in_to_use_family)}
        val owner=auth.familyOwner(); val binding=auth.sessionBinding()
        check(owner==s.owner&&owner.isNotBlank()){get(R.string.pm_account_changed)}
        val result=FamilyGateway(auth,true,owner,binding).call(action,args)
        verify(s);return result
    }
    private fun array(x:Any?):List<JSONObject>{
        val a=x as? JSONArray ?: throw IllegalStateException(get(R.string.pm_family_response_unavailable))
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    }
    private fun familyMediaGateway(scope: AccountScope): FamilyGateway {
        verify(scope)
        val binding = auth.sessionBinding()
        check(auth.localActionCurrent(scope.owner, scope.binding) && auth.familyOwner() == scope.owner) {
            get(R.string.pm_account_changed)
        }
        return FamilyGateway(auth, true, scope.owner, binding)
    }

    fun familyMedia(scope: AccountScope, groupId: String, memberId: String?): ByteArray? {
        val gateway = familyMediaGateway(scope)
        val result = if (memberId == null) gateway.cover(groupId) else gateway.avatar(memberId)
        verify(scope)
        return result
    }

    fun writeFamilyCover(scope: AccountScope, group: Family, source: android.net.Uri?): String {
        require(group.owned)
        val gateway = familyMediaGateway(scope)
        if (source == null) gateway.removeCover(group.id)
        else {
            val webp = try {
                com.pingmee.app.feature.profile.ProfilePhoto.familyCoverWebP(app.contentResolver, source, app.cacheDir)
            } catch (e: com.pingmee.app.feature.profile.ProfilePhoto.PreparationError) {
                return get(R.string.pm_family_photo_invalid)
            }
            verify(scope)
            gateway.replaceCover(group.id, webp)
        }
        verify(scope)
        return get(if (source == null) R.string.pm_family_photo_removed else R.string.pm_family_photo_saved)
    }
    fun families(s:AccountScope)=array(familyCall(s,"list_groups")).map{Family(it.optString("id"),it.optString("label"),it.optBoolean("owner"))}.filter{it.id.isNotBlank()}
    fun shared(s:AccountScope)=array(familyCall(s,"list_tasks")).map { sharedRow(it) }
    fun currentShared(s:AccountScope,r:SharedReminder):SharedReminder? =
        array(familyCall(s,"get_task",JSONObject().put("id",r.id).put("task_key",r.taskKey)))
            .map { sharedRow(it) }.firstOrNull{it.id==r.id&&it.taskKey==r.taskKey}
    fun familyReminderInfo(s:AccountScope,r:SharedReminder):String {
        val data=familyCall(s,"task_info",JSONObject().put("id",r.id).put("task_key",r.taskKey)) as? JSONObject
        return data?.optString("set_by").orEmpty()
    }
    fun sharedAction(s:AccountScope,r:SharedReminder,action:String,day:LocalDate?=null,time:LocalTime?=null,title:String?=null,notes:String?=null){
        require(r.status=="active"&&r.revision>0)
        require(when(action){"done","decline"->r.direction=="received";"cancel","reschedule","edit"->r.direction=="sent";else->false})
        val p=JSONObject().put("id",r.id).put("task_key",r.taskKey).put("revision",r.revision)
        if(action=="reschedule"){
            requireNotNull(r.due);requireNotNull(r.timezone)
            val zone=ZoneId.systemDefault();requireNotNull(day);requireNotNull(time)
            val due=StructuredVoicePlan.resolve(day,time,zone,Instant.now())
            p.put("due_at",Instant.ofEpochMilli(due).toString()).put("time_zone",zone.id)
        }
        if(action=="edit"){
            val text=title?.trim().orEmpty()
            require(text.isNotBlank()&&text.length<=120&&notes!=null&&notes.length<=1000)
            p.put("title",text).put("notes",notes)
        }
        val result=familyCall(s,action,p) as? JSONObject
        check(result?.opt("applied")==true){get(R.string.pm_reminder_changed_refresh_and_try_again)}
    }
    fun leaveFamily(s:AccountScope,g:Family){require(!g.owned);familyCall(s,"leave",JSONObject().put("group_id",g.id))}
    fun removeMember(s:AccountScope,g:Family,m:Member){require(g.owned&&g.id==m.groupId);familyCall(s,"remove_member",JSONObject().put("group_id",g.id).put("member_id",m.id))}
    fun members(s:AccountScope,group:Family)=array(familyCall(s,"members",JSONObject().put("group_id",group.id))).map{
        Member(group.id,it.optString("id"),it.optString("display_name"),it.optBoolean("i_can_assign"),it.optBoolean("can_assign_to_me"))
    }
    fun createFamily(s:AccountScope,label:String){
        require(label.trim().length in 1..80){get(R.string.pm_enter_a_family_name)}
        familyCall(s,"create_group",JSONObject().put("label",label.trim()))
    }
    fun joinFamily(s:AccountScope,code:String){
        val token=code.trim().uppercase()
        require(token.matches(Regex("[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{8}"))){get(R.string.pm_enter_the_8_character_family_code)}
        val r=familyCall(s,"join_code",JSONObject().put("token",token)) as? JSONObject
        check(r?.optBoolean("ok")==true){get(R.string.pm_could_not_join_check_the_code_and_try_again)}
    }
    fun familyCode(s:AccountScope,g:Family,rotate:Boolean):String{
        require(g.owned)
        val r=familyCall(s,if(rotate)"rotate_code" else "code",JSONObject().put("group_id",g.id)) as? JSONObject
        val code=r?.optString("token").orEmpty()
        check(code.matches(Regex("[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{8}"))){get(R.string.pm_family_code_is_unavailable)}
        return code
    }
    fun memberPermission(s:AccountScope,m:Member,allow:Boolean){
        familyCall(s,if(allow)"allow" else "revoke",JSONObject().put("group_id",m.groupId).put("member_id",m.id))
    }
    companion object {
        private val MIN_SHARED_DATE=Instant.parse("1900-01-01T00:00:00Z")
        private val MAX_SHARED_DATE=Instant.parse("2100-12-31T23:59:59Z")
        fun sharedRow(r:JSONObject)=SharedReminder(r.optString("id"),r.optString("task_key"),r.optString("title"),r.optString("notes"),
            ReminderWireRules.instantOrNull(r.optString("due_at"))?.takeIf{it>=MIN_SHARED_DATE&&it<=MAX_SHARED_DATE},r.optString("direction"),r.optInt("revision"),r.optString("status"),r.optString("delivery"),
            ReminderWireRules.zoneOrNull(r.optString("time_zone")),r.optString("schedule_mode"))
        fun safeZoneId(raw:String?):ZoneId=ReminderWireRules.storedZone(raw)
        val eventTypes=listOf("Event","Birthday","Anniversary","Other")
        val eventAdvance=listOf(0,1,3,7)
        val repeats=listOf("Once","Daily","Weekly","Monthly","Yearly")
        val priorities=ReminderWireRules.PRIORITIES
        val categories=listOf("Personal","Work","Health","Study","Bills","Other")
        fun dateText(context:Context, date:LocalDate):String = DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)
            .withLocale(com.pingmee.app.ui.AppLocale.locale(context)).format(date)
        fun timeText(context:Context, time:LocalTime):String {
            val localized=com.pingmee.app.ui.AppLocale.context(context)
            val locale=com.pingmee.app.ui.AppLocale.locale(localized)
            val skeleton=if(android.text.format.DateFormat.is24HourFormat(localized))"Hm" else "hm"
            return DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale,skeleton),locale).format(time)
        }
        fun dueText(context:Context,due:Long,zone:ZoneId=ZoneId.systemDefault()):String {
            val date=Instant.ofEpochMilli(due).atZone(zone)
            val weekday=date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT,com.pingmee.app.ui.AppLocale.locale(context))
            return weekday+", "+dateText(context,date.toLocalDate())+" · "+timeText(context,date.toLocalTime())
        }
    }
}
