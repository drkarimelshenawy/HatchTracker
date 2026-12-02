package com.hatchtracker.app

import android.os.Build
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Real Compose header on an isolated emulator, not the live Google/FCM environment. */
@RunWith(AndroidJUnit4::class)
class AdaptiveHeaderDeviceTest {
    @Test fun actualAdaptiveHeaderArabicEnglishLightDark(){
        val inst=InstrumentationRegistry.getInstrumentation()
        assumeTrue(BuildConfig.DEBUG&&InstrumentationRegistry.getArguments().getString("qaIsolatedEmulator")=="true")
        assumeTrue(Build.FINGERPRINT.contains("generic")||Build.MODEL.contains("sdk_gphone")||Build.HARDWARE.contains("ranchu"))
        val device=UiDevice.getInstance(inst)
        val out=checkNotNull(inst.targetContext.getExternalFilesDir("qa"))
        for(ar in listOf(true,false))for(dark in listOf(false,true)){
            val name=if(ar)"محمد أحمد إبراهيم عبد الرحمن" else "Mohamed Ahmed Ibrahim Abdelrahman"
            val label=(if(ar)"م/ " else "Eng. ")+name
            val desc=if(dark){if(ar)"التبديل إلى الوضع الفاتح" else "Switch to light mode"}else{if(ar)"التبديل إلى الوضع الداكن" else "Switch to dark mode"}
            ActivityScenario.launch(MainActivity::class.java).use{scenario->
                scenario.onActivity{activity->
                    activity.setContent{
                        MaterialTheme(colorScheme=hatchColors(dark),typography=hatchTypography()){
                            Surface(Modifier.fillMaxSize()){
                                Box(Modifier.safeDrawingPadding()){
                                    Column(Modifier.widthIn(max=320.dp)){
                                        CompactHatchHeader(Preferences(arabic=ar),name){}
                                    }
                                }
                            }
                        }
                    }
                }
                assertTrue("Engineer name missing",device.wait(Until.hasObject(By.text(label)),6000))
                assertTrue("Brand missing",device.wait(Until.hasObject(By.text("HatchTracker")),6000))
                assertTrue("Theme control missing",device.wait(Until.hasObject(By.desc(desc)),6000))
                val brand=device.findObject(By.text("HatchTracker")).visibleBounds
                val toggle=device.findObject(By.desc(desc)).visibleBounds
                assertTrue("Brand must remain physically left",brand.left<toggle.left)
                val tag=(if(ar)"ar" else "en")+"-"+(if(dark)"dark" else "light")
                assertTrue(device.takeScreenshot(File(out,"header-$tag.png")))
                device.dumpWindowHierarchy(File(out,"header-$tag.xml"))
            }
        }
    }
}
