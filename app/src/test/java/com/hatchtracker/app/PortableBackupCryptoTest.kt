package com.hatchtracker.app
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class PortableBackupCryptoTest {
    @Test fun authenticatedRoundTripAndTruncation(){
        val raw=ByteArray(1024*1024+17){(it%251).toByte()}
        val cipher=ByteArrayOutputStream()
        PortableBackupCrypto.encrypt(ByteArrayInputStream(raw),cipher,"test recovery password")
        val encrypted=cipher.toByteArray()
        val out=ByteArrayOutputStream()
        PortableBackupCrypto.decrypt(ByteArrayInputStream(encrypted),out,"test recovery password")
        assertArrayEquals(raw,out.toByteArray())
        assertTrue(runCatching{PortableBackupCrypto.decrypt(ByteArrayInputStream(encrypted.copyOf(encrypted.size-1)),ByteArrayOutputStream(),"test recovery password")}.isFailure)
        assertTrue(runCatching{PortableBackupCrypto.decrypt(ByteArrayInputStream(encrypted),ByteArrayOutputStream(),"wrong password")}.isFailure)
    }
}
