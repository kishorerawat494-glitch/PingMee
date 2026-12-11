package com.pingmee.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalConfiguration
import java.text.NumberFormat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pingmee.app.R
import com.pingmee.app.ui.NativeRoot
import com.pingmee.app.ui.data.AccountScope
import com.pingmee.app.ui.data.TodoItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun TodoScreen(scope:AccountScope?,model:NativeRoot.Model,back:()->Unit)=key(scope){
    val status by model.todos.collectAsStateWithLifecycle()
    var text by remember { mutableStateOf("") }
    var remove by remember { mutableStateOf<TodoItem?>(null) }
    var showDone by remember { mutableStateOf(false) }
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val screen=status.takeIf{it.scope==scope}
    LaunchedEffect(scope){model.loadTodos(scope)}
    Scaffold(containerColor=MaterialTheme.colorScheme.background, topBar={
        UtilityReviewHeader(R.string.pm_todo_list, R.drawable.pm_nav_todos, back)
    }){padding->
        Column(Modifier.padding(padding).fillMaxSize().imePadding().padding(horizontal=16.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)){
            if(scope==null)Text(stringResource(R.string.pm_utility_sign_in))
            else if(screen==null||screen.busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            screen?.error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
            val snapshot=screen?.snapshot
            if(scope!=null&&screen!=null&&!screen.busy&&snapshot==null){
                TextButton(onClick={model.loadTodos(scope)}){Text(stringResource(R.string.pm_refresh))}
            }
            if(screen!=null&&snapshot!=null&&scope!=null){
                val done = remember(snapshot.rows) { snapshot.rows.count(TodoItem::done) }
                val open = snapshot.rows.size - done
                Row(horizontalArrangement=Arrangement.spacedBy(7.dp)){
                    FilterChip(!showDone,{showDone=false},label={Text(stringResource(R.string.pm_nav_tasks) + " · " + numbers.format(open))})
                    FilterChip(showDone,{showDone=true},label={Text(stringResource(R.string.pm_done) + " · " + numbers.format(done))})
                }
                val shown = remember(snapshot.rows, showDone) { snapshot.rows.filter { it.done == showDone } }
                LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(bottom=12.dp)){
                    if(shown.isEmpty())item{Text(stringResource(R.string.pm_no_todos))}
                    items(shown,key={it.id}){row->
                        UtilityReviewCard {
                            Row(Modifier.fillMaxWidth().padding(end=8.dp),verticalAlignment=Alignment.CenterVertically){
                                Row(Modifier.weight(1f)
                                    .toggleable(row.done,enabled=!screen.busy,role=Role.Checkbox,onValueChange={model.changeTodo(scope,id=row.id)})
                                    .padding(12.dp),verticalAlignment=Alignment.CenterVertically){
                                    Checkbox(checked=row.done,onCheckedChange=null)
                                    Text(row.title,Modifier.padding(start=12.dp))
                                }
                                TextButton(onClick={remove=row},enabled=!screen.busy){Text(stringResource(R.string.pm_delete))}
                            }
                        }
                    }
                    if(snapshot.rows.isNotEmpty()) item {
                        UtilityReviewCard {
                            Column(Modifier.padding(12.dp), verticalArrangement=Arrangement.spacedBy(7.dp)){
                                Text(stringResource(R.string.pm_done) + " · " + numbers.format(done) + " / " + numbers.format(snapshot.rows.size),
                                    fontFamily=homeTitle,style=MaterialTheme.typography.titleSmall)
                                LinearProgressIndicator(progress={done.toFloat()/snapshot.rows.size},modifier=Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
                OutlinedTextField(value=text,onValueChange={if(it.length<=120)text=it},modifier=Modifier.fillMaxWidth(),
                    singleLine=true,label={Text(stringResource(R.string.pm_task_title))},enabled=!screen.busy)
                Button(onClick={model.changeTodo(scope,title=text,onApplied={text="";showDone=false})},
                    enabled=text.isNotBlank()&&!screen.busy,modifier=Modifier.fillMaxWidth()){
                    Text(stringResource(R.string.pm_add_todo))
                }
            }
        }
    }
    val row=remove
    if(row!=null&&scope!=null)AlertDialog(onDismissRequest={remove=null},title={Text(stringResource(R.string.pm_remove_1_s,row.title))},
        confirmButton={TextButton(onClick={model.changeTodo(scope,id=row.id,remove=true);remove=null}){Text(stringResource(R.string.pm_delete))}},
        dismissButton={TextButton(onClick={remove=null}){Text(stringResource(R.string.pm_keep))}})
}
