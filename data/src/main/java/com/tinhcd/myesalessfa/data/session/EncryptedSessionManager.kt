package com.tinhcd.myesalessfa.data.session

import android.content.Context
import android.util.Base64
import androidx.core.content.edit
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.security.GeneralSecurityException

/**
 * Where supabase-kt keeps the sign-in session (the access and refresh tokens),
 * sealed by [cipher]. Its default kept them as plain JSON in the app's shared
 * preferences, readable by anything that can copy the app's files: a rooted
 * phone, a backup tool, a forensic dump.
 *
 * A session saved in plain text by an earlier version is sealed on first load
 * and the plain copy removed, so updating the app signs nobody out. One that
 * no longer opens (the key went with a restore to another phone, or the file
 * was edited) is dropped: the user signs in again, which is the safe outcome.
 */
class EncryptedSessionManager(
    context: Context,
    private val cipher: SessionCipher,
    /** The key the plain session was kept under: see [legacyKey]. */
    private val legacyKey: String,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : SessionManager {

    private val sealedStore = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** supabase-kt's default store: the app's default shared preferences. */
    private val plainStore = context.getSharedPreferences("${context.packageName}_preferences", Context.MODE_PRIVATE)

    override suspend fun saveSession(session: UserSession) = withContext(io) {
        val sealed = cipher.encrypt(json.encodeToString(UserSession.serializer(), session).encodeToByteArray())
        sealedStore.edit { putString(KEY, Base64.encodeToString(sealed, Base64.NO_WRAP)) }
    }

    override suspend fun loadSession(): UserSession = withContext(io) {
        val stored = sealedStore.getString(KEY, null)
            ?: return@withContext movePlainSession() ?: error("No session stored")
        try {
            val plain = cipher.decrypt(Base64.decode(stored, Base64.NO_WRAP)).decodeToString()
            json.decodeFromString(UserSession.serializer(), plain)
        } catch (e: GeneralSecurityException) {
            sealedStore.edit { remove(KEY) }
            throw IllegalStateException("The stored session does not open with this phone's key", e)
        } catch (e: IllegalArgumentException) {
            // Not Base64, or not a session: SerializationException is one of these.
            sealedStore.edit { remove(KEY) }
            throw IllegalStateException("The stored session is unreadable", e)
        }
    }

    override suspend fun deleteSession() = withContext(io) {
        sealedStore.edit { remove(KEY) }
        plainStore.edit { remove(legacyKey) }
    }

    /** A session an earlier version saved in plain text, sealed now; the plain copy goes either way. */
    @Suppress("SwallowedException") // A plain copy that is not a session is nothing to keep.
    private suspend fun movePlainSession(): UserSession? {
        val plain = plainStore.getString(legacyKey, null) ?: return null
        plainStore.edit { remove(legacyKey) }
        val session = try {
            json.decodeFromString(UserSession.serializer(), plain)
        } catch (e: IllegalArgumentException) {
            return null
        }
        saveSession(session)
        return session
    }

    companion object {
        private const val FILE = "auth_session"
        private const val KEY = "session"

        private val json = Json {
            encodeDefaults = true
            ignoreUnknownKeys = true
        }

        /**
         * The key supabase-kt's default session manager used for this project:
         * createDefaultSettingsKey plus "-session", made from the URL as the
         * client keeps it, which is without its scheme (SupabaseClientBuilder
         * splits off "https://"). For https://abc.supabase.co: sb-abc-supabase-co-session.
         */
        fun legacyKey(supabaseUrl: String): String {
            val url = supabaseUrl.split("//").last().removeSuffix("/")
            return "sb-${url.replace('/', '-').replace('.', '-')}-session"
        }
    }
}
