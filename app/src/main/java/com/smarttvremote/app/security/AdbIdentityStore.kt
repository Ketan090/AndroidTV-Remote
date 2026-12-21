package com.smarttvremote.app.security

import android.content.Context
import java.io.File

/**
 * Persistent RSA identity used for the TV's debugging bridge (ADB).
 *
 * This is deliberately separate from the per-TV TLS identities in
 * [IdentityVault]. Android's `adbd` remembers authorized keys per TV, so the
 * phone must present the same ADB key every time. Tying the ADB key to a
 * per-TV TLS identity meant that pairing a TV again generated a new RSA key
 * and the TV asked for debugging authorization all over again.
 *
 * The key pair is generated once on the phone and sealed with AES-256-GCM
 * under the Android Keystore master key (see [KeystoreSealer]). It survives
 * app restarts and TV re-pairing, so each TV only needs to authorize this
 * phone once.
 */
class AdbIdentityStore(
    context: Context,
    private val sealer: KeystoreSealer = KeystoreSealer(),
) {

    private val file = File(context.applicationContext.filesDir, ADB_IDENTITY_FILE)

    /** Loads the stored key or generates and stores a new one exactly once. */
    @Synchronized
    fun getOrCreate(clientName: String): ClientIdentity {
        load()?.let { return it }
        val created = ClientIdentityFactory.create(clientName)
        save(created)
        return created
    }

    @Synchronized
    fun load(): ClientIdentity? {
        if (!file.isFile) return null
        return runCatching {
            IdentityCodec.decode(sealer.unseal(file.readBytes()))
        }.getOrNull()
    }

    @Synchronized
    fun save(identity: ClientIdentity) {
        val sealed = sealer.seal(IdentityCodec.encode(identity))
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeBytes(sealed)
        if (!temp.renameTo(file)) {
            file.writeBytes(sealed)
            temp.delete()
        }
    }

    /** Deletes the stored key; the next connection will generate a new one. */
    @Synchronized
    fun reset() {
        runCatching { file.delete() }
    }

    private companion object {
        const val ADB_IDENTITY_FILE = "adb_identity.identity"
    }
}
