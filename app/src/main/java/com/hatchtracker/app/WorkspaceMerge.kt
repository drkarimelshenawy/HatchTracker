package com.hatchtracker.app

/** Three-way reconciliation by stable identity. Ambiguous edits, deletions, catalog ordering,
 * duplicate hatch numbers and invalid references are conflicts, never silent overwrites. */
internal object WorkspaceMerge {
    private fun <T> choose(base:T,local:T,remote:T):T=when{
        local==remote->local
        local==base->remote
        remote==base->local
        else->throw SmartStorageConflict()
    }
    private fun <T> mergeList(base:List<T>,local:List<T>,remote:List<T>,id:(T)->String):List<T>{
        val b=base.associateBy(id);val l=local.associateBy(id);val r=remote.associateBy(id)
        val keys=(b.keys+l.keys+r.keys)
        return keys.mapNotNull{key->choose(b[key],l[key],r[key])}
    }
    fun merge(base:Workspace,local:Workspace,remote:Workspace):Workspace{
        val b=WorkspaceCodec.validate(base);val l=WorkspaceCodec.validate(local);val r=WorkspaceCodec.validate(remote)
        val items=mergeList(b.items,l.items,r.items,CatalogItem::id)
        val byId=items.associateBy{it.id}
        val common=b.items.map{it.id}.filter{it in byId&&l.items.any{x->x.id==it}&&r.items.any{x->x.id==it}}
        val order=choose(common,l.items.map{it.id}.filter{it in common},r.items.map{it.id}.filter{it in common})
        val ordered=(order+l.items.map{it.id}+r.items.map{it.id}+items.map{it.id}).distinct().mapNotNull{byId[it]}
        val result=Workspace(ordered,mergeList(b.records,l.records,r.records,Hatch::id),
            mergeList(b.attachments,l.attachments,r.attachments,Attachment::id),
            choose(b.profile,l.profile,r.profile),choose(b.reportDefaults,l.reportDefaults,r.reportDefaults))
        return try{WorkspaceCodec.validate(result)}catch(e:Exception){throw SmartStorageConflict()}
    }
    fun head(revisions:List<DriveSmartStorage.Revision>):DriveSmartStorage.Revision?{
        val ids=revisions.map{it.entry.revision}
        if(ids.toSet().size!=ids.size||revisions.any{it.parent!=null&&it.parent !in ids})throw SmartStorageConflict()
        val parents=revisions.mapNotNull{it.parent}.toSet()
        val heads=revisions.filter{it.entry.revision !in parents}
        if(heads.size>1||(revisions.isNotEmpty()&&heads.isEmpty()))throw SmartStorageConflict()
        val head=heads.firstOrNull()?:return null
        val seen=mutableSetOf<String>()
        var current:DriveSmartStorage.Revision?=head
        while(current!=null){val rev=current.entry.revision?:throw SmartStorageConflict();if(!seen.add(rev))throw SmartStorageConflict();val p=current.parent;current=revisions.firstOrNull{it.entry.revision==p}}
        if(seen.size!=revisions.size)throw SmartStorageConflict()
        return head
    }
}
