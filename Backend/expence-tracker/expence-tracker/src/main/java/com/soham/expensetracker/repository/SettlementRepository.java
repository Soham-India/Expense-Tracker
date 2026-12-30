package com.soham.expensetracker.repository;

import com.soham.expensetracker.entity.SettlementEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SettlementRepository extends JpaRepository<SettlementEntity, UUID> {

    Optional<SettlementEntity> findByUserIdAndId(UUID userId, UUID id);

    @EntityGraph(attributePaths = {"fromPerson", "toPerson"})
    List<SettlementEntity> findByUserIdAndSettlementDateBetweenOrderBySettlementDateDescIdDesc(
            UUID userId, LocalDate startInclusive, LocalDate endInclusive);

    @Query("""
            select s.fromPerson.id as fromPersonId,
                   s.toPerson.id as toPersonId,
                   coalesce(sum(s.amount), 0) as totalAmount
            from SettlementEntity s
            where s.user.id = :userId and s.settlementDate <= :asOfDate
            group by s.fromPerson.id, s.toPerson.id
            """)
    List<PairTotalProjection> sumByPairForUserUpTo(@Param("userId") UUID userId,
                                                   @Param("asOfDate") LocalDate asOfDate);

    @Query("""
            select coalesce(sum(s.amount), 0)
            from SettlementEntity s
            where s.user.id = :userId and s.fromPerson.id = :fromPersonId
              and s.settlementDate <= :asOfDate
            """)
    BigDecimal sumAmountPaidByPersonUpTo(@Param("userId") UUID userId,
                                         @Param("fromPersonId") UUID fromPersonId,
                                         @Param("asOfDate") LocalDate asOfDate);

    interface PairTotalProjection {
        UUID getFromPersonId();
        UUID getToPersonId();
        BigDecimal getTotalAmount();
    }
}
