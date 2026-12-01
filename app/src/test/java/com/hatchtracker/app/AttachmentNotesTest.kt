package com.hatchtracker.app
import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDate
import java.util.UUID
class AttachmentNotesTest{
 private fun fixture():Workspace{
    val w=Workspace.seeded().save(CatalogItem("c",CatalogKind.CUSTOMER,"QA")).save(CatalogItem("m",CatalogKind.METHOD,"SC"))
    val r=Hatch("h",LocalDate.parse("2026-12-01"),1,"c",12,"m",emptyMap())
    val id=UUID.randomUUID().toString()
    return w.save(r).addAttachment(Attachment(id,r.id,"qa.pdf","application/pdf",10,"a".repeat(64),"Attachments/2026/12/2026-12-01/Hatch-001-h/"+id+".pdf"))
 }
 @Test fun legacyEmptyNotesAndNewNotesRoundTrip(){
    val w=fixture();val id=w.attachments.single().id
    assertEquals(w,WorkbookRecovery.restore(Workbook.make(w)))
    val n=w.noteAttachment(id,"ملاحظة")
    assertEquals(n,WorkbookRecovery.restore(Workbook.make(n)))
    assertEquals(w.attachments.single().relativePath,n.attachments.single().relativePath)
    assertEquals(w,n.noteAttachment(id,""))
 }
 @Test(expected=IllegalArgumentException::class) fun oversizedNoteRejected(){val w=fixture();w.noteAttachment(w.attachments.single().id,"x".repeat(4001))}
 @Test(expected=IllegalArgumentException::class) fun unknownAttachmentRejected(){fixture().noteAttachment("missing","test")}
}
