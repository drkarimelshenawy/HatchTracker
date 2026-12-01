package com.hatchtracker.app

internal object UserFacingErrors {
    fun message(raw:String,ar:Boolean):String{
        fun tr(a:String,b:String)=if(ar)a else b
        return when{
            raw.contains("duplicate",true)||raw.contains("already exists",true)->tr("الاسم أو رقم الهاتش مستخدم بالفعل. اختر قيمة أخرى.","This name or hatch number is already used. Choose another.")
            raw.contains("workspace changed",true)||raw.contains("changed since",true)->tr("تغيرت البيانات أثناء العمل. راجع أحدث نسخة قبل الحفظ.","The data changed while you were working. Review the latest version before saving.")
            raw.contains("permission",true)||raw.contains("denied",true)->tr("لم تتوفر صلاحية الوصول المطلوبة. راجع الأذونات.","The required access was not granted. Review permissions.")
            raw.contains("No viewer",true)||raw.contains("ActivityNotFound",true)->tr("لا يوجد تطبيق مناسب لفتح هذا الملف.","No compatible app is available to open this file.")
            raw.contains("network",true)||raw.contains("timeout",true)->tr("تحقق من الاتصال وحاول مرة أخرى.","Check your connection and try again.")
            raw.contains("For input string",true)||raw.contains("Failed requirement",true)->tr("راجع الحقول المطلوبة والقيم المدخلة.","Review required fields and entered values.")
            raw.contains("checksum",true)||raw.contains("hash mismatch",true)->tr("تعذر التحقق من سلامة الملف. لم يتم اعتماد النسخة.","The file could not be verified. The copy was not accepted.")
            ar&&raw.any{it in '\u0600'..'\u06ff'}&&raw.length<400->raw
            !ar&&raw in setOf("Some attachments failed. Successfully saved attachments were retained.","Could not open link","Review the hatch details and try again.")->raw
            else->tr("راجع البيانات أو إعدادات التخزين، ثم حاول مرة أخرى.","Review the data or storage settings, then try again.")
        }
    }
}
