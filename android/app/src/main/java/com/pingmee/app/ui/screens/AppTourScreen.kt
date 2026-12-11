package com.pingmee.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pingmee.app.R
import com.pingmee.app.ui.NativeRoot

private data class TourStep(
    @DrawableRes val icon: Int,
    @StringRes val title: Int,
    @StringRes val description: Int,
    @StringRes val action: Int,
    val cues: List<Int>
)

private val tourSteps = listOf(
    TourStep(R.drawable.pm_nav_home_outline, R.string.pm_nav_home, R.string.pm_review_task_time,
        R.string.pm_add_reminder, listOf(R.string.pm_home_next, R.string.pm_home_schedule)),
    TourStep(R.drawable.ic_pingmee_mic, R.string.pm_speak, R.string.pm_tour_speak,
        R.string.pm_speak, listOf(R.string.pm_start_listening, R.string.pm_review_reminder)),
    TourStep(R.drawable.pm_nav_planner_approved, R.string.pm_planner, R.string.pm_planner_subtitle,
        R.string.pm_planner, listOf(R.string.pm_events, R.string.pm_home_birthdays))
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable fun AppTourScreen(model: NativeRoot.Model, close: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val current = tourSteps[step]
    val colors = MaterialTheme.colorScheme
    val last = step == tourSteps.lastIndex
    val tryStep: () -> Unit = when (step) {
        0 -> { { model.beginEditor() } }
        1 -> model::openVoice
        else -> { { model.openRoute("planner") } }
    }

    BackHandler(enabled = step > 0) { step-- }
    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = { PingMeePageHeading(stringResource(R.string.pm_app_tour)) },
                actions = {
                    TextButton(onClick = close, modifier = Modifier.testTag("pingmee:tour:close")) {
                        Text(stringResource(R.string.pm_close))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background)
            )
        }
    ) { insets ->
        Box(Modifier.padding(insets).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 460.dp).fillMaxWidth().fillMaxHeight()
                    .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(15.dp)
            ) {
                Text(stringResource(R.string.pm_tour_step, step + 1, tourSteps.size),
                    color = colors.primary, style = MaterialTheme.typography.labelLarge)
                LinearProgressIndicator(
                    progress = { (step + 1f) / tourSteps.size },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    trackColor = colors.primaryContainer
                )

                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = colors.surface,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth().testTag("pingmee:tour:step:$step")
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            Modifier.fillMaxWidth().height(116.dp).background(
                                Brush.linearGradient(listOf(colors.primaryContainer, colors.surfaceVariant)),
                                RoundedCornerShape(18.dp)
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(shape = CircleShape, color = colors.surface, tonalElevation = 2.dp) {
                                Icon(
                                    painterResource(current.icon), null,
                                    Modifier.padding(16.dp).size(36.dp), tint = colors.primary
                                )
                            }
                        }
                        Text(stringResource(current.title), fontFamily = homeTitle,
                            color = colors.onSurface, textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.headlineMedium)
                        Text(stringResource(current.description), color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            current.cues.forEach { cue ->
                                Surface(shape = CircleShape, color = colors.surfaceVariant) {
                                    Text(stringResource(cue), Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                        OutlinedButton(onClick = tryStep) { Text(stringResource(current.action)) }
                    }
                }

                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Button(
                        onClick = { if (last) close() else step++ },
                        modifier = Modifier.fillMaxWidth().testTag("pingmee:tour:next")
                    ) {
                        Text(stringResource(if (last) R.string.pm_open_pingmee else R.string.pm_next_step))
                    }
                    if (step > 0) TextButton(
                        onClick = { step-- },
                        modifier = Modifier.align(Alignment.CenterHorizontally).testTag("pingmee:tour:back")
                    ) { Text(stringResource(R.string.pm_back)) }
                }
            }
        }
    }
}
