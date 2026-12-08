package com.tinhcd.myesalessfa.data.session

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.jan.supabase.annotations.SupabaseInternal
import io.github.jan.supabase.auth.createDefaultSettingsKey
import io.github.jan.supabase.auth.user.UserSession
import io.github.jan.supabase.createSupabaseClient
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import kotlin.time.ExperimentalTime

/**
 * The sign-in session kept sealed: it comes back as it went in, nothing on
 * disk shows the tokens, a session an earlier version kept in plain text is
 * moved across without signing anyone out, and one that no longer opens signs
 * the user out rather than failing.
 *
 * Android Keystore does not exist on the JVM, so the cipher here is the same
 * AES-GCM with a key held in memory; KeystoreSessionCipher only differs in
 * where the key lives.
 */
@OptIn(ExperimentalTime::class) // UserSession works out its expiry from the clock.
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class EncryptedSessionManagerTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val legacyKey = EncryptedSessionManager.legacyKey("https://abc.supabase.co")
    private val plainStore get() = context.getSharedPreferences("${context.packageName}_preferences", Context.MODE_PRIVATE)
    private val sealedStore get() = context.getSharedPreferences("auth_session", Context.MODE_PRIVATE)

    private val session =
        UserSession(accessToken = "eyJ.access.token", refreshToken = "refresh-123", expiresIn = 3600, tokenType = "bearer")

    private class MemoryCipher : SessionCipher {
        private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

        override fun encrypt(plain: ByteArray): ByteArray =
            Cipher.getInstance("AES/GCM/NoPadding").run {
                init(Cipher.ENCRYPT_MODE, key)
                iv + doFinal(plain)
            }

        override fun decrypt(sealed: ByteArray): ByteArray =
            Cipher.getInstance("AES/GCM/NoPadding").run {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, sealed, 0, 12))
                doFinal(sealed, 12, sealed.size - 12)
            }
    }

    private fun manager(cipher: SessionCipher = MemoryCipher()) =
        EncryptedSessionManager(context, cipher, legacyKey, io = UnconfinedTestDispatcher())

    /** Everything written to the app's preference files, as text. */
    private fun onDisk(): String = (plainStore.all.values + sealedStore.all.values).joinToString()

    @Before
    fun clear() {
        plainStore.edit { clear() }
        sealedStore.edit { clear() }
    }

    @Test
    fun `a saved session comes back as it went in`() = runTest {
        val sessions = manager()

        sessions.saveSession(session)

        assertEquals(session, sessions.loadSession())
    }

    @Test
    fun `nothing on disk shows the tokens`() = runTest {
        manager().saveSession(session)

        assertFalse(onDisk().contains("eyJ.access.token"))
        assertFalse(onDisk().contains("refresh-123"))
        assertFalse(onDisk().contains("access_token"))
    }

    // Checked against the library itself, which keeps the URL without its scheme:
    // a key worked out by hand missed the session on a real phone.
    @Test
    @OptIn(SupabaseInternal::class)
    fun `the plain session is looked for under the key supabase-kt itself gave it`() {
        val client = createSupabaseClient("https://abc.supabase.co", "publishable-key") {}

        assertEquals(createDefaultSettingsKey(client.supabaseUrl) + "-session", legacyKey)
        assertEquals("sb-abc-supabase-co-session", legacyKey)
    }

    @Test
    fun `a session kept in plain text by an earlier version is sealed, and the plain copy removed`() = runTest {
        val plain = Json { encodeDefaults = true }.encodeToString(UserSession.serializer(), session)
        plainStore.edit { putString(legacyKey, plain) }
        val sessions = manager()

        val loaded = sessions.loadSession()

        assertEquals("nobody is signed out by the update", session, loaded)
        assertNull(plainStore.getString(legacyKey, null))
        assertFalse(onDisk().contains("eyJ.access.token"))
        assertEquals("and it opens again from the sealed copy", session, sessions.loadSession())
    }

    @Test
    fun `a session that no longer opens is dropped, which signs the user out`() = runTest {
        manager().saveSession(session)
        // Another key: the phone was restored from a backup, or the file was copied.
        val elsewhere = manager(MemoryCipher())

        assertNull(elsewhere.loadSessionOrNull())
        assertNull(sealedStore.getString("session", null))
    }

    @Test
    fun `a session edited on disk does not open`() = runTest {
        val sessions = manager()
        sessions.saveSession(session)
        val stored = sealedStore.getString("session", null)!!
        val flipped = stored.replaceRange(20, 21, if (stored[20] == 'A') "B" else "A")
        sealedStore.edit { putString("session", flipped) }

        assertNull(sessions.loadSessionOrNull())
    }

    @Test
    fun `signing out removes the session, sealed and plain`() = runTest {
        val sessions = manager()
        sessions.saveSession(session)
        plainStore.edit { putString(legacyKey, "{}") }

        sessions.deleteSession()

        assertNull(sessions.loadSessionOrNull())
        assertEquals("", onDisk())
    }
}
