package com.hatchtracker.app
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test
class ChildCreationJournalTest{
    private class Fake{
        var known=""
        var document:String?=null
        var loading=false
        var uncertain=false
        var renamed=false
        var creations=0
        fun call(create:Boolean=true)=ChildCreationJournal.resolve(known,create,
            {if(loading)throw IOException("Loading");document},
            {if(renamed)throw IOException("Renamed");it},
            {known=it},
            {creations++;document="content://test/document/123";if(uncertain)throw IOException("Response lost");document})
    }
    private fun rejected(block:()->Unit){try{block();fail("Expected IOException")}catch(_:IOException){}}
    @Test fun delayedListingNeverCreates(){val f=Fake();f.loading=true;rejected{f.call()};assertEquals(0,f.creations);assertEquals("",f.known)}
    @Test fun uncertainCreateRecoveredWithoutDuplicate(){val f=Fake();f.uncertain=true;rejected{f.call()};assertEquals("CREATING",f.known);f.loading=true;rejected{f.call()};f.loading=false;assertEquals(f.document,f.call());assertEquals(1,f.creations)}
    @Test fun uncertainMissingDoesNotCreateAgain(){val f=Fake();f.known="CREATING";rejected{f.call()};assertEquals(0,f.creations)}
    @Test fun knownDocumentBypassesLoadingButRejectsRename(){val f=Fake();val u=f.call();f.loading=true;assertEquals(u,f.call());f.renamed=true;rejected{f.call()};assertEquals(1,f.creations)}
    @Test fun readOnlyRecoveryNeverCreates(){val f=Fake();assertNull(f.call(false));assertEquals(0,f.creations)}
    @Test fun journalFailurePreventsCreate(){var count=0;rejected{ChildCreationJournal.resolve("",true,{null},{it},{throw IOException("Journal unavailable")},{count++;"doc"})};assertEquals(0,count)}
}
