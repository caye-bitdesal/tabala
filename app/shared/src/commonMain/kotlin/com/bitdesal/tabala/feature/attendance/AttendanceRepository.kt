package com.bitdesal.tabala.feature.attendance

import com.bitdesal.tabala.api.client.MuixerangaApi
import com.bitdesal.tabala.api.client.getEventAttendance
import com.bitdesal.tabala.api.client.putMyAttendance
import com.bitdesal.tabala.api.client.putUserAttendance
import com.bitdesal.tabala.feature.members.MembersRepository
import com.bitdesal.tabala.model.Attendance
import com.bitdesal.tabala.model.AttendanceUpsertRequest
import com.bitdesal.tabala.model.enums.MemberStatus

data class AttendanceMember(
    val id: String,
    val fullName: String,
    val nickname: String? = null,
)

interface AttendanceRepository {
    suspend fun list(eventId: String): List<Attendance>
    suspend fun upsertMine(eventId: String, request: AttendanceUpsertRequest): Attendance
    suspend fun upsertForUser(eventId: String, userId: String, request: AttendanceUpsertRequest): Attendance
    suspend fun activeMembers(board: Boolean): List<AttendanceMember>
}

class DefaultAttendanceRepository(
    private val api: MuixerangaApi,
    private val members: MembersRepository,
) : AttendanceRepository {
    override suspend fun list(eventId: String): List<Attendance> = api.getEventAttendance(eventId)

    override suspend fun upsertMine(eventId: String, request: AttendanceUpsertRequest): Attendance =
        api.putMyAttendance(eventId, request)

    override suspend fun upsertForUser(
        eventId: String,
        userId: String,
        request: AttendanceUpsertRequest,
    ): Attendance = api.putUserAttendance(eventId, userId, request)

    override suspend fun activeMembers(board: Boolean): List<AttendanceMember> =
        members.directory(board)
            .filter { it.status == MemberStatus.ACTIVE }
            .map { AttendanceMember(id = it.id, fullName = it.fullName, nickname = it.nickname) }
}
