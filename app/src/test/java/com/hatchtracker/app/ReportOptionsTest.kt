package com.hatchtracker.app
import org.junit.Test
import org.junit.Assert.*
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
class ReportOptionsTest{
    private fun parts(bytes:ByteArray):Map<String,String>{val m=mutableMapOf<String,String>();ZipInputStream(ByteArrayInputStream(bytes)).use{z->while(true){val e=z.nextEntry?:break;m[e.name]=z.readBytes().toString(Charsets.UTF_8)}};return m}
    @Test fun summaryOnlyOmitsIdentityAndRecords(){
        val w=Workspace.seeded().copy(profile=ProfessionalProfile(engineer="PRIVATE-ENGINEER"))
        val p=parts(Workbook.make(w,report=true,options=ReportOptions(identity=false,detailed=false)))
        assertFalse(p.values.any{it.contains("PRIVATE-ENGINEER")})
        assertFalse(p.getValue("xl/workbook.xml").contains("name=\"Records\""))
        assertTrue(p.getValue("xl/workbook.xml").contains("Customer totals"))
    }
}
