package com.hatchtracker.app
import org.junit.Assert.*
import org.junit.Test
class StorageReliabilityTest {
    @Test fun distinguishesForbiddenReasons(){
        assertEquals(DriveFailureKind.CONFIGURATION,StorageReliability.classify(403,setOf("accessNotConfigured")))
        assertEquals(DriveFailureKind.CONFIGURATION,StorageReliability.classify(403,setOf("SERVICE_DISABLED")))
        assertEquals(DriveFailureKind.QUOTA,StorageReliability.classify(403,setOf("storageQuotaExceeded")))
        assertEquals(DriveFailureKind.THROTTLED,StorageReliability.classify(403,setOf("rateLimitExceeded")))
        assertEquals(DriveFailureKind.FORBIDDEN,StorageReliability.classify(403,emptySet()))
        assertEquals(DriveFailureKind.NETWORK,StorageReliability.classify(503,emptySet()))
        assertEquals(DriveFailureKind.NOT_FOUND,StorageReliability.classify(404,emptySet()))
    }
    @Test fun folderRequiresReadAndWrite(){
        assertTrue(StorageReliability.canWriteFolder(true,true,false))
        assertFalse(StorageReliability.canWriteFolder(false,true,false))
        assertFalse(StorageReliability.canWriteFolder(true,false,false))
        assertFalse(StorageReliability.canWriteFolder(true,true,true))
    }
}
