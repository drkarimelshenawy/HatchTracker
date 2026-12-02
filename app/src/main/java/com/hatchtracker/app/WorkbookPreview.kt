package com.hatchtracker.app

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

internal data class WorkbookPage(val rows:List<List<String>>,val more:Boolean)
internal object WorkbookSheetReader{
    fun read(bytes:ByteArray,sheet:Int,page:Int):WorkbookPage{
        require(sheet in 1..8&&page>=0)
        val first=page*30+1
        ZipInputStream(ByteArrayInputStream(bytes)).use{zip->
            while(true){
                val entry=zip.nextEntry?:break
                if(entry.name!="xl/worksheets/sheet"+sheet+".xml")continue
                val xml=android.util.Xml.newPullParser()
                xml.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES,true)
                xml.setInput(zip,"UTF-8")
                val rows=mutableListOf<List<String>>()
                var row=0;var cells=mutableListOf<String>();var col=0;var more=false
                while(xml.eventType!=XmlPullParser.END_DOCUMENT){
                    if(xml.eventType==XmlPullParser.START_TAG)when(xml.name){
                        "row"->{row=xml.getAttributeValue(null,"r")?.toIntOrNull()?:row+1;cells=mutableListOf();if(row>=first+30){more=true;break}}
                        "c"->{val ref=xml.getAttributeValue(null,"r").orEmpty();col=0;ref.takeWhile{it in 'A'..'Z'}.forEach{col=col*26+(it-'A')+1};col=(col-1).coerceAtLeast(0)}
                        "t","v"->{val v=xml.nextText();if(row in first until first+30&&col<256){while(cells.size<=col)cells.add("");cells[col]=v}}
                    }
                    if(xml.eventType==XmlPullParser.END_TAG&&xml.name=="row"&&row in first until first+30)rows.add(cells.toList())
                    xml.next()
                }
                return WorkbookPage(rows,more)
            }
        }
        error("Worksheet unavailable")
    }
}
@Composable internal fun WorkbookPreviewDialog(bytes:ByteArray,ar:Boolean,close:()->Unit){
    fun tr(a:String,b:String)=if(ar)a else b
    val names=listOf("Records","Customers","Products","Methods","Profile","Settings","Attachments","Summary")
    var sheet by remember{mutableIntStateOf(1)}
    var page by remember{mutableIntStateOf(0)}
    var result by remember{mutableStateOf<WorkbookPage?>(null)}
    var failed by remember{mutableStateOf(false)}
    LaunchedEffect(sheet,page){result=null;failed=false;try{result=withContext(Dispatchers.IO){WorkbookSheetReader.read(bytes,sheet,page)}}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){failed=true}}
    Dialog(onDismissRequest=close,properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)){
        Surface(Modifier.fillMaxWidth().padding(12.dp).heightIn(max=650.dp),shape=MaterialTheme.shapes.large){
            Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text(tr("معاينة ملف Excel — قراءة فقط","Excel preview — read only"),style=MaterialTheme.typography.titleMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    names.forEachIndexed{i,name->FilterChip(selected=sheet==i+1,onClick={sheet=i+1;page=0},label={Text(name)})}
                }
                Box(Modifier.weight(1f,fill=false).fillMaxWidth().heightIn(min=140.dp)){
                    val current=result
                    if(failed)Text(tr("تعذر عرض الورقة.","Could not preview worksheet."))
                    else if(current==null)CircularProgressIndicator()
                    else Column(Modifier.horizontalScroll(rememberScrollState()).verticalScroll(rememberScrollState())){
                        current.rows.forEach{row->Row{row.forEach{value->Surface(Modifier.width(112.dp).heightIn(min=32.dp),border=androidx.compose.foundation.BorderStroke(0.5.dp,MaterialTheme.colorScheme.outlineVariant)){Text(value,Modifier.padding(6.dp),maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall)}}}}
                    }
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                    TextButton(enabled=page>0,onClick={page--}){Text(tr("السابق","Previous"))}
                    Text((page+1).toString())
                    TextButton(enabled=result?.more==true,onClick={page++}){Text(tr("التالي","Next"))}
                }
                Text(tr("للأعمدة بعد 256 أو النص الكامل افتح الملف في Excel.","For columns beyond 256 or full text, open in Excel."),style=MaterialTheme.typography.labelSmall)
                Button(onClick=close,modifier=Modifier.fillMaxWidth()){Text(tr("تم","Done"))}
            }
        }
    }
}
