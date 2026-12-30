package com.soham.expensetracker.repository;

import com.soham.expensetracker.entity.RecurringDomain;
import com.soham.expensetracker.entity.RecurringEntryEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RecurringEntryRepository extends JpaRepository<RecurringEntryEntity, UUID> {

    @EntityGraph(attributePaths = {"category", "subcategory", "account"})
    Optional<RecurringEntryEntity> findByUserIdAndId(UUID userId, UUID id);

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
