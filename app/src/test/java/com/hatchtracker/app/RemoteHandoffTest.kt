package com.hatchtracker.app
import org.junit.Assert.*
import org.junit.Test
class RemoteHandoffTest{
    private val before=Workspace.seeded()
    private val incoming=before.save(CatalogItem("remote-c",CatalogKind.CUSTOMER,"Remote customer"))
    @Test fun cleanLocalCanReceive(){RemoteHandoff.requireClean(before,before,incoming)}
    @Test fun previouslyAcceptedIncomingCanRecoverReceipt(){RemoteHandoff.requireClean(before,incoming,incoming)}
    @Test(expected=IllegalStateException::class) fun localChangesRefused(){RemoteHandoff.requireClean(before,before.save(CatalogItem("local-c",CatalogKind.CUSTOMER,"Local customer")),incoming)}
    @Test(expected=IllegalStateException::class) fun noChangeRefused(){RemoteHandoff.requireClean(before,before,before)}
    @Test fun remotePreservesReviewedContent(){assertEquals(incoming,RemoteHandoff.withLocalReceipts(before,incoming))}
}
