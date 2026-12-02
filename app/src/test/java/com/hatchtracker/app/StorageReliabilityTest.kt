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
    @Test fun separatesApiConfigurationFromAuthorizationAndKeepsSafeProjectNumber(){
        val failure=StorageReliability.error(403,"""{"error":{"details":[{"reason":"SERVICE_DISABLED","metadata":{"consumer":"projects/85827306772"}}]}}""") as DriveServiceFailure
        assertEquals(DriveFailureKind.CONFIGURATION,failure.kind)
        assertEquals("85827306772",failure.consumer)
        assertTrue(failure.diagnostic().contains("DRIVE / 403"))
        assertEquals("GOOGLE-AUTH / 10",DriveAuthorizationFailure(10).diagnostic())
        assertTrue(StorageReliability.error(401,"{}") is DriveConsentRequired)
    }
    @Test fun doesNotExposeUntrustedConsumerMetadata(){
        val failure=StorageReliability.error(403,"""{"error":{"details":[{"reason":"SERVICE_DISABLED","metadata":{"consumer":"private@example.com"}}]}}""") as DriveServiceFailure
        assertNull(failure.consumer)
        assertFalse(failure.diagnostic().contains("@"))
    }
}
