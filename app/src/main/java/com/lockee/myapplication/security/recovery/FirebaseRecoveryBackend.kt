package com.lockee.myapplication.security.recovery

import com.google.android.gms.tasks.Task
import com.google.firebase.Firebase
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.functions.functions
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

data class AuthorizeRecoveryResponse(
    val recoveryToken: String,
    val expiresInSeconds: Int
)

data class FinalizeRecoveryResponse(
    val success: Boolean,
    val message: String
)

object FirebaseRecoveryBackend {

    private fun getFunctions(): FirebaseFunctions {
        return Firebase.functions("us-central1")
    }

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCoroutine { cont ->
        addOnSuccessListener { cont.resume(it) }
        addOnFailureListener { cont.resumeWithException(it) }
    }

    suspend fun authorizeMasterPinRecovery(deviceId: String): Result<AuthorizeRecoveryResponse> {
        return try {
            val data = hashMapOf(
                "deviceId" to deviceId
            )
            val result = getFunctions()
                .getHttpsCallable("authorizeMasterPinRecovery")
                .call(data)
                .awaitTask()

            @Suppress("UNCHECKED_CAST")
            val map = result.data as? Map<String, Any?>
                ?: return Result.failure(IllegalStateException("Invalid response from server"))

            val token = map["recoveryToken"] as? String
                ?: return Result.failure(IllegalStateException("Missing recoveryToken in response"))
            val expiresIn = (map["expiresInSeconds"] as? Number)?.toInt() ?: 900

            Result.success(AuthorizeRecoveryResponse(token, expiresIn))
        } catch (e: FirebaseFunctionsException) {
            val userMsg = when (e.code) {
                FirebaseFunctionsException.Code.RESOURCE_EXHAUSTED ->
                    e.message ?: "Too many recovery attempts. Please wait before trying again."
                FirebaseFunctionsException.Code.UNAUTHENTICATED ->
                    "Recent re-authentication required. Please re-enter your password."
                FirebaseFunctionsException.Code.PERMISSION_DENIED ->
                    e.message ?: "Permission denied. Please verify your email first."
                else -> e.message ?: "Recovery authorization failed."
            }
            Result.failure(Exception(userMsg, e))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun finalizeMasterPinRecovery(
        recoveryToken: String,
        deviceId: String,
        idempotencyKey: String
    ): Result<FinalizeRecoveryResponse> {
        return try {
            val data = hashMapOf(
                "recoveryToken" to recoveryToken,
                "deviceId" to deviceId,
                "idempotencyKey" to idempotencyKey
            )
            val result = getFunctions()
                .getHttpsCallable("finalizeMasterPinRecovery")
                .call(data)
                .awaitTask()

            @Suppress("UNCHECKED_CAST")
            val map = result.data as? Map<String, Any?>
                ?: return Result.failure(IllegalStateException("Invalid response from server"))

            val success = map["success"] as? Boolean ?: true
            val message = map["message"] as? String ?: "PIN recovery finalized successfully."

            Result.success(FinalizeRecoveryResponse(success, message))
        } catch (e: FirebaseFunctionsException) {
            val userMsg = when (e.code) {
                FirebaseFunctionsException.Code.NOT_FOUND ->
                    "Invalid or expired recovery authorization."
                FirebaseFunctionsException.Code.PERMISSION_DENIED ->
                    e.message ?: "Recovery authorization does not match this user or device."
                FirebaseFunctionsException.Code.DEADLINE_EXCEEDED ->
                    "Recovery authorization expired. Please restart PIN recovery."
                FirebaseFunctionsException.Code.FAILED_PRECONDITION ->
                    "Recovery token already used. Please request a new recovery authorization."
                else -> e.message ?: "Recovery finalization failed."
            }
            Result.failure(Exception(userMsg, e))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
