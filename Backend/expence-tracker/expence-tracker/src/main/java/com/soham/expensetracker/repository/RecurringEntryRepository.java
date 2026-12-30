package com.soham.expensetracker.repository;

import com.soham.expensetracker.entity.RecurringDomain;
import com.soham.expensetracker.entity.RecurringEntryEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RecurringEntryRepository extends JpaRepository<RecurringEntryEntity, UUID> {

    @EntityGraph(attributePaths = {"category", "subcategory", "account"})
    Optional<RecurringEntryEntity> findByUserIdAndId(UUID userId, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RecurringEntryEntity r where r.user.id = :userId and r.id = :id")
    Optional<RecurringEntryEntity> findLockedByUserIdAndId(@Param("userId") UUID userId, @Param("id") UUID id);

    @EntityGraph(attributePaths = {"category", "subcategory", "account"})
    List<RecurringEntryEntity> findByUserIdOrderByCreatedAtDesc(UUID userId);

    @EntityGraph(attributePaths = {"category", "subcategory", "account"})
    List<RecurringEntryEntity> findByUserIdAndDomainOrderByCreatedAtDesc(UUID userId, RecurringDomain domain);

    @EntityGraph(attributePaths = {"category", "subcategory", "account"})
    List<RecurringEntryEntity> findByUserIdAndActiveTrueOrderByCreatedAtDesc(UUID userId);

    @EntityGraph(attributePaths = {"category", "subcategory", "account"})
    List<RecurringEntryEntity> findByUserIdAndDomainAndActiveTrueOrderByCreatedAtDesc(
            UUID userId, RecurringDomain domain);
}
