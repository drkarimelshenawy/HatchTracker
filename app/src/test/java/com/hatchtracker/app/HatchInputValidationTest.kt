package com.hatchtracker.app
import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDate
class HatchInputValidationTest {
    @Test fun blankOptionalAndArabicDigits(){
        val w=Workspace.seeded().copy(items=Workspace.seeded().items+CatalogItem("c",CatalogKind.CUSTOMER,"C")+CatalogItem("m",CatalogKind.METHOD,"M"))
        assertTrue(HatchInputValidation.errors(w,null,"2026-12-01","١","c","٢٠٠","m",mapOf("product-1" to "", "product-7" to "٩"),true).isEmpty())
        assertEquals("9.5",HatchInputValidation.quantity("٩٫٥")!!.toPlainString())
    }
    @Test fun invalidFieldsAreNamed(){
        val errors=HatchInputValidation.errors(Workspace.seeded(),null,"2026-12-01","","","0","",mapOf("product-7" to "-1"),true)
        assertEquals(setOf("number","customer","birds","method","product:product-7"),errors.keys)
    }
}
