package com.soham.expensetracker.repository;

import com.soham.expensetracker.entity.GroupMemberEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GroupMemberRepository extends JpaRepository<GroupMemberEntity, UUID> {

    @EntityGraph(attributePaths = {"person"})
    List<GroupMemberEntity> findByGroupIdOrderByJoinedAtAsc(UUID groupId);

    @EntityGraph(attributePaths = {"person", "group"})
    List<GroupMemberEntity> findByUserIdOrderByJoinedAtAsc(UUID userId);

    Optional<GroupMemberEntity> findByGroupIdAndPersonId(UUID groupId, UUID personId);

    boolean existsByGroupIdAndPersonId(UUID groupId, UUID personId);

    void deleteByGroupId(UUID groupId);
}
