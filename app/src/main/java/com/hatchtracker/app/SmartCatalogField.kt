package com.hatchtracker.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties

/** One editable field with a trailing arrow. The popup does not steal keyboard focus. */
@Composable internal fun SmartCatalogField(label:String,w:Workspace,kind:CatalogKind,selected:String,change:(String)->Unit,ar:Boolean,busy:Boolean,add:(CatalogItem,(String)->Unit)->Unit){
    fun tr(a:String,b:String)=if(ar)a else b
    val items=w.items.filter{it.kind==kind}
    val chosen=items.firstOrNull{it.id==selected}
    var query by rememberSaveable(kind){mutableStateOf(chosen?.name.orEmpty())}
    var open by remember{mutableStateOf(false)}
    var all by remember{mutableStateOf(false)}
    var fieldWidth by remember{mutableIntStateOf(0)}
    val density=LocalDensity.current
    LaunchedEffect(chosen?.id,chosen?.name){if(chosen!=null)query=chosen.name}
    val available=items.filter{!it.archived||it.id==selected}
    val matches=CatalogSearch.matches(available,if(all)"" else query)
    val normalized=CatalogSearch.normalize(query)
    val exact=items.firstOrNull{CatalogSearch.normalize(it.name)==normalized}
    Box(Modifier.fillMaxWidth()){
        OutlinedTextField(value=query,onValueChange={v->
            query=v;change("");all=false;open=true
        },label={Text(label)},placeholder={Text(tr("اكتب أو اختر","Type or choose"))},enabled=!busy,singleLine=true,
            modifier=Modifier.fillMaxWidth().onSizeChanged{fieldWidth=it.width}.onFocusChanged{if(!it.isFocused)open=false},
            shape=RoundedCornerShape(14.dp),
            trailingIcon={IconButton(enabled=!busy,onClick={if(open&&all)open=false else{all=true;open=true}}){
                Text(if(open)"▴" else "▾",color=MaterialTheme.colorScheme.primary)
            }})
        DropdownMenu(expanded=open&&!busy,onDismissRequest={open=false},properties=PopupProperties(focusable=false),
            modifier=Modifier.width(with(density){fieldWidth.toDp()}).heightIn(max=300.dp)){
            matches.forEach{i->
                DropdownMenuItem(text={Text((if(i.pinned)"★  " else "")+i.name+(if(i.archived)tr(" (مؤرشف)"," (archived)") else ""))},onClick={query=i.name;change(i.id);open=false})
            }
            if(!all&&normalized.isNotEmpty()&&exact==null){
                DropdownMenuItem(text={Text(tr("إضافة «","Add “")+query.trim()+tr("»","”"),color=MaterialTheme.colorScheme.primary)},onClick={
                    val item=CatalogItem(Workspace.newId(),kind,query.trim())
                    add(item){id->query=item.name;change(id);open=false}
                })
            }else if(!all&&normalized.isNotEmpty()&&exact?.archived==true&&exact.id!=selected){
                DropdownMenuItem(text={Text(tr("استعادة واختيار «","Restore and select “")+exact.name+tr("»","”"))},onClick={add(exact.copy(archived=false)){id->query=exact.name;change(id);open=false}})
            }
            if(matches.isEmpty()&&(all||normalized.isEmpty()))DropdownMenuItem(text={Text(tr("اكتب اسمًا للإضافة","Type a name to add"))},onClick={open=false})
        }
    }
}
