package com.hatchtracker.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal fun hatchColors(dark:Boolean)=if(dark)darkColorScheme(
    primary=Color(0xFF2BDBA1),onPrimary=Color(0xFF062A20),primaryContainer=Color(0xFF153E35),onPrimaryContainer=Color(0xFF83F3CA),
    secondary=Color(0xFF96CDBB),onSecondary=Color(0xFF10362C),secondaryContainer=Color(0xFF203D36),onSecondaryContainer=Color(0xFFD0F1E4),
    tertiary=Color(0xFF9FBAD0),tertiaryContainer=Color(0xFF233543),onTertiaryContainer=Color(0xFFCEE4F5),
    background=Color(0xFF0B151F),surface=Color(0xFF142431),surfaceVariant=Color(0xFF1C303D),
    surfaceContainer=Color(0xFF142431),surfaceContainerLow=Color(0xFF111F2B),surfaceContainerHigh=Color(0xFF1B2D3B),
    onBackground=Color(0xFFF2F6F9),onSurface=Color(0xFFF2F6F9),onSurfaceVariant=Color(0xFFB2C2CE),outline=Color(0xFF607582),outlineVariant=Color(0xFF2C414E)
)else lightColorScheme(
    primary=Color(0xFF007A59),onPrimary=Color.White,primaryContainer=Color(0xFFD9F5E9),onPrimaryContainer=Color(0xFF00533D),
    secondary=Color(0xFF37695A),secondaryContainer=Color(0xFFE0F1E9),onSecondaryContainer=Color(0xFF173D30),
    tertiary=Color(0xFF40667F),tertiaryContainer=Color(0xFFDCECF6),onTertiaryContainer=Color(0xFF16394F),
    background=Color(0xFFF2F6F7),surface=Color.White,surfaceVariant=Color(0xFFE9EFF1),
    surfaceContainer=Color(0xFFF0F5F5),surfaceContainerLow=Color.White,surfaceContainerHigh=Color(0xFFE6EEF0),
    onBackground=Color(0xFF152B3A),onSurface=Color(0xFF152B3A),onSurfaceVariant=Color(0xFF4D626E),outline=Color(0xFF82949D),outlineVariant=Color(0xFFD8E4E8)
)
/** A fixed sans-serif design family; preserve system font scaling and Arabic fallback. */
internal fun hatchTypography():Typography{
    val t=Typography()
    return t.copy(
        displayLarge=t.displayLarge.copy(fontFamily=FontFamily.SansSerif),displayMedium=t.displayMedium.copy(fontFamily=FontFamily.SansSerif),displaySmall=t.displaySmall.copy(fontFamily=FontFamily.SansSerif),
        headlineLarge=t.headlineLarge.copy(fontFamily=FontFamily.SansSerif,fontWeight=FontWeight.Bold),headlineMedium=t.headlineMedium.copy(fontFamily=FontFamily.SansSerif,fontSize=26.sp,fontWeight=FontWeight.Bold),headlineSmall=t.headlineSmall.copy(fontFamily=FontFamily.SansSerif,fontWeight=FontWeight.SemiBold),
        titleLarge=t.titleLarge.copy(fontFamily=FontFamily.SansSerif,fontWeight=FontWeight.SemiBold),titleMedium=t.titleMedium.copy(fontFamily=FontFamily.SansSerif,fontWeight=FontWeight.SemiBold),titleSmall=t.titleSmall.copy(fontFamily=FontFamily.SansSerif,fontWeight=FontWeight.Medium),
        bodyLarge=t.bodyLarge.copy(fontFamily=FontFamily.SansSerif),bodyMedium=t.bodyMedium.copy(fontFamily=FontFamily.SansSerif),bodySmall=t.bodySmall.copy(fontFamily=FontFamily.SansSerif),
        labelLarge=t.labelLarge.copy(fontFamily=FontFamily.SansSerif),labelMedium=t.labelMedium.copy(fontFamily=FontFamily.SansSerif),labelSmall=t.labelSmall.copy(fontFamily=FontFamily.SansSerif)
    )
}
@Composable internal fun HatchHeader(title:String,subtitle:String){
    val context=LocalContext.current
    val dark=MaterialTheme.colorScheme.background.luminance()<0.25f
    val asset=remember(dark){context.resources.getIdentifier("hatch_icon_"+if(dark)"dark" else "light","drawable",context.packageName)}
    Row(Modifier.fillMaxWidth().padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
        if(asset!=0)Image(painterResource(asset),null,Modifier.size(46.dp))
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr){Row{Text("Hatch",fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleLarge);Text("Tracker",fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleLarge,color=MaterialTheme.colorScheme.primary)}}
            Text(title,style=MaterialTheme.typography.titleMedium)
            Text(subtitle,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
@Composable internal fun SectionTitle(label:String,modifier:Modifier=Modifier){Text(label,modifier=modifier,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)}
@Composable internal fun HatchDivider(){HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)}
@Composable internal fun HatchIconTile(id:Int){
    Surface(shape=RoundedCornerShape(12.dp),color=MaterialTheme.colorScheme.primaryContainer,modifier=Modifier.size(38.dp)){
        Box(contentAlignment=Alignment.Center){Icon(painterResource(id),null,Modifier.size(22.dp),tint=MaterialTheme.colorScheme.onPrimaryContainer)}
    }
}
@Composable internal fun SummaryTiles(birds:Pair<String,String>,hatches:Pair<String,String>,customers:Pair<String,String>,days:Pair<String,String>){
    BoxWithConstraints(Modifier.fillMaxWidth()){
        val single=maxWidth<280.dp||androidx.compose.ui.platform.LocalDensity.current.fontScale>1.4f
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            if(single){
                MetricTile(birds,R.drawable.ht_bird,Modifier.fillMaxWidth());MetricTile(hatches,R.drawable.ht_egg,Modifier.fillMaxWidth())
                MetricTile(customers,R.drawable.ht_people,Modifier.fillMaxWidth());MetricTile(days,R.drawable.ht_calendar,Modifier.fillMaxWidth())
            }else{
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){MetricTile(birds,R.drawable.ht_bird,Modifier.weight(1f));MetricTile(hatches,R.drawable.ht_egg,Modifier.weight(1f))}
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){MetricTile(customers,R.drawable.ht_people,Modifier.weight(1f));MetricTile(days,R.drawable.ht_calendar,Modifier.weight(1f))}
            }
        }
    }
}
@Composable private fun MetricTile(data:Pair<String,String>,icon:Int,modifier:Modifier){
    Card(modifier=modifier,colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)){
        Row(Modifier.fillMaxWidth().padding(10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            HatchIconTile(icon)
            Column(Modifier.weight(1f)){
                Text(data.first,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                Text(data.second,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
            }
        }
    }
}
@Composable internal fun ActionTile(label:String,icon:Int,modifier:Modifier=Modifier,primary:Boolean=false,action:()->Unit){
    Card(onClick=action,modifier=modifier,colors=CardDefaults.cardColors(containerColor=if(primary)MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)){
        Row(Modifier.fillMaxWidth().heightIn(min=54.dp).padding(horizontal=8.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
            Icon(painterResource(icon),null,Modifier.size(26.dp),tint=MaterialTheme.colorScheme.primary)
            Text(label,modifier=Modifier.weight(1f),style=MaterialTheme.typography.labelLarge,textAlign=TextAlign.Center,color=if(primary)MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface)
        }
    }
}
@Composable internal fun SettingsGroup(label:String,content:@Composable ColumnScope.()->Unit){
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)){
        SectionTitle(label)
        Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)){Column(Modifier.padding(horizontal=10.dp),content=content)}
    }
}
@Composable internal fun SettingsRow(label:String,icon:Int,action:()->Unit){
    Surface(onClick=action,color=Color.Transparent,modifier=Modifier.fillMaxWidth()){
        Row(Modifier.heightIn(min=60.dp).padding(vertical=8.dp,horizontal=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            HatchIconTile(icon)
            Text(label,Modifier.weight(1f),style=MaterialTheme.typography.bodyLarge)
            Text(if(LocalLayoutDirection.current==LayoutDirection.Rtl)"‹" else "›",style=MaterialTheme.typography.titleLarge,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Reusable content group, kept flat and readable in both themes. */
@Composable internal fun FormGroup(title:String,content:@Composable ColumnScope.()->Unit){
    Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)){
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            SectionTitle(title)
            content()
        }
    }
}
@Composable internal fun DetailLine(label:String,value:String){
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical=4.dp)){
        if(maxWidth<280.dp||androidx.compose.ui.platform.LocalDensity.current.fontScale>1.3f){Column(verticalArrangement=Arrangement.spacedBy(3.dp)){Text(label,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant);Text(value,style=MaterialTheme.typography.bodyMedium,fontWeight=FontWeight.Medium)}}else Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            Text(label,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value,Modifier.weight(2f),style=MaterialTheme.typography.bodyMedium.copy(textDirection=androidx.compose.ui.text.style.TextDirection.Content),fontWeight=FontWeight.Medium,textAlign=TextAlign.End)
        }
    }
}
@Composable internal fun PageHeading(title:String,subtitle:String){
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)){
        Text(title,style=MaterialTheme.typography.headlineMedium)
        Text(subtitle,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Keep the English identity physically left and the theme control right.
 * Measure the actual wordmark before allocating space to the engineer card.
 * On compact or large-font screens the name moves onto its own line instead of disappearing. */
@Composable internal fun CompactHatchHeader(p:Preferences,engineer:String,toggle:()->Unit){
    val dark=MaterialTheme.colorScheme.background.luminance()<0.25f
    val asset=if(dark)R.drawable.hatch_icon_dark else R.drawable.hatch_icon_light
    val brandColor=MaterialTheme.colorScheme.primary
    val wordmark=remember(brandColor){
        androidx.compose.ui.text.buildAnnotatedString {
            append("Hatch")
            pushStyle(androidx.compose.ui.text.SpanStyle(color=brandColor))
            append("Tracker")
            pop()
        }
    }
    val brandStyle=MaterialTheme.typography.titleLarge.copy(fontSize=22.sp,fontWeight=FontWeight.Bold)
    val profileStyle=MaterialTheme.typography.labelLarge.copy(fontWeight=FontWeight.Medium)
    val profile=engineer.trim()
    val profileText=(if(p.arabic)"م/ " else "Eng. ")+profile
    val density=androidx.compose.ui.platform.LocalDensity.current
    val measurer=androidx.compose.ui.text.rememberTextMeasurer()
    val brandWidth=with(density){measurer.measure(wordmark,style=brandStyle,softWrap=false,maxLines=1,layoutDirection=LayoutDirection.Ltr).size.width.toDp()}+2.dp
    val nameWidth=with(density){measurer.measure(androidx.compose.ui.text.AnnotatedString(profileText),style=profileStyle,softWrap=false,maxLines=1,layoutDirection=if(p.arabic)LayoutDirection.Rtl else LayoutDirection.Ltr).size.width.toDp()}+22.dp
    val themeLabel=if(dark){if(p.arabic)"التبديل إلى الوضع الفاتح" else "Switch to light mode"}else{if(p.arabic)"التبديل إلى الوضع الداكن" else "Switch to dark mode"}
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr){
        Surface(modifier=Modifier.fillMaxWidth(),color=MaterialTheme.colorScheme.surface){
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=4.dp)){
                // 40 dp logo + 7 dp brand gap + 48 dp theme touch target + row spacing.
                val headerWidth=maxWidth
                val availableForName=(headerWidth-brandWidth-107.dp).coerceAtLeast(0.dp)
                val inline=profile.isNotEmpty()&&availableForName>=nameWidth
                Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)){
                    Row(Modifier.fillMaxWidth().heightIn(min=50.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        Row(Modifier.weight(1f),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)){
                            Image(painterResource(asset),null,Modifier.size(40.dp))
                            Text(wordmark,modifier=Modifier.weight(1f,fill=false),style=brandStyle,maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                        if(inline)EngineerHeaderCard(profileText,p.arabic,profileStyle,Modifier.widthIn(max=availableForName))
                        IconButton(onClick=toggle,modifier=Modifier.size(48.dp).semantics{contentDescription=themeLabel}){
                            Text(if(dark)"☀" else "☾",fontSize=24.sp,color=if(dark)Color(0xFFEBC66B) else Color(0xFF9D7421),modifier=Modifier.clearAndSetSemantics{})
                        }
                    }
                    if(profile.isNotEmpty()&&!inline){
                        EngineerHeaderCard(profileText,p.arabic,profileStyle,Modifier.align(Alignment.End).widthIn(max=headerWidth))
                    }
                }
            }
        }
    }
    HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
}

@Composable private fun EngineerHeaderCard(label:String,arabic:Boolean,style:androidx.compose.ui.text.TextStyle,modifier:Modifier=Modifier){
    CompositionLocalProvider(LocalLayoutDirection provides if(arabic)LayoutDirection.Rtl else LayoutDirection.Ltr){
        Surface(modifier=modifier,shape=RoundedCornerShape(12.dp),color=MaterialTheme.colorScheme.surfaceContainerLow,
            border=androidx.compose.foundation.BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)){
            Text(label,modifier=Modifier.padding(horizontal=10.dp,vertical=6.dp),
                style=style.copy(textDirection=androidx.compose.ui.text.style.TextDirection.Content),
                color=MaterialTheme.colorScheme.onSurface,textAlign=TextAlign.Start)
        }
    }
}
