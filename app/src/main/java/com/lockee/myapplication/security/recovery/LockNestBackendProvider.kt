package com.lockee.myapplication.security.recovery

import android.content.Context

/**
 * Service provider for obtaining the active [EmailVerificationBackend].
 * Supports test backend injection for unit tests without exposing secrets or mock fallbacks in production.
 */
object LockNestBackendProvider {

    private var testBackend: EmailVerificationBackend? = null

    fun getBackend(context: Context): EmailVerificationBackend {
        return testBackend ?: HttpEmailVerificationBackend(context.applicationContext)
    }

    /**
     * Injects a mock or test backend instance strictly for automated testing.
     */
    fun setTestBackend(backend: EmailVerificationBackend?) {
        testBackend = backend
    }
}

