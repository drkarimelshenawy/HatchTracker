package com.hatchtracker.app
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

/** Test-only isolated sandboxes. Never run destructive fixtures on an owner's device. */
@RunWith(AndroidJUnit4::class)
class StorageDeviceTest {
    private val ctx=InstrumentationRegistry.getInstrumentation().targetContext
    private fun guard(){
        assumeTrue(BuildConfig.DEBUG && InstrumentationRegistry.getArguments().getString("qaIsolatedEmulator")=="true")
        assumeTrue(Build.FINGERPRINT.contains("generic")||Build.MODEL.contains("sdk_gphone")||Build.HARDWARE.contains("ranchu"))
    }
    private class Isolated(base:Context):ContextWrapper(base){
        private val key="qa-"+UUID.randomUUID()
        private val folder=File(base.cacheDir,key).apply{check(mkdirs())}
        override fun getFilesDir()=File(folder,"files").apply{check(isDirectory||mkdirs())}
        override fun getCacheDir()=File(folder,"cache").apply{check(isDirectory||mkdirs())}
        override fun getSharedPreferences(name:String,mode:Int):SharedPreferences=super.getSharedPreferences(key+"-"+name,mode)
        fun clean(){folder.deleteRecursively()}
    }
    private fun fixture():Workspace{
        var w=Workspace.seeded().save(CatalogItem("qa-c",CatalogKind.CUSTOMER,"عميل QA")).save(CatalogItem("qa-m",CatalogKind.METHOD,"SC"))
        val day=LocalDate.parse("2026-12-01")
        w=w.save(Hatch("qa-h",day,1,"qa-c",1000,"qa-m",mapOf("product-1" to BigDecimal("2.5")),"QA only"))
        return w.save(Hatch("qa-h2",day,2,"qa-c",2000,"qa-m",mapOf("product-1" to BigDecimal("1.5"))))
    }
    private fun document(name:String,bytes:ByteArray):Pair<File,Uri>{
        val dir=File(ctx.cacheDir,"reports/qa-"+UUID.randomUUID());check(dir.mkdirs())
        val f=File(dir,name);f.writeBytes(bytes)
        return f to FileProvider.getUriForFile(ctx,ctx.packageName+".files",f)
    }
    private fun rejected(work:()->Unit){
        var failed=false
        try{work()}catch(e:Exception){failed=true}
        assertTrue("Expected rejection",failed)
    }
    @Test fun calendarMarkersPersistWithoutChangingSavedWork(){
        guard();val a=Isolated(ctx)
        try{
            val store=WorkspaceStore(a);val seed=store.read();val w=fixture()
            store.replace(seed,w,false)
            val date=LocalDate.parse("2026-12-01")
            val day=WorkCalendar.day(w,emptyList(),date,null)
            val closure=WorkCalendar.close(day,WorkDayMark.COMPLETE,date)
            val calendar=WorkCalendarStore(a);calendar.save(date,closure)
            assertEquals(closure,WorkCalendarStore(a).read(date))
            assertEquals(WorkDayStatus.COMPLETE,WorkCalendar.day(store.read(),emptyList(),date,calendar.read(date)).status)
            assertEquals(w,store.read())
            calendar.save(date,null)
            assertNull(WorkCalendarStore(a).read(date))
            assertEquals(w,store.read())
        }finally{a.getSharedPreferences("work-calendar-v1",Context.MODE_PRIVATE).edit().clear().commit();a.clean()}
    }
    @Test fun draftPersistenceIsolatedFromSavedWork(){
        guard();val a=Isolated(ctx)
        try{
            val workspace=WorkspaceStore(a);val before=workspace.read()
            val drafts=HatchDraftStore(a)
            val initial=HatchDraft.start(before,null,LocalDate.parse("2026-12-02"))
            val saved=drafts.save(initial.copy(hatch=DraftChoice(text="دلتا"),birds="١٢",notes="QA draft",amounts=mapOf("product-1" to "١٫")))
            assertEquals(saved,HatchDraftStore(a).read("new"))
            assertEquals(before,workspace.read())
            val newer=drafts.save(saved.copy(notes="more text"))
            rejected{drafts.clear(saved,exact=true)}
            assertEquals(newer,HatchDraftStore(a).read("new"))
            drafts.clear(newer,exact=true)
            assertNull(HatchDraftStore(a).read("new"));assertEquals(before,workspace.read())
        }finally{a.getSharedPreferences("hatch-drafts-v1",Context.MODE_PRIVATE).edit().clear().commit();a.clean()}
    }
    @Test fun localDurabilityAndNewDeviceRestore(){
        guard();val a=Isolated(ctx);val b=Isolated(ctx)
        try{
            val cm=ctx.getSystemService(android.net.ConnectivityManager::class.java)
            assertFalse("Emulator still has a validated network",cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)==true)
            val source=WorkspaceStore(a)
            val seed=source.read()
            val w=fixture().copy(reportDefaults=ReportOptions(notes=false))
            source.replace(seed,w,false)
            assertEquals(w,WorkspaceStore(a).read())
            val master=MasterWorkbook(a)
            val bytes=master.materialize(w)
            assertEquals(w,WorkbookRecovery.restore(bytes))
            val dest=WorkspaceStore(b)
            dest.restoreEmpty(WorkbookRecovery.restore(bytes))
            assertEquals(w,dest.read())
            rejected{dest.restoreEmpty(Workspace.seeded())}
            assertEquals(w,dest.read())
            val totals=dest.read().summarize(w.records)
            assertEquals(3000L,totals.birds)
            assertEquals(0,BigDecimal("4.0").compareTo(totals.consumption.getValue("product-1")))
            rejected{source.replace(seed,seed,false)}
            assertEquals(w,source.read())
        }finally{a.clean();b.clean()}
    }
    @Test fun providerReadbackConflictAndInterruptedWrite(){
        guard();val a=Isolated(ctx)
        val (f,uri)=document("qa.xlsx",byteArrayOf())
        try{
            val j=SafJournal(a,Uri.parse("content://"+ctx.packageName+".files/tree/qa"))
            val old="previous".toByteArray();val target="next complete bytes".toByteArray()
            f.writeBytes(old);j.compareAndWrite(uri,old,target)
            assertArrayEquals(target,j.read(uri))
            j.compareAndWrite(uri,old,target)
            f.writeBytes("external change".toByteArray())
            rejected{j.compareAndWrite(uri,old,target)}
            assertEquals("external change",f.readText())
            f.writeBytes(target.copyOf(3))
            rejected{j.compareAndWrite(uri,old,target)}
            assertArrayEquals(target.copyOf(3),f.readBytes())
            val store=WorkspaceStore(a);val w=fixture();store.replace(store.read(),w,false)
            rejected{MasterWorkbook(a).exportLocal(w,uri)}
            assertArrayEquals(target.copyOf(3),f.readBytes())
            rejected{SafeExport.write(a,uri,byteArrayOf(1,2,3))}
            assertArrayEquals(target.copyOf(3),f.readBytes())
            f.writeBytes(byteArrayOf());SafeExport.write(a,uri,byteArrayOf(1,2,3));assertArrayEquals(byteArrayOf(1,2,3),f.readBytes())
            f.writeBytes(byteArrayOf());MasterWorkbook(a).exportLocal(w,uri)
            assertEquals(w,WorkbookRecovery.restore(f.readBytes()))
            val choice=StorageChoice(StorageTarget.DRIVE,"content://com.invalid.qa/tree/unavailable")
            LocalStore(a).save(Preferences(excel=choice))
            rejected{MasterWorkbook(a).bindSelectedTree(w,choice)}
            rejected{MasterWorkbook(a).restoreSelectedTree(choice,Workspace.seeded(),store)}
            assertEquals(w,store.read())
        }finally{f.parentFile?.deleteRecursively();a.clean()}
    }
    @Test fun pdfAttachmentBackupAndRestore(){
        guard();val a=Isolated(ctx);val b=Isolated(ctx)
        val pdf=PdfReport.make(fixture(),fixture().records,"2026-12-01","2026-12-01",true,ReportOptions(),null)
        val (f,uri)=document("qa.pdf",pdf)
        try{
            assertTrue(pdf.toString(Charsets.ISO_8859_1).startsWith("%PDF-"))
            ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY).use{fd->
                PdfRenderer(fd).use{renderer->
                    assertTrue(renderer.pageCount>0)
                    renderer.openPage(0).use{page->
                        val bmp=Bitmap.createBitmap(page.width,page.height,Bitmap.Config.ARGB_8888)
                        page.render(bmp,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        assertTrue(bmp.width>0&&bmp.height>0);bmp.recycle()
                    }
                }
            }
            val store=WorkspaceStore(a);val w=fixture();store.replace(store.read(),w,false)
            val media=AttachmentStore(a)
            val attachment=media.stage(uri,w.records.first())
            val withFile=w.addAttachment(attachment)
            store.replace(w,withFile,false)
            assertArrayEquals(pdf,media.verified(attachment).readBytes())
            assertEquals(withFile,withFile.addAttachment(attachment.copy(id=UUID.randomUUID().toString(),relativePath=attachment.relativePath+"-duplicate")))
            val archive=ByteArrayOutputStream().also{BackupArchive(a).create(withFile,it)}.toByteArray()
            val engine=BackupArchive(b)
            val preview=engine.inspect(archive.inputStream())
            try{engine.restore(preview,WorkspaceStore(b))}finally{preview.close()}
            val restored=WorkspaceStore(b).read()
            assertEquals(withFile,restored)
            assertArrayEquals(pdf,AttachmentStore(b).verified(attachment).readBytes())
            val corrupted=archive.copyOf(12)
            rejected{engine.inspect(corrupted.inputStream())}
            assertEquals(restored,WorkspaceStore(b).read())
            val output=checkNotNull(ctx.getExternalFilesDir("qa"))
            File(output,"qa-sample-report-ar.pdf").writeBytes(pdf)
            File(output,"qa-sample-master.xlsx").writeBytes(Workbook.make(withFile))
            File(output,"qa-sample-report.xlsx").writeBytes(Workbook.make(withFile,withFile.records,true,ReportOptions(),"2026-12-01",ReportMedia.logo(ctx,withFile,ReportOptions())))
        }finally{f.parentFile?.deleteRecursively();a.clean();b.clean()}
    }
    @Test fun encryptedPortableArchiveRestoreAndWrongPassword(){
        guard()
        val a=Isolated(ctx);val b=Isolated(ctx)
        val payload=PdfReport.make(fixture(),fixture().records,"2026-12-01","2026-12-01",true,ReportOptions(),null)
        val (f,uri)=document("qa.pdf",payload)
        var archive:File?=null
        try{
            val w=fixture()
            val attachment=AttachmentStore(a).stage(uri,w.records.first())
            val data=w.addAttachment(attachment)
            val store=WorkspaceStore(a);store.replace(store.read(),data,false)
            val password="QA-only-passphrase-2026"
            val encrypted=SmartArchives.create(a,data,password);archive=encrypted
            assertTrue(encrypted.length()>0)
            rejected{SmartArchives.inspect(b,encrypted,"wrong-password").close()}
            assertTrue(WorkspaceStore(b).read().pristine())
            val preview=SmartArchives.inspect(b,encrypted,password)
            try{
                assertEquals(SmartArchives.hash(data),SmartArchives.hash(preview.workspace))
                BackupArchive(b).restore(preview,WorkspaceStore(b))
            }finally{preview.close()}
            assertEquals(SmartArchives.hash(data),SmartArchives.hash(WorkspaceStore(b).read()))
            assertArrayEquals(payload,AttachmentStore(b).verified(attachment).readBytes())
        }finally{archive?.delete();f.parentFile?.deleteRecursively();a.clean();b.clean()}
    }
}
