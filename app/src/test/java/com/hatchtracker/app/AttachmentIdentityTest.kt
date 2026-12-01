package com.hatchtracker.app
import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDate
class AttachmentIdentityTest{
 private val base=Workspace.seeded().save(CatalogItem("c",CatalogKind.CUSTOMER,"Customer")).save(CatalogItem("m",CatalogKind.METHOD,"Method"))
 private val w=base.save(Hatch("h",LocalDate.parse("2026-12-01"),1,"c",100,"m",emptyMap()))
 private val a=Attachment("a","h","photo.jpg","image/jpeg",100,"a".repeat(64),"path/a.jpg")
 @Test fun repeatedContentOnSameHatchIsNotDuplicated(){
  val first=w.addAttachment(a)
  assertEquals(first,first.addAttachment(a.copy(id="b",relativePath="path/b.jpg")))
  assertEquals(first,first.addAttachment(a))
 }
 @Test fun sameContentOnDifferentHatchIsAllowed(){
  val first=w.addAttachment(a).save(w.records.single().copy(id="h2",number=2))
  assertEquals(2,first.addAttachment(a.copy(id="b",recordId="h2",relativePath="path/b.jpg")).attachments.size)
 }
 @Test(expected=IllegalArgumentException::class) fun missingRecordRejected(){w.addAttachment(a.copy(recordId="missing"))}
 @Test(expected=IllegalArgumentException::class) fun identifierCollisionRejected(){w.addAttachment(a).addAttachment(a.copy(sha256="b".repeat(64)))}
}
