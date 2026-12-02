package com.hatchtracker.app

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.math.BigDecimal

class HatchDraftTest {
    private val day=LocalDate.parse("2026-12-02")
    private val w=Workspace.seeded()
        .save(CatalogItem("c",CatalogKind.CUSTOMER,"وليد نصار"))
        .save(CatalogItem("m",CatalogKind.METHOD,"يدوي"))
        .save(CatalogItem("h",CatalogKind.HATCH,"دلتا مصر نيوهوب"))
    private fun row(id:String,n:Int=1)=Hatch(id,day,n,"c",100,"m",mapOf("product-1" to BigDecimal("2.50")),"notes","h")
    @Test fun rawIncompleteTextRoundTrips(){
        val d=HatchDraft.start(w,null,day).copy(hatch=DraftChoice(text="دلتا"),customer=DraftChoice("c","وليد نصار"),
            method=DraftChoice(text="يد"),birds="١٢",notes="ملاحظة\nغير مكتملة",amounts=mapOf("product-1" to "١٫","product-2" to ""),savedAt=123)
        assertEquals(d,HatchDraftCodec.decode(HatchDraftCodec.encode(d)))
        assertEquals("new",d.key);assertTrue(w.records.isEmpty());assertEquals(0,w.summarize(w.records).hatches)
        assertFalse(WorkspaceCodec.encode(w,true).toString(Charsets.UTF_8).contains("غير مكتملة"))
    }
    @Test fun newDraftRecomputesNumberAndRecognizesCommittedRecord(){
        val d=HatchDraft.start(w,null,day)
        assertEquals("1",d.number(w,null))
        val other=w.save(row("another"))
        assertEquals("2",d.number(other,null))
        val saved=other.save(row(d.recordId,2))
        assertTrue(d.committed(saved));assertFalse(d.committed(other))
        assertEquals(d.recordId,HatchDraftCodec.decode(HatchDraftCodec.encode(d)).recordId)
    }
    @Test fun editDraftDetectsChangedOrDeletedOriginal(){
        val record=row("original");val current=w.save(record)
        val d=HatchDraft.start(current,record,day).copy(notes="new note")
        assertEquals("edit:original",d.key);assertFalse(d.conflicts(current))
        assertTrue(d.conflicts(w));assertTrue(d.conflicts(current.save(record.copy(birds=200))))
        val intended=record.copy(notes=d.notes)
        val pending=d.copy(submittedFingerprint=HatchDraft.fingerprint(intended))
        assertTrue(pending.committed(current.save(intended)));assertFalse(pending.committed(current))
        assertEquals(record,current.records.single())
    }
    @Test fun fingerprintStableAcrossMapOrderAndDifferentFields(){
        val a=row("r").copy(consumption=linkedMapOf("product-1" to BigDecimal("2"),"product-2" to BigDecimal("3")))
        val b=a.copy(consumption=a.consumption.toList().reversed().toMap())
        assertEquals(HatchDraft.fingerprint(a),HatchDraft.fingerprint(b))
        assertNotEquals(HatchDraft.fingerprint(a),HatchDraft.fingerprint(a.copy(notes="different")))
    }
    @Test fun independentEditAndNewDraftKeys(){
        val record=row("r");val current=w.save(record)
        val a=HatchDraft.start(current,record,day);val b=HatchDraft.start(current,null,day)
        assertNotEquals(a.key,b.key);assertNotEquals(a.recordId,b.recordId)
        assertEquals("1",a.number(current,record));assertEquals("2",b.number(current,null))
    }
}
