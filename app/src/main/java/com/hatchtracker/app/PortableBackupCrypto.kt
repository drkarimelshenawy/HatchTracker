package com.hatchtracker.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.*
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Portable, authenticated archive. The password is never written to an archive.
 * Chunked GCM keeps memory bounded; authenticated zero-length terminator detects truncation. */
internal object PortableBackupCrypto {
    private val magic="HTBK2".toByteArray(Charsets.US_ASCII)
    private const val CHUNK=1024*1024
    private const val MAX=600L*1024*1024
    private val random=SecureRandom()
    private fun key(password:String,salt:ByteArray):SecretKey {
        require(password.length in 8..256)
        val spec=PBEKeySpec(password.toCharArray(),salt,310000,256)
        try{return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded,"AES")}
        finally{spec.clearPassword()}
    }
    private fun cipher(mode:Int,key:SecretKey,header:ByteArray,prefix:ByteArray,index:Int,size:Int):Cipher {
        val nonce=java.nio.ByteBuffer.allocate(12).put(prefix).putInt(index).array()
        val aad=java.nio.ByteBuffer.allocate(8).putInt(index).putInt(size).array()
        return Cipher.getInstance("AES/GCM/NoPadding").apply{init(mode,key,GCMParameterSpec(128,nonce));updateAAD(header);updateAAD(aad)}
    }
    fun encrypt(input:InputStream,output:OutputStream,password:String) {
        val salt=ByteArray(16).also(random::nextBytes)
        val prefix=ByteArray(8).also(random::nextBytes)
        val header=magic+salt+prefix
        val secret=key(password,salt)
        val out=DataOutputStream(BufferedOutputStream(output))
        out.write(header)
        val buf=ByteArray(CHUNK)
        var index=0;var total=0L
        while(true){
            var count=0
            while(count<buf.size){val n=input.read(buf,count,buf.size-count);if(n<0)break;if(n>0)count+=n}
            total+=count;require(total<=MAX)
            out.writeInt(count)
            out.write(cipher(Cipher.ENCRYPT_MODE,secret,header,prefix,index++,count).doFinal(buf,0,count))
            if(count==0)break
        }
        out.flush()
    }
    fun decrypt(input:InputStream,output:OutputStream,password:String) {
        val src=DataInputStream(BufferedInputStream(input))
        val header=ByteArray(magic.size+24).also{src.readFully(it)}
        require(header.copyOfRange(0,magic.size).contentEquals(magic)){"Unsupported encrypted archive"}
        val salt=header.copyOfRange(magic.size,magic.size+16)
        val prefix=header.copyOfRange(magic.size+16,header.size)
        val secret=key(password,salt)
        var index=0;var total=0L
        while(true){
            val n=src.readInt();require(n in 0..CHUNK)
            total+=n;require(total<=MAX)
            val data=ByteArray(n+16).also{src.readFully(it)}
            val decoded=cipher(Cipher.DECRYPT_MODE,secret,header,prefix,index++,n).doFinal(data)
            require(decoded.size==n)
            if(n==0){require(src.read()==-1){"Unexpected trailing archive data"};break}
            output.write(decoded)
        }
        output.flush()
    }
}

/** Device-only encrypted password storage. Reinstallation requires the user's original password. */
internal object BackupPasswordVault {
    private const val ALIAS="ht-portable-backup-password-v1"
    private fun prefs(c:Context)=c.getSharedPreferences("ht-backup-key",Context.MODE_PRIVATE)
    private fun key():SecretKey {
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        return (ks.getKey(ALIAS,null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").run{
            init(KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());generateKey()
        }
    }
    @Synchronized fun set(c:Context,password:String){
        require(password.length in 8..256)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply{init(Cipher.ENCRYPT_MODE,key())}
        val payload=cipher.doFinal(password.toByteArray(Charsets.UTF_8))
        check(prefs(c).edit().putString("value",android.util.Base64.encodeToString(cipher.iv+payload,android.util.Base64.NO_WRAP)).commit())
    }
    @Synchronized fun get(c:Context):String?=runCatching{
        val raw=prefs(c).getString("value",null)?:return null
        val value=android.util.Base64.decode(raw,android.util.Base64.NO_WRAP)
        require(value.size>28)
        Cipher.getInstance("AES/GCM/NoPadding").run{
            init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,value.copyOfRange(0,12)))
            doFinal(value.copyOfRange(12,value.size)).toString(Charsets.UTF_8)
        }
    }.getOrNull()
}

internal object SmartArchives {
    fun hash(w:Workspace):String {
        val p=WorkspaceCodec.validate(w)
        val canonical=p.copy(records=p.records.sortedBy{it.id}.map{it.copy(consumption=it.consumption.toSortedMap())},attachments=p.attachments.sortedBy{it.id})
        return SafJournal.sha(WorkspaceCodec.encode(canonical,true))
    }
    fun create(c:Context,w:Workspace,password:String):File {
        val zip=File.createTempFile("ht-private-", ".zip",c.cacheDir)
        val encrypted=File.createTempFile("ht-private-", ".htb",c.cacheDir)
        try{
            zip.outputStream().use{BackupArchive(c).create(w,it)}
            zip.inputStream().use{i->encrypted.outputStream().use{o->PortableBackupCrypto.encrypt(i,o,password);o.fd.sync()}}
            val check=inspect(c,encrypted,password)
            try{require(hash(check.workspace)==hash(w)){"Archive verification failed"}}finally{check.close()}
            return encrypted
        }catch(e:Exception){encrypted.delete();throw e}finally{zip.delete()}
    }
    fun inspect(c:Context,file:File,password:String?,legacyAllowed:Boolean=false):BackupArchive.Preview {
        val zip=File.createTempFile("ht-private-", ".zip",c.cacheDir)
        try{
            val legacy=file.inputStream().use{it.read()==0x50&&it.read()==0x4b}
            if(legacy){require(legacyAllowed);return file.inputStream().use{BackupArchive(c).inspect(it)}}
            val secret=password?:throw IOException("Backup password required")
            file.inputStream().use{i->zip.outputStream().use{o->PortableBackupCrypto.decrypt(i,o,secret)}}
            return zip.inputStream().use{BackupArchive(c).inspect(it)}
        }finally{zip.delete()}
    }
    fun copyLimited(input:InputStream,output:OutputStream){
        val buf=ByteArray(32768);var count=0L
        while(true){val n=input.read(buf);if(n<0)break;count+=n;require(count<=610L*1024*1024){"Archive size limit"};output.write(buf,0,n)}
    }
}
