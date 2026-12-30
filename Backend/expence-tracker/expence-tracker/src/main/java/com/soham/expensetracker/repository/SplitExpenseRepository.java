package com.soham.expensetracker.repository;

import com.soham.expensetracker.entity.SplitExpenseEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SplitExpenseRepository extends JpaRepository<SplitExpenseEntity, UUID> {

    @EntityGraph(attributePaths = {"group", "createdBy"})
    Optional<SplitExpenseEntity> findByUserIdAndId(UUID userId, UUID id);

    @EntityGraph(attributePaths = {"group", "createdBy"})
    List<SplitExpenseEntity> findByUserIdAndExpenseDateBetweenOrderByExpenseDateDescIdDesc(
            UUID userId, LocalDate startInclusive, LocalDate endInclusive);

    @EntityGraph(attributePaths = {"group", "createdBy"})
    List<SplitExpenseEntity> findByUserIdAndGroupIdAndExpenseDateBetweenOrderByExpenseDateDescIdDesc(
            UUID userId, UUID groupId, LocalDate startInclusive, LocalDate endInclusive);

    boolean existsByGroupId(UUID groupId);

    /**
     * §13.4 recents: financial date first, then true insertion recency
     * (created_at), with id as a pure determinism tiebreaker — UUIDs do
     * not correlate with insertion order.
     */
    @EntityGraph(attributePaths = {"group", "createdBy"})
    List<SplitExpenseEntity> findTop5ByUserIdOrderByExpenseDateDescCreatedAtDescIdDesc(UUID userId);
}
