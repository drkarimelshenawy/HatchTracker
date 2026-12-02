package com.hatchtracker.app

import android.content.Context

/** Private per-device preferences, isolated from sync and saved work. Synchronous commit
 * for each user edit, so closing the process does not depend on a debounce or lifecycle callback. */
internal class HatchDraftStore(context:Context){
    private val prefs=context.getSharedPreferences("hatch-drafts-v1",Context.MODE_PRIVATE)
    fun read(key:String):HatchDraft?=prefs.getString(key,null)?.let{HatchDraftCodec.decode(it).also{d->require(d.key==key)}}
    fun list():List<HatchDraft> = prefs.all.keys.sorted().mapNotNull{read(it)}.sortedByDescending{it.savedAt}
    fun save(d:HatchDraft):HatchDraft{
        val value=d.copy(savedAt=System.currentTimeMillis())
        check(prefs.edit().putString(value.key,HatchDraftCodec.encode(value)).commit()){"Draft write failed"}
        return value
    }
    /** Compare record id to prevent an obsolete editor clearing a newer draft. */
    fun clear(d:HatchDraft,exact:Boolean=false){
        val stored=read(d.key)?:return
        check(stored.recordId==d.recordId&&(!exact||stored==d)){"Draft changed"}
        check(prefs.edit().remove(d.key).commit()){"Draft clear failed"}
    }
}
