package org.com.belog.group.service

import org.com.belog.group.domain.GroupMember
import org.com.belog.group.repository.GroupMemberRepository
import org.com.belog.group.service.result.GroupMemberResult
import org.com.belog.user.service.UserService
import org.springframework.stereotype.Component

@Component
class GroupMemberReader(
    private val groupMemberRepository: GroupMemberRepository,
    private val userService: UserService,
) {
    fun readAll(
        groupId: Long,
        requesterId: Long,
    ): List<GroupMemberResult> = toResults(groupMemberRepository.findAllWithUserByGroupId(groupId), requesterId)

    fun search(
        groupId: Long,
        requesterId: Long,
        query: String,
    ): List<GroupMemberResult> = toResults(groupMemberRepository.searchAllWithUserByGroupId(groupId, query), requesterId)

    private fun toResults(
        members: List<GroupMember>,
        requesterId: Long,
    ): List<GroupMemberResult> =
        members.sortedBy { member -> member.user.id != requesterId }.map { member ->
            val memberUser = member.user
            GroupMemberResult(
                groupMemberId = requireNotNull(member.id),
                nickname = userService.resolveDisplayNickname(memberUser),
                profileImageUrl = userService.resolveProfileImageUrl(memberUser),
                role = member.role,
                isMe = memberUser.id == requesterId,
            )
        }
}
