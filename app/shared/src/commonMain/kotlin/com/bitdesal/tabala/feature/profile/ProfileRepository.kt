package com.bitdesal.tabala.feature.profile

import com.bitdesal.tabala.api.MeExportResponse
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.api.client.MuixerangaApi
import com.bitdesal.tabala.model.UserPatchMe
import com.bitdesal.tabala.model.UserSelf
import com.bitdesal.tabala.session.SessionManager

interface ProfileRepository {
    suspend fun getMe(): MeResponse
    suspend fun patchMe(patch: UserPatchMe): MeResponse
    suspend fun exportMe(): MeExportResponse
}

class DefaultProfileRepository(
    private val api: MuixerangaApi,
    private val sessionManager: SessionManager,
) : ProfileRepository {

    override suspend fun getMe(): MeResponse {
        val me = api.getMe()
        sessionManager.notifyMeUpdated(me)
        return me
    }

    override suspend fun patchMe(patch: UserPatchMe): MeResponse {
        val updatedUser: UserSelf = api.patchMe(patch)
        val refreshed = try {
            api.getMe()
        } catch (_: Exception) {
            MeResponse(user = updatedUser, permissions = sessionManager.lastKnownPermissions())
        }
        val effectiveMe = if (refreshed.user.version >= updatedUser.version) {
            refreshed
        } else {
            refreshed.copy(user = updatedUser)
        }
        sessionManager.notifyMeUpdated(effectiveMe)
        return effectiveMe
    }

    override suspend fun exportMe(): MeExportResponse = api.exportMe()
}
