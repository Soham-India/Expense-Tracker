package com.soham.expensetracker.repository;

import com.soham.expensetracker.entity.SplitGroupEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SplitGroupRepository extends JpaRepository<SplitGroupEntity, UUID> {

    List<SplitGroupEntity> findByUserIdOrderByCreatedAtDesc(UUID userId);

    Optional<SplitGroupEntity> findByUserIdAndId(UUID userId, UUID id);
}
