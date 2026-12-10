package com.pingmee.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pingmee.app.R
import com.pingmee.app.ui.NativeRoot

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun AppTourScreen(model:NativeRoot.Model,close:()->Unit){
    val steps=listOf(
        R.string.pm_speak to R.string.pm_tour_speak,
        R.string.pm_planner to R.string.pm_tour_planner,
        R.string.pm_family to R.string.pm_tour_family
    )
    var step by rememberSaveable { mutableIntStateOf(0) }
    val (title,description)=steps[step]
    Scaffold(topBar={TopAppBar(title={Text(stringResource(R.string.pm_app_tour))},actions={
        TextButton(onClick=close){Text(stringResource(R.string.pm_close))}
    })}){insets->
        Column(Modifier.padding(insets).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement=Arrangement.spacedBy(16.dp)){
            LinearProgressIndicator(progress={ (step+1).toFloat()/steps.size },modifier=Modifier.fillMaxWidth())
            Text(stringResource(R.string.pm_tour_step,step+1,steps.size),style=MaterialTheme.typography.labelLarge)
            ElevatedCard(Modifier.fillMaxWidth()){
                Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                    Text(stringResource(title),style=MaterialTheme.typography.headlineMedium)
                    Text(stringResource(description),style=MaterialTheme.typography.bodyLarge)
                    when(step){
                        0 -> {
                            Button(onClick=model::openVoice){Text(stringResource(R.string.pm_speak))}
                            TextButton(onClick={model.beginEditor()}){Text(stringResource(R.string.pm_add_reminder))}
                        }
                        1 -> OutlinedButton(onClick={model.openRoute("planner")}){Text(stringResource(R.string.pm_planner))}
                        2 -> OutlinedButton(onClick={model.openRoute("family")}){Text(stringResource(R.string.pm_family))}
                    }
                }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                TextButton(onClick={step--},enabled=step>0){Text(stringResource(R.string.pm_back))}
                Button(onClick={if(step==steps.lastIndex)close() else step++}){
                    Text(stringResource(if(step==steps.lastIndex)R.string.pm_done else R.string.pm_next_step))
                }
            }
        }
    }
}
