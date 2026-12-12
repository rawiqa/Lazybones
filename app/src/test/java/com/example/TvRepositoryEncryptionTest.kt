package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.TvDevice
import com.example.core.model.TvPlatform
import com.example.security.AesGcmSecretCipher
import com.example.security.CertificatePinStore
import com.example.security.InMemoryPinStorage
import com.example.storage.LazybonesDatabase
import com.example.storage.SavedTvEntity
import com.example.storage.TvRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import javax.crypto.KeyGenerator

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TvRepositoryEncryptionTest {

    private val tv = TvDevice(
        id = "SAMSUNG_192.168.1.60",
        name = "Samsung",
        manufacturer = "Samsung",
        ipAddress = "192.168.1.60",
        port = 8002,
        platform = TvPlatform.SAMSUNG_TIZEN,
        pairingToken = "samsung-token-xyz"
    )

    private fun db() = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        LazybonesDatabase::class.java
    ).allowMainThreadQueries().build()

    private fun cipher(): AesGcmSecretCipher {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        return AesGcmSecretCipher { key }
    }

    @Test
    fun token_isEncryptedInDatabase_andDecryptedByRepository() = runTest {
        val db = db()
        val repo = TvRepository(db.savedTvDao(), cipher())
        repo.saveConnectedTv(tv)

        val raw = db.savedTvDao().findById(tv.id)!!.pairingToken!!
        assertTrue(raw.startsWith("enc1:"))
        assertFalse(raw.contains("samsung-token-xyz"))
        assertEquals("samsung-token-xyz", repo.findById(tv.id)!!.pairingToken)
        assertEquals("samsung-token-xyz", repo.savedTvs.first().single().pairingToken)
        db.close()
    }

    @Test
    fun legacyPlaintextToken_isStillReadable() = runTest {
        val db = db()
        db.savedTvDao().upsertTv(SavedTvEntity.fromTvDevice(tv))
        val repo = TvRepository(db.savedTvDao(), cipher())
        assertEquals("samsung-token-xyz", repo.findById(tv.id)!!.pairingToken)
        db.close()
    }

    @Test
    fun undecryptableToken_becomesNull_insteadOfCrashing() = runTest {
        val db = db()
        TvRepository(db.savedTvDao(), cipher()).saveConnectedTv(tv)
        val otherKeyRepo = TvRepository(db.savedTvDao(), cipher())
        val loaded = otherKeyRepo.findById(tv.id)
        assertNotNull(loaded)
        assertNull(loaded!!.pairingToken)
        db.close()
    }

    @Test
    fun removeTv_forgetsPinnedCertificate() = runTest {
        val db = db()
        val storage = InMemoryPinStorage()
        storage.put("192.168.1.60", "aa")
        storage.put("192.168.1.99", "bb")
        val repo = TvRepository(db.savedTvDao(), cipher(), CertificatePinStore(storage))
        repo.saveConnectedTv(tv)
        repo.removeTv(tv.id)
        assertNull(storage.get("192.168.1.60"))
        assertEquals("bb", storage.get("192.168.1.99"))
        db.close()
    }
}
