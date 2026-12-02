package com.hatchtracker.app
import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDate
import java.math.BigDecimal
class HatchDomainTest {
    private val day=LocalDate.parse("2026-12-01")
    private val base=Workspace.seeded().save(CatalogItem("c",CatalogKind.CUSTOMER,"Customer")).save(CatalogItem("m",CatalogKind.METHOD,"Method"))
    private fun hatch(id:String,n:Int,day:LocalDate=this.day)=Hatch(id,day,n,"c",12000,"m",mapOf("product-1" to BigDecimal("1.25")))
    @Test fun originalProductsAndDailyNumbers(){assertEquals(8,Workspace.seeded().items.size);val w=base.save(hatch("a",1)).save(hatch("b",2));assertEquals(3,w.nextNumber(day));assertEquals(1,w.nextNumber(day.plusDays(1)))}
    @Test(expected=IllegalArgumentException::class) fun duplicateNumberRejected(){base.save(hatch("a",1)).save(hatch("b",1))}
    @Test fun sameNumberDifferentDay(){assertEquals(2,base.save(hatch("a",1)).save(hatch("b",1,day.plusDays(1))).records.size)}
    @Test fun totalsExact(){val w=base.save(hatch("a",1)).save(hatch("b",2));val t=w.summarize(w.filtered(day,day));assertEquals(24000L,t.birds);assertEquals(2,t.hatches);assertEquals(1,t.customers);assertEquals(BigDecimal("2.50"),t.consumption["product-1"])}
    @Test fun archiveRetainsHistoricalLink(){val w=base.save(hatch("a",1)).save(base.items.first{it.id=="c"}.copy(archived=true));assertEquals("c",w.records.single().customerId);assertEquals(1,w.filtered(day,day,"c").size)}
    @Test(expected=IllegalArgumentException::class) fun duplicateCustomer(){base.save(CatalogItem("c2",CatalogKind.CUSTOMER," customer "))}
    @Test(expected=IllegalArgumentException::class) fun unitChangeAfterUseRejected(){base.save(hatch("a",1)).save(base.items.first{it.id=="product-1"}.copy(unit="vial"))}
}
