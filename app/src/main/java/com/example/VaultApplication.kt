package com.example

import android.app.Application
import android.util.Log
import com.example.data.local.VaultDatabase
import com.example.data.local.VaultPreferences
import com.example.data.remote.VaultCloudRepository
import com.example.data.repository.VaultRepository
import com.example.security.KeystoreManager
import com.google.firebase.FirebaseApp

/**
 * Application entry point ensuring Firebase initializes safely before any Activity or Worker runs,
 * and holding process-scoped singletons so configuration changes never recreate repositories.
 */
class VaultApplication : Application() {

    val preferences: VaultPreferences by lazy { VaultPreferences(this) }
    val database: VaultDatabase by lazy { VaultDatabase.getInstance(this) }
    val keystoreManager: KeystoreManager by lazy { KeystoreManager(this) }
    val cloudRepository: VaultCloudRepository by lazy { VaultCloudRepository(this) }
    val vaultRepository: VaultRepository by lazy {
        VaultRepository(this, database, cloudRepository, keystoreManager)
    }

    override fun onCreate() {
        super.onCreate()
        try {
            if (FirebaseApp.getApps(this).isEmpty()) {
                FirebaseApp.initializeApp(this)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Firebase initialization skipped or failed: ${t.message}", t)
        }
    }

    companion object {
        private const val TAG = "VaultApplication"
    }
}
