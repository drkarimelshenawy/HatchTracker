package com.hatchtracker.app
import org.junit.Test
import org.junit.Assert.*
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
class WorkbookTest {
    @Test fun schemaAndSafeStrings(){
        val w=Workspace.seeded().save(CatalogItem("a",CatalogKind.CUSTOMER,"=A&B <X>"))
        val entries=mutableMapOf<String,String>()
        ZipInputStream(ByteArrayInputStream(Workbook.make(w))).use{z->while(true){val e=z.nextEntry?:break;entries[e.name]=z.readBytes().toString(Charsets.UTF_8);z.closeEntry()}}
        assertTrue(entries["xl/workbook.xml"]!!.contains("Attachments"))
        assertTrue(entries["xl/worksheets/sheet1.xml"]!!.contains("Innovax ND-IBD 2000 D"))
        assertTrue(entries["xl/worksheets/sheet2.xml"]!!.contains("=A&amp;B &lt;X&gt;"))
        assertFalse(entries["xl/worksheets/sheet2.xml"]!!.contains("<f>"))
        assertEquals(9,entries.keys.count{it.startsWith("xl/worksheets/")})
    }
}
