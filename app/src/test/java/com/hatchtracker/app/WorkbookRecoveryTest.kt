package com.hatchtracker.app
import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDate
import java.math.BigDecimal
class WorkbookRecoveryTest {
    @Test fun roundTrip(){
        val w=Workspace.seeded().save(CatalogItem("c",CatalogKind.CUSTOMER,"عميل")).save(CatalogItem("m",CatalogKind.METHOD,"SC"))
            .save(Hatch("h",LocalDate.parse("2026-12-01"),1,"c",1000,"m",mapOf("product-1" to BigDecimal("2.25")),"ملاحظات"))
        assertEquals(w,WorkbookRecovery.restore(Workbook.make(w)))
    }
    @Test(expected=IllegalStateException::class) fun invalidInput(){WorkbookRecovery.restore(byteArrayOf(1,2,3))}
    @Test(expected=IllegalArgumentException::class) fun duplicateNumbers(){val w=Workspace.seeded().save(CatalogItem("c",CatalogKind.CUSTOMER,"C")).save(CatalogItem("m",CatalogKind.METHOD,"M"));val h=Hatch("h",LocalDate.now(),1,"c",1,"m",emptyMap());WorkspaceCodec.validate(w.copy(records=listOf(h,h.copy(id="h2"))))}
}
