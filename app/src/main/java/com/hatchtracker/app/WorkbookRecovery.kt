package com.hatchtracker.app
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import java.util.Base64

/** Strict import of app-generated, unmodified XLSX. Unknown or externally changed files are rejected,
 * never silently overwritten. Visible rows are checked against regenerated workbook parts. */
object WorkbookRecovery {
    private const val LIMIT=64*1024*1024
    private fun parts(bytes:ByteArray):Map<String,ByteArray>{
        require(bytes.size<=LIMIT)
        val map=linkedMapOf<String,ByteArray>();var total=0
        ZipInputStream(ByteArrayInputStream(bytes)).use{z->
            while(true){
                val e=z.nextEntry?:break
                require(!e.isDirectory&&!map.containsKey(e.name)&&map.size<40)
                val out=ByteArrayOutputStream();val buffer=ByteArray(16384)
                while(true){val n=z.read(buffer);if(n<0)break;total+=n;require(total<=LIMIT);out.write(buffer,0,n)}
                map[e.name]=out.toByteArray();z.closeEntry()
            }
        }
        return map
    }
    fun restore(bytes:ByteArray):Workspace{
        val supplied=parts(bytes)
        val recovery=supplied["xl/worksheets/sheet9.xml"]?.toString(Charsets.UTF_8)?:error("No compatible recovery sheet")
        require(!recovery.contains("<!DOCTYPE",true))
        val strings=Regex("<t xml:space=\"preserve\">([^<]*)</t>").findAll(recovery).map{it.groupValues[1]}.toList()
        require(strings.firstOrNull()=="HatchTracker portable recovery v1")
        val json=Base64.getDecoder().decode(strings.drop(1).joinToString("")).toString(Charsets.UTF_8)
        val w=WorkspaceCodec.validate(WorkspaceCodec.decode(json))
        val expected=parts(Workbook.make(w))
        check(supplied.keys==expected.keys&&supplied.all{(key,value)->value.contentEquals(expected.getValue(key))}){"Workbook was externally modified or is incompatible; no data changed"}
        return w
    }
}
