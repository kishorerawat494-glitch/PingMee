package com.pingmee.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pingmee.app.R
import com.pingmee.app.ui.NativeRoot
import com.pingmee.app.ui.data.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun RescheduleScreen(scope:AccountScope?,model:NativeRoot.Model,back:()->Unit)=key(scope){
    val prefs by model.prefs.collectAsStateWithLifecycle()
    val palette=pingMeePalette(prefs.dark)
    val state by model.rescheduling.collectAsStateWithLifecycle()
    val actions by model.busyActions.collectAsStateWithLifecycle()
    fun busy(offer:RescheduleOffer)=actions.any{it.group=="reschedule"&&(it.id.isEmpty()||it.id==offer.id.toString())}
    val visible=state.takeIf{it.scope==scope}
    val context=LocalContext.current
    var review by remember { mutableStateOf<RescheduleOffer?>(null) }
    LaunchedEffect(scope){model.findSuggestions(scope)}
    Scaffold(containerColor=palette.top,topBar={TopAppBar(colors=TopAppBarDefaults.topAppBarColors(containerColor=palette.top,titleContentColor=palette.ink),title={PingMeePageHeading(stringResource(R.string.pm_reschedule),color=palette.ink)},navigationIcon={
        TextButton(onClick=back){Text(stringResource(R.string.pm_back))}
    },actions={TextButton(onClick={model.findSuggestions(scope)},enabled=visible?.loading!=true){Text(stringResource(R.string.pm_refresh))}})}){padding->
        LazyColumn(Modifier.padding(padding).fillMaxSize(),contentPadding=PaddingValues(16.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)){
            if(visible==null||visible.loading)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
            else if(visible.failed)item{Text(stringResource(R.string.pm_action_unavailable_refresh_and_try_again))}
            else if(visible.offers.isEmpty())item{Text(stringResource(R.string.pm_no_reschedule_suggestions))}
            items(visible?.offers.orEmpty(),key={it.id}){offer->
                Card(onClick={review=offer},enabled=!busy(offer),modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp),
                    colors=CardDefaults.cardColors(containerColor=palette.paper),elevation=CardDefaults.cardElevation(defaultElevation=1.dp)){
                    Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                        Text(offer.title,style=MaterialTheme.typography.titleMedium,color=palette.ink)
                        Text(ReminderRepository.dueText(context,offer.currentDue,offer.fromZone),color=palette.quiet)
                        HomeMetaPill(stringResource(R.string.pm_new_1_s,ReminderRepository.dueText(context,offer.proposedDue,offer.zone)),palette)
                        if(busy(offer))LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
    val offer=review
    if(offer!=null&&scope!=null)AlertDialog(onDismissRequest={review=null},title={Text(offer.title)},text={
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            HomeMetaPill(stringResource(R.string.pm_new_1_s,ReminderRepository.dueText(context,offer.proposedDue,offer.zone)),palette)
            if(offer.repeat!="Once")Text(stringResource(R.string.pm_reschedule_repeat_warning))
        }
    },confirmButton={TextButton(enabled=!busy(offer),onClick={review=null;model.applySuggestion(scope,offer)}){Text(stringResource(R.string.pm_reschedule))}},
    dismissButton={TextButton(onClick={review=null}){Text(stringResource(R.string.pm_keep))}})
}
