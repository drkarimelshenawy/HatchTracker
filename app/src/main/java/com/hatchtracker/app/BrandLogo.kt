package com.hatchtracker.app
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

/** Supplied assets, never redrawn. Development builds without imported binary assets omit the image. */
@Composable fun BrandLogo(developer:Boolean=false){
    val context=LocalContext.current
    val dark=MaterialTheme.colorScheme.background.luminance()<0.25f
    val name=(if(developer)"ka_" else "hatch_logo_")+(if(dark)"dark" else "light")
    val id=remember(name){context.resources.getIdentifier(name,"drawable",context.packageName)}
    if(id!=0) Image(painterResource(id),if(developer)"K.A" else "HatchTracker",modifier=Modifier.fillMaxWidth().height(if(developer)120.dp else 144.dp),contentScale=ContentScale.Fit)
}
