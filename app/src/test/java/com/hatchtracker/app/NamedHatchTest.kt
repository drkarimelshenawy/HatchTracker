package com.hatchtracker.app
import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import java.time.LocalDate
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class NamedHatchTest {
    private val day=LocalDate.parse("2026-12-02")
    private val old=Workspace.seeded().save(CatalogItem("c",CatalogKind.CUSTOMER,"وليد نصار")).save(CatalogItem("m",CatalogKind.METHOD,"يدوي"))
    private val named=old.save(CatalogItem("a",CatalogKind.HATCH,"دلتا مصر نيوهوب")).save(CatalogItem("b",CatalogKind.HATCH,"الوادي",pinned=true))
    private fun row(id:String,n:Int,h:String="")=Hatch(id,day,n,"c",100,"m",emptyMap(),hatchId=h)
    @Test fun legacyJsonAndWorkbookRoundTrip(){
        val w=old.save(row("old",1))
        val bytes=WorkspaceCodec.encode(w,true)
        assertEquals(1,JSONObject(bytes.toString(Charsets.UTF_8)).getInt("schema"))
        assertEquals(w,WorkspaceCodec.decode(bytes.toString(Charsets.UTF_8)))
        assertEquals(w,WorkbookRecovery.restore(Workbook.make(w)))
        assertEquals("Hatch 1",w.hatchName(w.records.single()))
    }
    @Test fun namedOperationsAndCounterRoundTrip(){
        val w=named.save(row("one",1,"a")).save(row("two",2,"a")).save(row("three",3,"b"))
        assertEquals(4,w.nextNumber(day));assertEquals(1,w.nextNumber(day.plusDays(1)))
        assertEquals(3,w.summarize(w.records).hatches)
        assertEquals(2,w.filtered(day,day,hatch="a").size)
        assertEquals("دلتا مصر نيوهوب",w.hatchName(w.records.first()))
        val bytes=WorkspaceCodec.encode(w,true)
        assertEquals(2,JSONObject(bytes.toString(Charsets.UTF_8)).getInt("schema"))
        assertEquals(w,WorkspaceCodec.validate(WorkspaceCodec.decode(bytes.toString(Charsets.UTF_8))))
        assertEquals(w,WorkbookRecovery.restore(Workbook.make(w)))
        val parts=mutableMapOf<String,String>()
        ZipInputStream(ByteArrayInputStream(Workbook.make(w,w.records,true))).use{z->while(true){val e=z.nextEntry?:break;parts[e.name]=z.readBytes().toString(Charsets.UTF_8);z.closeEntry()}}
        assertTrue(parts.getValue("xl/workbook.xml").contains("Hatch totals"))
        assertTrue(parts.values.any{it.contains("دلتا مصر نيوهوب")})
    }
    @Test fun pinnedOrderFuzzySearchAndRename(){
        val items=named.items.filter{it.kind==CatalogKind.HATCH}
        assertEquals("b",CatalogSearch.matches(items,"").first().id)
        assertEquals("a",CatalogSearch.matches(items,"دلتا").first().id)
        assertEquals("a",CatalogSearch.matches(items,"دلتب").first().id)
        assertEquals(CatalogSearch.normalize("أحمد"),CatalogSearch.normalize("احمد"))
        val w=named.save(row("one",1,"a")).save(items.first().copy(name="دلتا الجديدة"))
        assertEquals("دلتا الجديدة",w.hatchName(w.records.single()))
        assertEquals("b",w.moveCatalog("b",-1).items.filter{it.kind==CatalogKind.HATCH}.first().id)
    }
    @Test fun archivingAndDeletionPreserveHistory(){
        val w=named.save(row("one",1,"a"))
        assertThrows(IllegalArgumentException::class.java){w.removeCatalog("a")}
        val archived=w.save(w.items.first{it.id=="a"}.copy(archived=true))
        assertEquals("دلتا مصر نيوهوب",archived.hatchName(archived.records.single()))
        assertThrows(IllegalArgumentException::class.java){archived.save(row("two",2,"a"))}
        assertEquals(1,archived.removeCatalog("b").records.size)
        assertThrows(IllegalArgumentException::class.java){named.save(CatalogItem("c2",CatalogKind.HATCH,"  الوادي  "))}
    }
    @Test fun requiredSelectionAndExistingLegacyData(){
        val issues=HatchInputValidation.errors(named,null,day.toString(),"1","c","100","m",emptyMap(),true,"")
        assertTrue(issues.containsKey("hatch"))
        assertTrue(HatchInputValidation.errors(named,null,day.toString(),"1","c","100","m",emptyMap(),true,"a").isEmpty())
    }
}
