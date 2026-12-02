package com.hatchtracker.app

/** Safe sequential handoff only. A shared document provider has no atomic cross-device CAS.
 * Reject a dirty local workspace rather than inventing an automatic merge or resurrecting deletions. */
internal object RemoteHandoff{
    fun requireClean(baseline:Workspace,local:Workspace,remote:Workspace){
        val before=WorkspaceCodec.validate(baseline)
        val current=WorkspaceCodec.validate(local)
        val next=WorkspaceCodec.validate(remote)
        check(current==before||current==next){"Local changes conflict with the shared workbook; keep both copies"}
        check(current!=next||before!=next){"Shared workbook has no new changes"}
    }
    fun withLocalReceipts(local:Workspace,remote:Workspace):Workspace{
        val known=local.attachments.associateBy{it.id}
        return WorkspaceCodec.validate(remote).copy(attachments=remote.attachments.map{a->
            val old=known[a.id]
            a.copy(verifiedTree=old?.verifiedTree?.takeIf{old.sha256==a.sha256&&old.relativePath==a.relativePath})
        })
    }
}
