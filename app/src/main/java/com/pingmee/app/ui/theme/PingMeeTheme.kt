package com.pingmee.app.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import com.pingmee.app.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// White text and icons need a dark background in both themes.
internal val ActionGradient = Brush.horizontalGradient(listOf(Color(0xFF7734AC), Color(0xFF491860)))
internal val Plum = Color(0xFF47206B)
internal val AccentPurple = Color(0xFF6B3FA0)
internal val Lavender = Color(0xFFF1EAFA)
private val Light = lightColorScheme(
    surfaceContainer = Color(0xFFF3ECFC),
    surfaceContainerLow = Color(0xFFF7F2FD),
    surfaceContainerHighest = Color(0xFFECE2F9),
    secondaryContainer = Lavender,
    onSecondaryContainer = Plum,
    tertiaryContainer = Color(0xFFFFF2DC),
    onTertiaryContainer = Color(0xFF925A21),
    primary = Plum,
    onPrimary = Color.White,
    primaryContainer = Lavender,
    onPrimaryContainer = Plum,
    secondary = AccentPurple,
    onSecondary = Color.White,
    background = Color(0xFFF9F5FF),
    onBackground = Color(0xFF24113D),
    surface = Color.White,
    onSurface = Color(0xFF24113D),
    surfaceVariant = Color(0xFFF3ECFC),
    onSurfaceVariant = Color(0xFF645875),
    outlineVariant = Color(0xFFE6DCF2),
    error = Color(0xFFB1425C),
)
private val Dark = darkColorScheme(
    surfaceContainer = Color(0xFF261F34),
    surfaceContainerLow = Color(0xFF201A2C),
    surfaceContainerHighest = Color(0xFF322942),
    secondaryContainer = Color(0xFF3E295E),
    onSecondaryContainer = Color(0xFFE9DAFF),
    tertiaryContainer = Color(0xFF443323),
    onTertiaryContainer = Color(0xFFFFD090),
    primary = Color(0xFFD7C2FF),
    onPrimary = Color(0xFF2A1645),
    primaryContainer = Color(0xFF3D235C),
    onPrimaryContainer = Color(0xFFEBDFFF),
    secondary = Color(0xFFB995FF),
    onSecondary = Color(0xFF2A1645),
    background = Color(0xFF16121F),
    onBackground = Color(0xFFF5F0FF),
    surface = Color(0xFF221D2E),
    onSurface = Color(0xFFF5F0FF),
    surfaceVariant = Color(0xFF322942),
    onSurfaceVariant = Color(0xFFC8BED8),
    outlineVariant = Color(0xFF453A57),
    error = Color(0xFFFFB4C5),
)
internal val PingMeeFontFamily = FontFamily(
    Font(R.font.tinos_regular, FontWeight.Normal),
    Font(R.font.tinos_bold, FontWeight.Bold),
    Font(R.font.tinos_italic, FontWeight.Normal, FontStyle.Italic),
    Font(R.font.tinos_bold_italic, FontWeight.Bold, FontStyle.Italic)
)
@Composable fun PingMeeTheme(dark: Boolean = false, content: @Composable () -> Unit){
    // Bundled Tinos (SIL OFL 1.1) for editorial headings + card titles; SansSerif for metadata/controls.
    val t=Typography()
    val appTypography=t.copy(
        displayLarge=t.displayLarge.copy(fontFamily=PingMeeFontFamily),
        displayMedium=t.displayMedium.copy(fontFamily=PingMeeFontFamily),
        displaySmall=t.displaySmall.copy(fontFamily=PingMeeFontFamily),
        headlineLarge=t.headlineLarge.copy(fontFamily=PingMeeFontFamily,fontSize=30.sp,fontWeight=FontWeight.Bold,letterSpacing=(-0.35).sp),
        headlineMedium=t.headlineMedium.copy(fontFamily=PingMeeFontFamily,fontWeight=FontWeight.Bold),
        headlineSmall=t.headlineSmall.copy(fontFamily=PingMeeFontFamily,fontWeight=FontWeight.Bold),
        titleLarge=t.titleLarge.copy(fontFamily=PingMeeFontFamily,fontWeight=FontWeight.Bold),
        titleMedium=t.titleMedium.copy(fontFamily=PingMeeFontFamily,fontWeight=FontWeight.Bold,fontSize=18.sp,lineHeight=23.sp),
        titleSmall=t.titleSmall.copy(fontFamily=FontFamily.SansSerif,fontSize=15.sp,fontWeight=FontWeight.SemiBold),
        bodyLarge=t.bodyLarge.copy(fontFamily=FontFamily.SansSerif),
        bodyMedium=t.bodyMedium.copy(fontFamily=FontFamily.SansSerif),
        bodySmall=t.bodySmall.copy(fontFamily=FontFamily.SansSerif,fontSize=14.sp,lineHeight=20.sp),
        labelLarge=t.labelLarge.copy(fontFamily=FontFamily.SansSerif,fontWeight=FontWeight.SemiBold),
        labelMedium=t.labelMedium.copy(fontFamily=FontFamily.SansSerif),
        labelSmall=t.labelSmall.copy(fontFamily=FontFamily.SansSerif)
    )
    MaterialTheme(colorScheme=if(dark)Dark else Light,typography=appTypography,shapes=Shapes(small=RoundedCornerShape(12.dp),medium=RoundedCornerShape(18.dp),large=RoundedCornerShape(24.dp)),content=content)
}

@Composable
internal fun PingMeeBrandBar(
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    centered: Boolean = false,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (centered && onBack == null) Arrangement.Center else Arrangement.spacedBy(8.dp),
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                CatalogIcon(
                    PingMeeIcons.ArrowBack,
                    contentDescription = stringResource(R.string.auth_back),
                    tint = colors.onBackground,
                )
            }
        }
        Row(
            modifier = if (centered && onBack == null) Modifier else Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Image(
                painter = painterResource(PingMeeIcons.pingmee_auth_mark),
                contentDescription = null,
                modifier = Modifier.size(36.dp),
            )
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                color = colors.onBackground,
            )
        }
        if (!(centered && onBack == null)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                content = trailing,
            )
        }
    }
}

@Composable
internal fun PingMeeGradientPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val gradient = if (!enabled) {
        Brush.horizontalGradient(
            listOf(
                colors.onSurface.copy(alpha = 0.14f),
                colors.onSurface.copy(alpha = 0.14f),
            ),
        )
    } else ActionGradient
    val contentColor = if (enabled) Color.White else colors.onSurface.copy(alpha = 0.38f)
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = RoundedCornerShape(999.dp),
        color = Color.Transparent,
        shadowElevation = if (enabled) 3.dp else 0.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .background(gradient, RoundedCornerShape(999.dp))
                .padding(horizontal = 20.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                leadingContent?.invoke()
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = contentColor,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun PingMeeSoftPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    outlined: Boolean = false,
    leadingContent: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = RoundedCornerShape(999.dp),
        color = if (outlined) colors.surface else colors.secondaryContainer.copy(alpha = if (enabled) 0.9f else 0.45f),
        contentColor = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f),
        border = if (outlined) androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant) else null,
        shadowElevation = if (enabled && !outlined) 1.dp else 0.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (leadingContent != null) {
                leadingContent()
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun PingMeeChevron(modifier: Modifier = Modifier) {
    Glyph(
        name = "Back",
        modifier = modifier.size(16.dp).graphicsLayer { scaleX = -1f },
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

internal val PingMeeTabs = listOf(
    "Home" to R.string.nav_home,
    "Tasks" to R.string.nav_tasks,
    "Planner" to R.string.nav_planner,
    "Occasions" to R.string.nav_events,
)

@Composable
internal fun PingMeeBottomBar(
    activeTab: String?,
    onSelectTab: (String) -> Unit,
) {
    Column {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
            PingMeeTabs.forEach { (name, label) ->
                val active = activeTab == name
                val navDrawable = when (name) {
                    "Home" -> PingMeeIcons.nav_icon_home
                    "Tasks" -> PingMeeIcons.nav_icon_tasks
                    "Planner" -> PingMeeIcons.nav_icon_planner
                    else -> PingMeeIcons.nav_icon_events
                }
                NavigationBarItem(
                    modifier = Modifier.testTag("nav_tab_${name.lowercase()}"),
                    selected = active,
                    onClick = { onSelectTab(name) },
                    icon = {
                        Image(
                            painter = painterResource(navDrawable),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(30.dp)
                                .graphicsLayer {
                                    val s = if (active) 1.08f else 0.96f
                                    scaleX = s
                                    scaleY = s
                                    alpha = if (active) 1f else 0.76f
                                },
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    label = {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                stringResource(label),
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Box(
                                Modifier
                                    .width(24.dp)
                                    .height(3.dp)
                                    .background(
                                        if (active) MaterialTheme.colorScheme.secondary else Color.Transparent,
                                        RoundedCornerShape(2.dp),
                                    ),
                            )
                        }
                    },
                )
            }
        }
    }
}

// Approved vector artwork, independent of the preview-only state model.
@Composable internal fun Glyph(name:String,modifier:Modifier=Modifier.size(24.dp),color:Color=MaterialTheme.colorScheme.primary){
    val drawable = PingMeeIcons.artwork[name]
    if (drawable != null) {
        Image(painterResource(drawable), contentDescription = null, modifier = modifier)
        return
    }
    if (name == "Profile") {
        CatalogIcon(PingMeeIcons.Person, null, modifier, color)
        return
    }
    val key = PingMeeIcons.glyph(name)
    Canvas(modifier){val w=size.width;val h=size.height;val sw=w*.073f
fun p(x:Float,y:Float)=Offset(w*x,h*y)
fun line(x:Float,y:Float,xx:Float,yy:Float)=drawLine(color,p(x,y),p(xx,yy),sw,StrokeCap.Round)
fun box(x:Float,y:Float,ww:Float,hh:Float,r:Float=.12f)=drawRoundRect(color,p(x,y),Size(w*ww,h*hh),CornerRadius(w*r),style=Stroke(sw))
fun circle(x:Float,y:Float,r:Float)=drawCircle(color,w*r,p(x,y),style=Stroke(sw))
when(key){
    "Home"->{val path=Path().apply{moveTo(w*.12f,h*.45f);lineTo(w*.5f,h*.12f);lineTo(w*.88f,h*.45f);lineTo(w*.88f,h*.88f);lineTo(w*.62f,h*.88f);lineTo(w*.62f,h*.63f);lineTo(w*.38f,h*.63f);lineTo(w*.38f,h*.88f);lineTo(w*.12f,h*.88f);close()};drawPath(path,color,style=Stroke(sw))}
    "Speak","Microphone"->{box(.37f,.08f,.26f,.53f,.15f);drawArc(color,0f,180f,false,p(.24f,.27f),Size(w*.52f,h*.5f),style=Stroke(sw,cap=StrokeCap.Round));line(.5f,.77f,.5f,.92f);line(.34f,.92f,.66f,.92f)}
    "Planner","Event","Events"->{box(.1f,.2f,.8f,.68f);line(.1f,.42f,.9f,.42f);line(.3f,.08f,.3f,.29f);line(.7f,.08f,.7f,.29f);circle(.33f,.62f,.03f);circle(.65f,.62f,.03f)}
    "Tasks","To-do"->{box(.22f,.18f,.56f,.72f);box(.36f,.1f,.28f,.18f,.06f);line(.35f,.48f,.43f,.55f);line(.43f,.55f,.58f,.38f);line(.35f,.72f,.65f,.72f)}
    "Birthday","Birthdays"->{box(.16f,.42f,.68f,.46f,.05f);box(.1f,.28f,.8f,.16f,.03f);line(.5f,.28f,.5f,.88f);circle(.38f,.18f,.12f);circle(.62f,.18f,.12f)}
    "Anniversary"->{val path=Path().apply{moveTo(w*.5f,h*.86f);cubicTo(w*.38f,h*.74f,w*.1f,h*.55f,w*.1f,h*.32f);cubicTo(w*.1f,h*.09f,w*.38f,h*.08f,w*.5f,h*.29f);cubicTo(w*.62f,h*.08f,w*.9f,h*.09f,w*.9f,h*.32f);cubicTo(w*.9f,h*.55f,w*.62f,h*.74f,w*.5f,h*.86f);close()};drawPath(path,color,style=Stroke(sw,cap=StrokeCap.Round))}
    "Fitness"->{line(.09f,.42f,.09f,.58f);line(.21f,.25f,.21f,.75f);line(.33f,.32f,.33f,.68f);line(.67f,.32f,.67f,.68f);line(.79f,.25f,.79f,.75f);line(.91f,.42f,.91f,.58f);line(.33f,.5f,.67f,.5f)}
    "Calculator"->{box(.22f,.07f,.56f,.86f,.1f);line(.34f,.27f,.66f,.27f);for(y in listOf(.48f,.64f,.8f)){line(.35f,y,.43f,y);line(.57f,y,.65f,y)}}
    "Habit"->{box(.12f,.2f,.76f,.69f);line(.3f,.1f,.3f,.29f);line(.7f,.1f,.7f,.29f);line(.12f,.42f,.88f,.42f);line(.32f,.64f,.44f,.76f);line(.44f,.76f,.7f,.51f)}
    "Focus","Focus Mode","Clock"->{circle(.5f,.53f,.35f);line(.5f,.53f,.5f,.32f);line(.5f,.53f,.66f,.61f);line(.39f,.08f,.61f,.08f)}
    "Expense Tracker","Expenses","Wallet"->{box(.12f,.24f,.76f,.61f);box(.65f,.43f,.25f,.24f,.07f);circle(.72f,.55f,.022f)}
    "Quick Notes"->{box(.14f,.1f,.61f,.78f);line(.28f,.33f,.61f,.33f);line(.28f,.49f,.5f,.49f);line(.52f,.76f,.88f,.4f);line(.52f,.76f,.48f,.88f);line(.48f,.88f,.6f,.84f)}
    "Settings"->{circle(.5f,.5f,.22f);circle(.5f,.5f,.08f);line(.5f,.08f,.5f,.25f);line(.5f,.75f,.5f,.92f);line(.08f,.5f,.25f,.5f);line(.75f,.5f,.92f,.5f);line(.2f,.2f,.32f,.32f);line(.68f,.68f,.8f,.8f);line(.2f,.8f,.32f,.68f);line(.68f,.32f,.8f,.2f)}
    "Family"->{circle(.36f,.31f,.15f);circle(.72f,.33f,.13f);drawArc(color,180f,180f,false,p(.08f,.52f),Size(w*.56f,h*.58f),style=Stroke(sw));drawArc(color,180f,180f,false,p(.56f,.55f),Size(w*.34f,h*.42f),style=Stroke(sw))}
    "Notes"->{box(.21f,.12f,.58f,.76f);line(.35f,.38f,.65f,.38f);line(.35f,.54f,.65f,.54f);line(.35f,.7f,.56f,.7f)}
    "Important"->{val triangle=Path().apply{moveTo(w*.5f,h*.1f);lineTo(w*.9f,h*.86f);lineTo(w*.1f,h*.86f);close()};drawPath(triangle,color,style=Stroke(sw,cap=StrokeCap.Round));line(.5f,.36f,.5f,.59f);circle(.5f,.72f,.018f)}
    "Add"->{line(.5f,.2f,.5f,.8f);line(.2f,.5f,.8f,.5f)}
    "Check"->{line(.2f,.5f,.42f,.72f);line(.42f,.72f,.8f,.27f)}
    "Back"->{line(.62f,.18f,.29f,.5f);line(.29f,.5f,.62f,.82f)}
    "Utilities"->{box(.12f,.12f,.32f,.32f,.06f);box(.56f,.12f,.32f,.32f,.06f);box(.12f,.56f,.32f,.32f,.06f);box(.56f,.56f,.32f,.32f,.06f)}
    "Health"->{val path=Path().apply{moveTo(w*.2f,h*.8f);cubicTo(w*.05f,h*.65f,w*.05f,h*.52f,w*.18f,h*.39f);lineTo(w*.39f,h*.18f);cubicTo(w*.52f,h*.05f,w*.67f,h*.05f,w*.8f,h*.2f);cubicTo(w*.95f,h*.35f,w*.95f,h*.48f,w*.82f,h*.61f);lineTo(w*.61f,h*.82f);cubicTo(w*.48f,h*.95f,w*.33f,h*.95f,w*.2f,h*.8f);close()};drawPath(path,color,style=Stroke(sw));line(.29f,.29f,.71f,.71f)}
    "Work"->{box(.12f,.29f,.76f,.58f);box(.35f,.12f,.3f,.2f,.05f);line(.12f,.52f,.88f,.52f)}
    else->{drawArc(color,180f,180f,false,p(.23f,.12f),Size(w*.54f,h*.6f),style=Stroke(sw));line(.23f,.42f,.23f,.69f);line(.77f,.42f,.77f,.69f);line(.15f,.69f,.85f,.69f);line(.42f,.85f,.58f,.85f)}
}}}
@Composable internal fun Art(name:String){val dark=MaterialTheme.colorScheme.background==Color(0xFF16121F);val (bg,ink)=when(name){"Health"->if(dark)Color(0xFF233E35) to Color(0xFF90DFB9) else Color(0xFFE3F5ED) to Color(0xFF24705A);"Work"->if(dark)Color(0xFF27384C) to Color(0xFFB4D4FF) else Color(0xFFE5EDF9) to Color(0xFF355886);"Birthday","Anniversary"->if(dark)Color(0xFF4A2D42) to Color(0xFFFFB9DE) else Color(0xFFF7E5EF) to Color(0xFF923F68);"Fitness"->if(dark)Color(0xFF443323) to Color(0xFFFFD090) else Color(0xFFFFF2DC) to Color(0xFF925A21);else->MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer};Box(Modifier.size(44.dp).background(bg,RoundedCornerShape(13.dp)),contentAlignment=Alignment.Center){Glyph(name,color=ink)}}
