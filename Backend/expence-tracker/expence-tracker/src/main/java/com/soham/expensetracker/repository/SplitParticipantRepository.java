package com.soham.expensetracker.repository;

import com.soham.expensetracker.entity.SplitParticipantEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface SplitParticipantRepository extends JpaRepository<SplitParticipantEntity, UUID> {

    @EntityGraph(attributePaths = {"person"})
    List<SplitParticipantEntity> findBySplitExpenseIdOrderByCreatedAtAscIdAsc(UUID splitExpenseId);

    @EntityGraph(attributePaths = {"person"})
    List<SplitParticipantEntity> findBySplitExpenseIdInOrderByCreatedAtAscIdAsc(Collection<UUID> splitExpenseIds);

    void deleteBySplitExpenseId(UUID splitExpenseId);

    /**
     * Total each debtor owes each creditor, up to a date, over expenses with exactly
     * one creditor whose payments add up to the shares. There the pairing
     * algorithm always yields "debtor owes creditor their net", so SQL can sum it.
     */
    @Query(value = """
            WITH nets AS (
                SELECT sp.split_expense_id, sp.person_id, sp.paid_amount - sp.share_amount AS net
                FROM split_participants sp
                JOIN split_expenses se ON se.id = sp.split_expense_id
                WHERE sp.user_id = :userId AND se.expense_date <= :asOfDate
            ), simple AS (
                SELECT split_expense_id FROM nets GROUP BY split_expense_id
                HAVING count(*) FILTER (WHERE net > 0) = 1 AND sum(net) = 0
            )
            SELECT d.person_id AS debtorId, c.person_id AS creditorId, sum(-d.net) AS totalAmount
            FROM simple s
            JOIN nets d ON d.split_expense_id = s.split_expense_id AND d.net < 0
            JOIN nets c ON c.split_expense_id = s.split_expense_id AND c.net > 0
            GROUP BY d.person_id, c.person_id
            """, nativeQuery = true)
    List<PairDebtProjection> sumSinglePayerDebtsUpTo(@Param("userId") UUID userId,
                                                     @Param("asOfDate") LocalDate asOfDate);

    /** The complement: several creditors, or payments that do not match the total. */
    @Query(value = """
            WITH nets AS (
                SELECT sp.split_expense_id, sp.person_id, sp.paid_amount - sp.share_amount AS net
                FROM split_participants sp
                JOIN split_expenses se ON se.id = sp.split_expense_id
                WHERE sp.user_id = :userId AND se.expense_date <= :asOfDate
            )
            SELECT n.split_expense_id AS expenseId, n.person_id AS personId, n.net AS net
            FROM nets n
            WHERE n.net <> 0 AND n.split_expense_id IN (
                SELECT split_expense_id FROM nets GROUP BY split_expense_id
                HAVING count(*) FILTER (WHERE net > 0) > 1
                    OR (count(*) FILTER (WHERE net > 0) = 1 AND sum(net) <> 0))
            """, nativeQuery = true)
    List<ParticipantNetProjection> findNetsNeedingPairingUpTo(@Param("userId") UUID userId,
                                                              @Param("asOfDate") LocalDate asOfDate);

    @EntityGraph(attributePaths = {"person"})
    List<SplitParticipantEntity> findByUserIdOrderByCreatedAtAscIdAsc(UUID userId);

    @Query("""
            select coalesce(sum(case when p.paidAmount > p.shareAmount
                                     then p.paidAmount - p.shareAmount else 0 end), 0) as youFronted,
                   coalesce(sum(case when p.shareAmount > p.paidAmount
                                     then p.shareAmount - p.paidAmount else 0 end), 0) as frontedForYou
            from SplitParticipantEntity p
            where p.user.id = :userId and p.person.id = :selfId
              and p.splitExpense.expenseDate <= :asOfDate
            """)
    FrontedTotalsProjection summarizeFrontedTotalsUpTo(@Param("userId") UUID userId,
                                                       @Param("selfId") UUID selfId,
                                                       @Param("asOfDate") LocalDate asOfDate);

    interface ParticipantNetProjection {
        UUID getExpenseId();
        UUID getPersonId();
        BigDecimal getNet();
    }

    interface PairDebtProjection {
        UUID getDebtorId();
        UUID getCreditorId();
        BigDecimal getTotalAmount();
    }

    interface FrontedTotalsProjection {
        BigDecimal getYouFronted();
        BigDecimal getFrontedForYou();
    }
}
