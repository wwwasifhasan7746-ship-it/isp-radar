package com.example.data.remote

import android.content.Context
import android.util.Log
import com.example.R
import com.example.domain.model.CredentialRedactor
import com.example.domain.model.RemoteAuditLogEntry
import com.example.domain.model.RemoteSession
import com.example.domain.model.RemoteSessionStatus
import com.example.domain.model.RemoteTunnelFrame
import com.example.domain.model.RouterQuickActionType
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.UUID

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?,
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = try {
        Firebase.auth.currentUser
    } catch (_: Exception) {
        null
    }

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

class RemoteRouterRepository(
    private val db: FirebaseFirestore,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth by lazy { Firebase.auth }
    private val random = SecureRandom()

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google before starting Remote Router Access.")

    fun generateRandomSixDigitCode(): String {
        val value = random.nextInt(900_000) + 100_000
        return value.toString()
    }

    suspend fun createAdminSession(adminNameInput: String): Result<RemoteSession> {
        var docPath = "remote_sessions"
        return try {
            val uid = requireUserId()
            val adminName = adminNameInput.trim().ifBlank { "ISP Support Admin" }.take(80)
            val code = generateRandomSixDigitCode()
            val nowMs = System.currentTimeMillis()
            val expiresAtMs = nowMs + OTP_EXPIRY_MS
            val docRef = db.collection("remote_sessions").document(code)
            docPath = docRef.path

            val payload = mapOf(
                "code" to code,
                "adminUid" to uid,
                "adminName" to adminName,
                "status" to RemoteSessionStatus.WAITING.name,
                "participantUids" to listOf(uid),
                "expiresAtEpochMs" to expiresAtMs,
                "sessionDeadlineEpochMs" to 0L,
                "lastActionSummary" to "Generated 6-digit one-time code",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()

            recordAuditLogInternal(
                sessionCode = code,
                adminUid = uid,
                adminName = adminName,
                actorUid = uid,
                participantUids = listOf(uid),
                action = "CODE_GENERATED",
                whatChanged = "Generated 6-digit code (expires in 10 minutes)",
            )

            Result.success(
                RemoteSession(
                    id = code,
                    code = code,
                    adminUid = uid,
                    adminName = adminName,
                    status = RemoteSessionStatus.WAITING.name,
                    participantUids = listOf(uid),
                    expiresAtEpochMs = expiresAtMs,
                    sessionDeadlineEpochMs = 0L,
                    lastActionSummary = "Generated 6-digit one-time code",
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun joinSessionAsCustomer(
        codeInput: String,
        customerNameInput: String,
        customerPhoneInput: String,
        gatewayIp: String,
        routerBrand: String,
        routerFound: Boolean,
        wifiSsid: String?,
        wifiSignalDbm: Int?,
        phoneModel: String,
        tunnelEndpoint: String,
    ): Result<RemoteSession> {
        val code = codeInput.trim()
        val docPath = "remote_sessions/$code"
        return try {
            val uid = requireUserId()
            require(Regex("^[0-9]{6}$").matches(code)) { "Enter a valid 6-digit code." }
            val docRef = db.collection("remote_sessions").document(code)
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                return Result.failure(IllegalArgumentException("Code not found. Ask your ISP hotline for a valid 6-digit code."))
            }

            val existing = snapshot.toObject(
                RemoteSession::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            ) ?: return Result.failure(IllegalStateException("Unable to parse session details."))

            val nowMs = System.currentTimeMillis()
            if (existing.statusEnum() != RemoteSessionStatus.WAITING) {
                return Result.failure(IllegalStateException("This 6-digit code has already been used or closed."))
            }
            if (existing.expiresAtEpochMs in 1..nowMs) {
                docRef.update(
                    mapOf(
                        "status" to RemoteSessionStatus.EXPIRED.name,
                        "lastActionSummary" to "Code expired after 10 minutes",
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
                return Result.failure(IllegalStateException("This 6-digit code expired. Ask support to generate a new code."))
            }

            val cleanName = customerNameInput.trim().ifBlank { "Customer" }.take(80)
            val cleanPhone = customerPhoneInput.trim().take(32)
            val cleanGateway = gatewayIp.trim().take(64)
            val cleanBrand = routerBrand.trim().ifBlank { "Generic" }.take(40)
            val cleanSsid = wifiSsid?.trim()?.takeIf { it.isNotEmpty() }?.take(64)
            val cleanDbm = wifiSignalDbm?.takeIf { it in -150..0 }
            val cleanPhoneModel = phoneModel.trim().ifBlank { "Android" }.take(80)
            val cleanEndpoint = tunnelEndpoint.trim().take(160)
            val participants = listOf(existing.adminUid, uid)
            val deadlineMs = nowMs + SESSION_MAX_DURATION_MS
            val summary = CredentialRedactor.redact(
                "Customer '$cleanName' connected ($cleanBrand at $cleanGateway)"
            )

            val updates = mapOf(
                "status" to RemoteSessionStatus.CONNECTED.name,
                "customerUid" to uid,
                "customerName" to cleanName,
                "customerPhone" to cleanPhone,
                "routerGatewayIp" to cleanGateway,
                "routerBrand" to cleanBrand,
                "routerFound" to routerFound,
                "wifiSsid" to cleanSsid,
                "wifiSignalDbm" to cleanDbm,
                "phoneModel" to cleanPhoneModel,
                "tunnelEndpoint" to cleanEndpoint,
                "participantUids" to participants,
                "sessionDeadlineEpochMs" to deadlineMs,
                "lastActionSummary" to summary,
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }

            docRef.update(updates).await()

            recordAuditLogInternal(
                sessionCode = code,
                adminUid = existing.adminUid,
                adminName = existing.adminName,
                actorUid = uid,
                participantUids = participants,
                action = "CUSTOMER_CONNECTED",
                whatChanged = summary,
            )

            Result.success(
                existing.copy(
                    id = code,
                    status = RemoteSessionStatus.CONNECTED.name,
                    customerUid = uid,
                    customerName = cleanName,
                    customerPhone = cleanPhone,
                    routerGatewayIp = cleanGateway,
                    routerBrand = cleanBrand,
                    routerFound = routerFound,
                    wifiSsid = cleanSsid,
                    wifiSignalDbm = cleanDbm,
                    phoneModel = cleanPhoneModel,
                    tunnelEndpoint = cleanEndpoint,
                    participantUids = participants,
                    sessionDeadlineEpochMs = deadlineMs,
                    lastActionSummary = summary,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateRouterGatewayAndBrand(
        session: RemoteSession,
        gatewayIp: String,
        routerBrand: String,
        routerFound: Boolean,
        auditAction: String,
        summaryText: String,
    ): Result<Unit> {
        val docPath = "remote_sessions/${session.code}"
        return try {
            val uid = requireUserId()
            val cleanGateway = gatewayIp.trim().take(64)
            val cleanBrand = routerBrand.trim().ifBlank { "Generic" }.take(40)
            val safeSummary = CredentialRedactor.redact(summaryText).take(240)

            db.collection("remote_sessions")
                .document(session.code)
                .update(
                    mapOf(
                        "routerGatewayIp" to cleanGateway,
                        "routerBrand" to cleanBrand,
                        "routerFound" to routerFound,
                        "lastActionSummary" to safeSummary,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()

            recordAuditLogInternal(
                sessionCode = session.code,
                adminUid = session.adminUid,
                adminName = session.adminName,
                actorUid = uid,
                participantUids = session.participantUids.ifEmpty { listOf(session.adminUid) },
                action = auditAction.take(64),
                whatChanged = safeSummary,
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun disconnectSession(
        session: RemoteSession,
        reason: String,
    ): Result<Unit> {
        val docPath = "remote_sessions/${session.code}"
        return try {
            val uid = requireUserId()
            val safeReason = CredentialRedactor.redact(reason).ifBlank { "Session disconnected" }
            val docRef = db.collection("remote_sessions").document(session.code)

            docRef.update(
                mapOf(
                    "status" to RemoteSessionStatus.DISCONNECTED.name,
                    "lastActionSummary" to safeReason,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()

            recordAuditLogInternal(
                sessionCode = session.code,
                adminUid = session.adminUid,
                adminName = session.adminName,
                actorUid = uid,
                participantUids = session.participantUids.ifEmpty { listOf(session.adminUid) },
                action = "DISCONNECTED",
                whatChanged = safeReason,
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun expireSession(session: RemoteSession): Result<Unit> {
        val docPath = "remote_sessions/${session.code}"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("remote_sessions").document(session.code)
            docRef.update(
                mapOf(
                    "status" to RemoteSessionStatus.EXPIRED.name,
                    "lastActionSummary" to "Code expired after 10 minutes",
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()

            recordAuditLogInternal(
                sessionCode = session.code,
                adminUid = session.adminUid,
                adminName = session.adminName,
                actorUid = uid,
                participantUids = session.participantUids.ifEmpty { listOf(session.adminUid) },
                action = "CODE_EXPIRED",
                whatChanged = "One-time 6-digit code expired after 10 minutes",
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun sendTunnelFrame(
        session: RemoteSession,
        actionType: RouterQuickActionType,
        targetPath: String,
        sanitizedPayload: String,
        auditActionLabel: String,
        redactedAuditSummary: String,
    ): Result<String> {
        val frameId = "frm_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val framePath = "remote_sessions/${session.code}/tunnel_frames/$frameId"
        return try {
            val uid = requireUserId()
            val participants = session.participantUids
            require(participants.size == 2) { "Customer has not connected to this session yet." }

            val cleanSummary = CredentialRedactor.redact(redactedAuditSummary)
            val cleanPayload = CredentialRedactor.redact(sanitizedPayload).take(3800)

            db.collection("remote_sessions")
                .document(session.code)
                .collection("tunnel_frames")
                .document(frameId)
                .set(
                    mapOf(
                        "sessionCode" to session.code,
                        "senderUid" to uid,
                        "participantUids" to participants,
                        "direction" to "ADMIN_TO_PHONE",
                        "actionType" to actionType.name,
                        "targetPath" to targetPath.take(120),
                        "payload" to cleanPayload,
                        "frameStatus" to "PENDING",
                        "httpCode" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()

            db.collection("remote_sessions")
                .document(session.code)
                .update(
                    mapOf(
                        "lastActionSummary" to cleanSummary,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()

            recordAuditLogInternal(
                sessionCode = session.code,
                adminUid = session.adminUid,
                adminName = session.adminName,
                actorUid = uid,
                participantUids = participants,
                action = auditActionLabel.take(64),
                whatChanged = cleanSummary,
            )

            Result.success(frameId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, framePath)
            Result.failure(e)
        }
    }

    suspend fun completeTunnelFrame(
        sessionCode: String,
        frameId: String,
        frameStatus: String,
        httpCode: Long,
        sanitizedResponse: String,
    ): Result<Unit> {
        val framePath = "remote_sessions/$sessionCode/tunnel_frames/$frameId"
        return try {
            requireUserId()
            db.collection("remote_sessions")
                .document(sessionCode)
                .collection("tunnel_frames")
                .document(frameId)
                .update(
                    mapOf(
                        "payload" to sanitizedResponse.take(3800),
                        "frameStatus" to frameStatus,
                        "httpCode" to httpCode.coerceIn(0L, 999L),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, framePath)
            Result.failure(e)
        }
    }

    suspend fun recordRedactedAudit(
        session: RemoteSession,
        action: String,
        whatChanged: String,
    ): Result<Unit> {
        val logPath = "remote_sessions/${session.code}/audit_logs"
        return try {
            val uid = requireUserId()
            val clean = CredentialRedactor.redact(whatChanged)
            recordAuditLogInternal(
                sessionCode = session.code,
                adminUid = session.adminUid,
                adminName = session.adminName,
                actorUid = uid,
                participantUids = session.participantUids.ifEmpty { listOf(session.adminUid) },
                action = action.take(64),
                whatChanged = clean,
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, logPath)
            Result.failure(e)
        }
    }

    private suspend fun recordAuditLogInternal(
        sessionCode: String,
        adminUid: String,
        adminName: String,
        actorUid: String,
        participantUids: List<String>,
        action: String,
        whatChanged: String,
    ) {
        val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val safeWhatChanged = CredentialRedactor.redact(whatChanged).ifBlank { action }.take(240)
        db.collection("remote_sessions")
            .document(sessionCode)
            .collection("audit_logs")
            .document(logId)
            .set(
                mapOf(
                    "sessionCode" to sessionCode,
                    "adminUid" to adminUid,
                    "adminName" to adminName.take(80),
                    "actorUid" to actorUid,
                    "participantUids" to participantUids,
                    "action" to action.take(64),
                    "whatChanged" to safeWhatChanged,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            ).await()
    }

    fun observeSession(sessionCode: String): Flow<RemoteSession?> = flow {
        val uid = requireUserId()
        val path = "remote_sessions/$sessionCode"
        emitAll(
            db.collection("remote_sessions")
                .document(sessionCode)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(
                        RemoteSession::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeAuditLogs(sessionCode: String): Flow<List<RemoteAuditLogEntry>> = flow {
        val uid = requireUserId()
        val path = "remote_sessions/$sessionCode/audit_logs"
        emitAll(
            db.collection("remote_sessions")
                .document(sessionCode)
                .collection("audit_logs")
                .whereArrayContains("participantUids", uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        RemoteAuditLogEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeTunnelFrames(sessionCode: String): Flow<List<RemoteTunnelFrame>> = flow {
        val uid = requireUserId()
        val path = "remote_sessions/$sessionCode/tunnel_frames"
        emitAll(
            db.collection("remote_sessions")
                .document(sessionCode)
                .collection("tunnel_frames")
                .whereArrayContains("participantUids", uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        RemoteTunnelFrame::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    companion object {
        const val OTP_EXPIRY_MS = 10 * 60 * 1000L
        const val SESSION_MAX_DURATION_MS = 30 * 60 * 1000L
    }
}
