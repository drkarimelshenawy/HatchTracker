package com.hatchtracker.app
import org.junit.Test
import org.junit.Assert.*
class PortableSettingsTest {
    @Test fun defaultsRoundTripAndOldWorkbookStillRestores(){
        val seed=Workspace.seeded()
        assertNull(WorkbookRecovery.restore(Workbook.make(seed)).reportDefaults)
        val o=ReportOptions(identity=false,notes=false,detailed=false,attachmentReferences=true,companyLogo=false,photos=true)
        val w=seed.copy(reportDefaults=o)
        assertTrue(w.pristine())
        assertEquals(w,WorkbookRecovery.restore(Workbook.make(w)))
        assertEquals(w,WorkspaceCodec.decode(WorkspaceCodec.encode(w,true).toString(Charsets.UTF_8)))
    }
    @Test fun catalogDataIsNotPristine(){assertFalse(Workspace.seeded().save(CatalogItem("c",CatalogKind.CUSTOMER,"QA")).pristine())}
}
