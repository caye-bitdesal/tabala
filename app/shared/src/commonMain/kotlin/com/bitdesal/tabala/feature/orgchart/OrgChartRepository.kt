package com.bitdesal.tabala.feature.orgchart

import com.bitdesal.tabala.api.client.MuixerangaApi
import com.bitdesal.tabala.api.client.UsersQuery
import com.bitdesal.tabala.api.client.boardUsers
import com.bitdesal.tabala.api.client.createArea
import com.bitdesal.tabala.api.client.createOrgRole
import com.bitdesal.tabala.api.client.deleteArea
import com.bitdesal.tabala.api.client.deleteOrgRole
import com.bitdesal.tabala.api.client.getOrgChart
import com.bitdesal.tabala.api.client.patchArea
import com.bitdesal.tabala.api.client.patchOrgRole
import com.bitdesal.tabala.api.client.replaceOrgRoleHolders
import com.bitdesal.tabala.model.Area
import com.bitdesal.tabala.model.AreaCreate
import com.bitdesal.tabala.model.AreaPatch
import com.bitdesal.tabala.model.OrgChartResponse
import com.bitdesal.tabala.model.OrgRole
import com.bitdesal.tabala.model.OrgRoleCreate
import com.bitdesal.tabala.model.OrgRoleHoldersUpdate
import com.bitdesal.tabala.model.OrgRolePatch
import com.bitdesal.tabala.model.UserBoard
import com.bitdesal.tabala.model.enums.MemberStatus

interface OrgChartRepository {
    suspend fun load(): OrgChartResponse
    suspend fun createArea(input: AreaCreate): Area
    suspend fun patchArea(id: String, patch: AreaPatch): Area
    suspend fun deleteArea(id: String)
    suspend fun createRole(input: OrgRoleCreate): OrgRole
    suspend fun patchRole(id: String, patch: OrgRolePatch): OrgRole
    suspend fun deleteRole(id: String)
    suspend fun replaceHolders(id: String, update: OrgRoleHoldersUpdate): OrgRole
    suspend fun activeMembers(query: String): List<UserBoard>
}

class DefaultOrgChartRepository(private val api: MuixerangaApi) : OrgChartRepository {
    override suspend fun load(): OrgChartResponse = api.getOrgChart()
    override suspend fun createArea(input: AreaCreate): Area = api.createArea(input)
    override suspend fun patchArea(id: String, patch: AreaPatch): Area = api.patchArea(id, patch)
    override suspend fun deleteArea(id: String) = api.deleteArea(id)
    override suspend fun createRole(input: OrgRoleCreate): OrgRole = api.createOrgRole(input)
    override suspend fun patchRole(id: String, patch: OrgRolePatch): OrgRole = api.patchOrgRole(id, patch)
    override suspend fun deleteRole(id: String) = api.deleteOrgRole(id)
    override suspend fun replaceHolders(id: String, update: OrgRoleHoldersUpdate): OrgRole =
        api.replaceOrgRoleHolders(id, update)

    override suspend fun activeMembers(query: String): List<UserBoard> =
        api.boardUsers(
            UsersQuery(status = MemberStatus.ACTIVE, q = query.trim().ifEmpty { null }, perPage = 50),
        ).items
}
