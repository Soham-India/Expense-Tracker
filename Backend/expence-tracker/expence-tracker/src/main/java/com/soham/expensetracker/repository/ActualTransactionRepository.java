package com.soham.expensetracker.repository;

import com.soham.expensetracker.entity.ActualTxnType;
import com.soham.expensetracker.entity.ActualTransactionEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ActualTransactionRepository extends JpaRepository<ActualTransactionEntity, UUID> {

    @EntityGraph(attributePaths = {"category", "subcategory", "account", "transferToAccount"})
    Optional<ActualTransactionEntity> findByUserIdAndId(UUID userId, UUID id);

    /**
     * §13.4 recents: financial date first, then true insertion recency
     * (created_at), with id as a pure determinism tiebreaker — UUIDs do
     * not correlate with insertion order.
     */
    @EntityGraph(attributePaths = {"category", "subcategory", "account", "transferToAccount"})
    List<ActualTransactionEntity> findTop5ByUserIdOrderByTxnDateDescCreatedAtDescIdDesc(UUID userId);

    @EntityGraph(attributePaths = {"category", "subcategory", "account", "transferToAccount"})
    List<ActualTransactionEntity> findByUserIdAndTxnDateBetweenOrderByTxnDateDescIdDesc(
            UUID userId, LocalDate startInclusive, LocalDate endInclusive);

    @EntityGraph(attributePaths = {"category", "subcategory", "account", "transferToAccount"})
    List<ActualTransactionEntity> findByUserIdAndTypeAndTxnDateBetweenOrderByTxnDateDescIdDesc(
            UUID userId, ActualTxnType type, LocalDate startInclusive, LocalDate endInclusive);

    @EntityGraph(attributePaths = {"category", "subcategory", "account", "transferToAccount"})
    @Query("""
            select t from ActualTransactionEntity t
            where t.user.id = :userId
              and (t.account.id = :accountId or t.transferToAccount.id = :accountId)
              and t.txnDate between :start and :end
            order by t.txnDate desc, t.id desc
            """)
    List<ActualTransactionEntity> findByAccountInvolvementAndDateBetween(
            @Param("userId") UUID userId,
            @Param("accountId") UUID accountId,
            @Param("start") LocalDate start,
            @Param("end") LocalDate end);

    @EntityGraph(attributePaths = {"category", "subcategory", "account", "transferToAccount"})
    @Query("""
            select t from ActualTransactionEntity t
            where t.user.id = :userId
              and t.type = :type
              and (t.account.id = :accountId or t.transferToAccount.id = :accountId)
              and t.txnDate between :start and :end
            order by t.txnDate desc, t.id desc
            """)
    List<ActualTransactionEntity> findByAccountInvolvementAndTypeAndDateBetween(
            @Param("userId") UUID userId,
            @Param("accountId") UUID accountId,
            @Param("type") ActualTxnType type,
            @Param("start") LocalDate start,
            @Param("end") LocalDate end);

    @Query(value = """
            SELECT account_id AS accountId,
                   COALESCE(SUM(CASE WHEN txn_date <= :asOfDate THEN inflow ELSE 0 END), 0) AS totalInflow,
                   COALESCE(SUM(CASE WHEN txn_date <= :asOfDate THEN outflow ELSE 0 END), 0) AS totalOutflow,
                   COALESCE(SUM(inflow), 0) AS projectedInflow,
                   COALESCE(SUM(outflow), 0) AS projectedOutflow
            FROM (
                SELECT account_id,
                       txn_date,
                       CASE WHEN type = 'INCOMING' THEN amount ELSE 0 END AS inflow,
                       CASE WHEN type IN ('OUTGOING', 'TRANSFER') THEN amount ELSE 0 END AS outflow
                FROM actual_transactions
                WHERE user_id = :userId AND account_id IS NOT NULL
                UNION ALL
                SELECT transfer_to_account_id AS account_id,
                       txn_date,
                       amount AS inflow,
                       0 AS outflow
                FROM actual_transactions
                WHERE user_id = :userId AND type = 'TRANSFER' AND transfer_to_account_id IS NOT NULL
            ) movements
            GROUP BY account_id
            """, nativeQuery = true)
    List<AccountMovementProjection> summarizeAccountMovements(@Param("userId") UUID userId,
                                                              @Param("asOfDate") LocalDate asOfDate);

    @Query("""
            select t.type as type,
                   coalesce(sum(t.amount), 0) as total,
                   count(t) as txnCount
            from ActualTransactionEntity t
            where t.user.id = :userId and t.txnDate between :start and :end
            group by t.type
            """)
    List<TypeSummaryProjection> summarizeByTypeBetween(@Param("userId") UUID userId,
                                                       @Param("start") LocalDate start,
                                                       @Param("end") LocalDate end);

    interface AccountMovementProjection {
        UUID getAccountId();
        BigDecimal getTotalInflow();
        BigDecimal getTotalOutflow();
        BigDecimal getProjectedInflow();
        BigDecimal getProjectedOutflow();
    }

    interface TypeSummaryProjection {
        ActualTxnType getType();
        BigDecimal getTotal();
        long getTxnCount();
    }
}
