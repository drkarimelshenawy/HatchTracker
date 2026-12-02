package com.hatchtracker.app
import java.io.IOException

/** Pure decision core of v0.3 SAF journal. Exceptions from provider listing must propagate. */
internal object ChildCreationJournal {
    const val CREATING="CREATING"
    fun resolve(known:String,allowCreate:Boolean,lookup:()->String?,verify:(String)->String,persist:(String)->Unit,create:()->String?):String? {
        if(known.isNotEmpty()&&known!=CREATING)return verify(known)
        val found=lookup()
        if(found!=null){require(found.isNotBlank()&&found!=CREATING);persist(found);return found}
        if(!allowCreate)return null
        if(known==CREATING)throw IOException("Previous create uncertain; never recreate automatically")
        persist(CREATING)
        val created=create()?:throw IOException("Provider denied or uncertain create")
        require(created.isNotBlank()&&created!=CREATING)
        persist(created)
        return verify(created)
    }
}
