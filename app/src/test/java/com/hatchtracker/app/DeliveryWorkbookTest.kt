package com.hatchtracker.app
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.math.BigDecimal
import java.util.UUID
class DeliveryWorkbookTest{
    @Test fun generateActualWorkbooksForIndependentReader(){
        val day=LocalDate.parse("2026-12-01")
        val id="00000000-0000-4000-8000-000000000001"
        val w=Workspace.seeded()
            .save(CatalogItem("c",CatalogKind.CUSTOMER,"عميل اختبار"))
            .save(CatalogItem("m",CatalogKind.METHOD,"SC"))
            .save(Hatch("h1",day,1,"c",12000,"m",mapOf("product-1" to BigDecimal("1.25")),"=1+1"))
            .save(Hatch("h2",day,2,"c",18000,"m",mapOf("product-1" to BigDecimal("2.75")),"QA synthetic"))
            .addAttachment(Attachment(id,"h1","qa.pdf","application/pdf",12,"a".repeat(64),"Attachments/2026/12/2026-12-01/Hatch-001-h1/"+id+".pdf",notes="مرفق اختبار"))
            .copy(profile=ProfessionalProfile(engineer="QA Engineer"),reportDefaults=ReportOptions(notes=false))
        val master=Workbook.make(w)
        assertEquals(w,WorkbookRecovery.restore(master))
        val options=ReportOptions(attachmentReferences=true)
        val logo=File("src/main/res/drawable-nodpi/hatch_logo_light.png").readBytes()
        val report=Workbook.make(w,w.records,true,options,"2026-12-01",logo)
        val out=File(checkNotNull(System.getProperty("hatchtracker.qa.samples"))).apply{mkdirs()}
        File(out,"HatchTracker-sample-master.xlsx").writeBytes(master)
        File(out,"HatchTracker-sample-report.xlsx").writeBytes(report)
        File(out,"HatchTracker-sample-summary.xlsx").writeBytes(Workbook.make(w,w.records,true,ReportOptions(identity=false,detailed=false,notes=false),"2026-12-01"))
    }
}
