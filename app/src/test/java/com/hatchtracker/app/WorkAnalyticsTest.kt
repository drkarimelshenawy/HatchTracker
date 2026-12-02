package com.hatchtracker.app

import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class WorkAnalyticsTest {
    private fun date(s:String)=LocalDate.parse(s)
    private val w=Workspace.seeded()
        .save(CatalogItem("c1",CatalogKind.CUSTOMER,"Customer A"))
        .save(CatalogItem("c2",CatalogKind.CUSTOMER,"Customer B"))
        .save(CatalogItem("h1",CatalogKind.HATCH,"Delta"))
        .save(CatalogItem("h2",CatalogKind.HATCH,"Valley"))
        .save(CatalogItem("m",CatalogKind.METHOD,"SC"))
        .let{it.save(it.items.first{p->p.id=="product-1"}.copy(unit="vials"))}
        .let{it.save(it.items.first{p->p.id=="product-2"}.copy(unit="ml"))}
    private fun row(id:String,day:String,no:Int,h:String,c:String,birds:Long,product:String="product-1",qty:String="1")=
        Hatch(id,date(day),no,c,birds,"m",mapOf(product to BigDecimal(qty)),hatchId=h)
    private val fixture=w.save(row("p","2026-11-29",1,"h1","c1",100,qty="1.25"))
        .save(row("a","2026-12-01",1,"h1","c1",300,qty="2.50"))
        .save(row("b","2026-12-01",2,"h1","c1",200,qty="1.25"))
        .save(row("c","2026-12-02",1,"h2","c2",700,"product-2","12.5"))
        .save(row("legacy","2026-12-02",2,"","c2",50))
        .save(row("later","2026-12-03",1,"h2","c2",999))
    private val range=AnalyticsRange(date("2026-12-01"),date("2026-12-02"))
    @Test fun equalLengthAndActualCounts(){
        val a=WorkAnalytics.calculate(fixture,range)
        assertEquals(AnalyticsRange(date("2026-11-29"),date("2026-11-30")),a.previousRange)
        assertEquals(1250L,a.current.birds);assertEquals(100L,a.previous.birds)
        assertEquals(4,a.current.records);assertEquals(2,a.current.hatches);assertEquals(2,a.current.customers);assertEquals(2,a.current.days);assertEquals(1,a.current.unnamedRecords)
        assertEquals("h2",a.hatches.first().id);assertEquals("h1",WorkAnalytics.rank(a.hatches,true).first().id)
        assertEquals("c2",a.customers.first().id)
        assertEquals(6,a.months.size);assertEquals(date("2026-12-02"),a.months.last().range.to)
        assertEquals(1250L,a.months.last().birds);assertEquals(100L,a.months[4].birds)
    }
    @Test fun exactQuantitiesAndUnitsNotCombined(){
        val a=WorkAnalytics.calculate(fixture,range)
        val p=a.products.first{it.id=="product-1"};val q=a.products.first{it.id=="product-2"}
        assertEquals(0,BigDecimal("4.75").compareTo(p.current));assertEquals(0,BigDecimal("1.25").compareTo(p.previous))
        assertEquals("vials",p.unit);assertEquals("ml",q.unit);assertEquals(0,BigDecimal("12.5").compareTo(q.current))
        assertEquals(0,BigDecimal.ZERO.compareTo(q.previous))
    }
    @Test fun allFiltersApplyToPreviousAndTrend(){
        val a=WorkAnalytics.calculate(fixture,range,AnalyticsFilters("c1","product-1","m","h1"))
        assertEquals(500L,a.current.birds);assertEquals(100L,a.previous.birds)
        assertEquals(500L,a.months.last().birds);assertEquals(1,a.products.size);assertEquals(4,a.filters.size)
    }
    @Test fun noInventedPercentageAndLeapYear(){
        assertNull(WorkAnalytics.percent(100,0));assertNull(WorkAnalytics.percent(0,0))
        assertEquals(BigDecimal("-50.0"),WorkAnalytics.percent(50,100))
        assertEquals(BigDecimal("100.0"),WorkAnalytics.percent(200,100))
        val leap=AnalyticsRange(date("2024-02-01"),date("2024-02-29"))
        assertEquals(29L,leap.days);assertEquals(29L,leap.preceding().days)
        assertEquals(date("2024-01-31"),leap.preceding().to)
        val empty=WorkAnalytics.calculate(w,range)
        assertEquals(0L,empty.current.birds);assertTrue(empty.months.all{it.birds==0L})
    }
    @Test fun analyticsReportOptionalAndMasterUnchanged(){
        val a=WorkAnalytics.calculate(fixture,range)
        val rows=fixture.filtered(range.from,range.to)
        val master=Workbook.make(fixture)
        assertArrayEquals(master,Workbook.make(fixture,analytics=a))
        assertEquals(fixture,WorkbookRecovery.restore(master))
        fun parts(bytes:ByteArray):Map<String,String>{
            val result=mutableMapOf<String,String>()
            ZipInputStream(ByteArrayInputStream(bytes)).use{z->while(true){val e=z.nextEntry?:break;result[e.name]=z.readBytes().toString(Charsets.UTF_8);z.closeEntry()}}
            return result
        }
        val normal=parts(Workbook.make(fixture,rows,true))
        val extra=parts(Workbook.make(fixture,rows,true,analytics=a))
        assertFalse(normal.getValue("xl/workbook.xml").contains("Period comparison"))
        assertTrue(extra.getValue("xl/workbook.xml").contains("Period comparison"))
        assertTrue(extra.getValue("xl/workbook.xml").contains("Usage comparison"))
        assertTrue(extra.values.any{it.contains("4.75")&&it.contains("vials")})
        assertTrue(extra.values.any{it.contains("12.5")&&it.contains("ml")})
    }
}
