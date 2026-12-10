package com.hatchtracker.app

import org.junit.Test
import org.junit.Assert.*
import java.math.BigDecimal
import java.time.LocalDate
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class CustomerFeedbackTest {
    @Test fun numericTypingAndUnitTotals() {
        listOf("", "12", "١٢", "2.5", "٢٫٥", "0,", ".").forEach {
            assertTrue(it, CustomerFeedback.quantityInput(it))
        }
        listOf("abc", "-1", "+1", "1e3", "1.2.3", " 1", "1 2").forEach {
            assertFalse(it, CustomerFeedback.quantityInput(it))
        }
        val products = listOf(
            CatalogItem("a", CatalogKind.PRODUCT, "A", "ampoules"),
            CatalogItem("b", CatalogKind.PRODUCT, "B", "ampoules"),
            CatalogItem("c", CatalogKind.PRODUCT, "C", "ml")
        )
        assertEquals(mapOf("ampoules" to BigDecimal("4.0"), "ml" to BigDecimal("9")),
            CustomerFeedback.totals(products, mapOf("a" to BigDecimal("1.5"), "b" to BigDecimal("2.5"), "c" to BigDecimal("9"))))
    }

    @Test fun legacyProductsAndMethodsStayRecoverable() {
        val w = Workspace.seeded()
            .save(CatalogItem("c", CatalogKind.CUSTOMER, "Customer"))
            .save(CatalogItem("manual", CatalogKind.METHOD, "يدوي"))
            .save(CatalogItem("machine", CatalogKind.METHOD, "Machine"))
            .save(CatalogItem("legacy", CatalogKind.METHOD, "SC"))
        val day = LocalDate.parse("2026-12-10")
        val old = Hatch("old",day,1,"c",50,"legacy",mapOf("product-7" to BigDecimal("2")))
        val withRecord=w.save(old)
        val spray=w.items.first{it.id=="product-7"}
        assertFalse(CustomerFeedback.visibleProduct(spray,emptyMap()))
        assertTrue(CustomerFeedback.visibleProduct(spray,mapOf("product-7" to "2")))
        assertTrue(CustomerFeedback.reportProducts(w.items,listOf(old)).any{it.id=="product-7"})
        assertFalse(CustomerFeedback.reportProducts(w.items,emptyList()).any{it.id=="product-7"})
        assertEquals("manual",CustomerFeedback.findMethod(w,CustomerFeedback.Injection.MANUAL)?.id)
        assertEquals("machine",CustomerFeedback.findMethod(w,CustomerFeedback.Injection.MACHINE)?.id)
        assertFalse(CustomerFeedback.allowedMethod(w,"legacy",null))
        assertTrue(CustomerFeedback.allowedMethod(w,"legacy",old))
        assertEquals(withRecord,WorkbookRecovery.restore(Workbook.make(withRecord)))
    }

    @Test fun reportUsesNumericTotalsAndExplicitInjectionTypes() {
        val day=LocalDate.parse("2026-12-10")
        val w=Workspace.seeded()
            .save(CatalogItem("c",CatalogKind.CUSTOMER,"Customer"))
            .save(CatalogItem("m",CatalogKind.METHOD,"يدوي"))
            .save(CatalogItem("n",CatalogKind.METHOD,"مكن"))
            .save(Hatch("a",day,1,"c",100,"m",mapOf("product-1" to BigDecimal("2"),"product-2" to BigDecimal("3"))))
            .save(Hatch("b",day,2,"c",200,"n",mapOf("product-1" to BigDecimal("4"))))
        val entries=mutableMapOf<String,String>()
        ZipInputStream(ByteArrayInputStream(Workbook.make(w,w.records,true))).use{z->
            while(true){val e=z.nextEntry?:break;entries[e.name]=z.readBytes().toString(Charsets.UTF_8);z.closeEntry()}
        }
        val records=entries.getValue("xl/worksheets/sheet4.xml")
        val summary=entries.getValue("xl/worksheets/sheet2.xml")
        assertTrue(records.contains("Injection type"))
        assertTrue(records.contains("يدوي / Manual"))
        assertTrue(records.contains("مكن / Machine"))
        assertFalse(records.contains("Spray"))
        assertFalse(records.contains("Other"))
        assertTrue(records.contains("Total quantity (unit unspecified)"))
        assertTrue(records.contains("<c r=\"L2\" s=\"3\"><v>5</v></c>"))
        assertTrue(records.contains("<f>SUM(L2:L3)</f>"))
        assertTrue(summary.contains("Flock size — يدوي / Manual"))
        assertTrue(summary.contains("Flock size — مكن / Machine"))
        assertEquals(w,WorkbookRecovery.restore(Workbook.make(w)))
    }
}
