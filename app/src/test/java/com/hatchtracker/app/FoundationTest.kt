package com.hatchtracker.app
import org.junit.Assert.*
import org.junit.Test
class FoundationTest {
    @Test fun storageIndependent() {
        val p = Preferences().withStorage(StorageKind.EXCEL, StorageChoice(StorageTarget.DRIVE, "content://test"))
        assertEquals(StorageTarget.LOCAL, p.attachments.target)
        assertTrue(p.excel.configured)
        assertFalse(StorageChoice(StorageTarget.DRIVE).configured)
    }
    @Test fun onboardingCompletion() {
        var p = Preferences()
        repeat(6) { p = p.advance() }
        assertTrue(p.completed)
        assertEquals(5, p.step)
    }
    @Test fun appCoreRejectsForeignStoppedAndInvalid() {
        val r = AppCoreContract.Release(2,"hatchtracker","android","production","published",2,false,0,
            "https://github.com/drkarimelshenawy/HatchTracker/releases/download/v2/app.apk",1024,"a".repeat(64),"b".repeat(64))
        assertTrue(AppCoreContract.eligible(r,1,1))
        assertFalse(AppCoreContract.eligible(r.copy(stopped=true),1,1))
        assertFalse(AppCoreContract.eligible(r.copy(projectId="sona3"),1,1))
        assertFalse(AppCoreContract.eligible(r.copy(url="https://example.org/app.apk"),1,1))
        assertFalse(AppCoreContract.eligible(r,2,1))
    }
}
