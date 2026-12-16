package com.example.karaokestudio.data.online

import com.example.karaokestudio.data.remote.ApiClient
import com.example.karaokestudio.data.remote.ApiException
import com.example.karaokestudio.data.remote.RecordingDto
import com.example.karaokestudio.data.remote.SessionStore
import com.example.karaokestudio.data.sync.SyncManager
import java.io.File

class RecordingUploader(
    private val api: ApiClient,
    private val syncManager: SyncManager,
    private val session: SessionStore
) {

    suspend fun upload(clientId: String, filePath: String): RecordingDto {
        if (!session.current().signedIn) {
            throw ApiException.Unauthorized("sign in required", "upload_sign_in")
        }
        val file = File(filePath)
        if (!file.exists()) throw ApiException.Client(0, "no_file", "recording file missing")
        if (file.length() > MAX_UPLOAD_BYTES) throw ApiException.Client(413, "payload_too_large", "recording too large")
        syncManager.sync()
        return api.uploadRecording(clientId, file)
    }

    suspend fun remove(clientId: String) {
        api.deleteRecording(clientId)
    }

    companion object {
        const val MAX_UPLOAD_BYTES = 25L * 1024 * 1024
    }
}
