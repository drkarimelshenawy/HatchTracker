package com.hatchtracker.app
import android.os.Build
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

/** Captures actual emulator screens. A successful smoke test is not a visual sign-off. */
@RunWith(AndroidJUnit4::class)
class VisualDeviceTest{
    private val inst=InstrumentationRegistry.getInstrumentation()
    private val ctx=inst.targetContext
    private val device=UiDevice.getInstance(inst)
    private val output=checkNotNull(ctx.getExternalFilesDir("qa"))
    private fun guard(){
        assumeTrue(BuildConfig.DEBUG&&InstrumentationRegistry.getArguments().getString("qaIsolatedEmulator")=="true")
        assumeTrue(Build.FINGERPRINT.contains("generic")||Build.MODEL.contains("sdk_gphone")||Build.HARDWARE.contains("ranchu"))
    }
    private fun visible(text:String):Boolean=device.wait(Until.hasObject(By.textContains(text)),3000)
    private fun find(text:String,scroll:Boolean=true){
        repeat(if(scroll)7 else 1){
            if(visible(text))return
            device.swipe(device.displayWidth/2,device.displayHeight*3/4,device.displayWidth/2,device.displayHeight/3,350)
        }
        fail("Missing visible label: "+text)
    }
    private fun tap(text:String){
        find(text)
        val obj=device.findObject(By.textContains(text))?:error("Missing "+text)
        obj.click()
    }
    private fun shot(name:String){
        device.waitForIdle(2500)
        assertTrue("Screenshot failed",device.takeScreenshot(File(output,name+".png")))
        device.dumpWindowHierarchy(File(output,name+".xml"))
    }
    private fun back(){device.pressBack();device.waitForIdle(1500)}
    @Test fun onboardingAndPrimaryScreens(){
        guard()
        val store=WorkspaceStore(ctx)
        val initial=store.read()
        if(initial.pristine()){
            val sample=Workspace.seeded().save(CatalogItem("qa-c",CatalogKind.CUSTOMER,"QA Customer / عميل اختبار"))
                .save(CatalogItem("qa-m",CatalogKind.METHOD,"QA Method / طريقة اختبار"))
                .save(Hatch("qa-h",java.time.LocalDate.now(),1,"qa-c",1200,"qa-m",mapOf("product-1" to java.math.BigDecimal("2.5")),"QA fixture"))
            store.replace(initial,sample,false)
        }else assertTrue(initial.records.all{it.id.startsWith("qa-")})
        for(ar in listOf(false,true))for(appearance in listOf(Appearance.LIGHT,Appearance.DARK)){
            val prefix=(if(ar)"ar" else "en")+"-"+appearance.name.lowercase()
            fun tr(a:String,b:String)=if(ar)a else b
            LocalStore(ctx).save(Preferences(arabic=ar,appearance=appearance,completed=false))
            ActivityScenario.launch(MainActivity::class.java).use{
                val headings=listOf("HatchTracker",tr("اختر لغتك","Choose your language"),tr("اختر المظهر","Choose appearance"),tr("تفضيلات التخزين","Storage preferences"),tr("جهّز بيئة عملك","Set up your workspace"),tr("أنت جاهز","You're ready"))
                headings.forEachIndexed{i,label->
                    find(label);shot(prefix+"-onboarding-"+(i+1))
                    tap(when(i){0->tr("المتابعة بحساب محلي","Continue locally");5->tr("الدخول إلى التطبيق","Open application");else->tr("التالي","Next")})
                }
                find(tr("نظرة عامة","Overview"));shot(prefix+"-home")
                val fab=By.desc(tr("تسجيل Hatch جديد","New hatch"))
                assertTrue("Home floating add missing",device.wait(Until.hasObject(fab),5000))
                device.findObject(fab).click();find(tr("رقم الهاتش","Hatch No."));shot(prefix+"-hatch-form");back()
                tap(tr("السجلات","Records"));find(tr("بحث في السجلات","Search records"));shot(prefix+"-records");tap(tr("التفاصيل","Details"));find("QA Customer");shot(prefix+"-record-detail");tap(tr("المرفقات","Attachments"));find(tr("مرفقات الهاتش","Hatch attachments"));shot(prefix+"-attachments");back();back()
                tap(tr("التقارير","Reports"));find(tr("تخصيص التقرير","Report options"));shot(prefix+"-reports")
                tap(tr("الإعدادات","Settings"));find(tr("الهوية المهنية","Professional identity"));shot(prefix+"-settings")
                val sections=listOf(
                    Triple(tr("الحساب وتسجيل الدخول","Account & sign-in"),tr("طريقة الدخول","Sign-in method"),"account"),
                    Triple(tr("النسخ الاحتياطي والاستعادة","Backup & restore"),tr("النسخ الاحتياطي الكامل","Full backup"),"backup"),
                    Triple(tr("الملف التعريفي المهني","Professional profile"),tr("اسم المهندس","Engineer name"),"profile"),
                    Triple(tr("العملاء","Customers"),tr("الاسم","Name"),"customers"),
                    Triple(tr("الأصناف والتحصينات","Products"),tr("الوحدة","Unit"),"products"),
                    Triple(tr("طرق التحصين","Methods"),tr("الاسم","Name"),"methods"),
                    Triple(tr("البيانات والتخزين","Data & storage"),tr("ملف Excel الأساسي","Primary Excel workbook"),"storage"),
                    Triple(tr("اللغة والمظهر والتقارير","Language, appearance & reports"),tr("تفضيلات التقارير الافتراضية","Default report options"),"personalization"),
                    Triple(tr("الإشعارات","Notifications"),tr("إشعارات التطبيق","App notifications"),"notifications"),
                    Triple(tr("التحقق من التحديثات","Check for updates"),tr("الإصدار الحالي","Installed version"),"updates"),
                    Triple(tr("عن التطبيق","About"),"Developed by K.A","about"))
                sections.forEach{(button,label,name)->tap(button);if(name in listOf("customers","products","methods")){find(tr("إضافة جديد","Add new"));shot(prefix+"-"+name);tap(tr("إضافة جديد","Add new"));find(label);shot(prefix+"-"+name+"-form");back()}else{find(label);shot(prefix+"-"+name)};if(name=="customers"){tap(tr("سجل العميل","Customer history"));find("QA Customer");shot(prefix+"-customer-history");back()};back()}
            }
        }
    }
}
