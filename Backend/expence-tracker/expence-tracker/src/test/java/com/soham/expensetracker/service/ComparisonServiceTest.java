package com.soham.expensetracker.service;

import com.soham.expensetracker.dto.ComparisonResponse;
import com.soham.expensetracker.dto.IdealSummaryResponse;
import com.soham.expensetracker.entity.ActualTxnType;
import com.soham.expensetracker.repository.ActualTransactionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ComparisonServiceTest {

    private static final UUID USER_ID = UUID.randomUUID();

    @Mock
    private IdealService idealService;
    @Mock
    private ActualTransactionRepository actualTransactionRepository;
    @Mock
    private UserTimeService userTimeService;

    @InjectMocks
    private ComparisonService comparisonService;

    @Test
    void compare_higherActualOutflow_usesNeutralWording_neverOverspent() {
        var outRow = typeSummary(ActualTxnType.OUTGOING, "9500");
        when(idealService.summary(eq(USER_ID), eq("2026-08"))).thenReturn(summary("10000", "8000"));
        when(actualTransactionRepository.summarizeByTypeBetween(eq(USER_ID), any(), any()))
                .thenReturn(List.of(outRow));

        ComparisonResponse response = comparisonService.compare(USER_ID, "2026-08");

        var outgoing = response.rows().stream().filter(r -> r.metric().equals("Outgoing")).findFirst().orElseThrow();
        assertThat(outgoing.ideal()).isEqualByComparingTo("8000");
        assertThat(outgoing.actual()).isEqualByComparingTo("9500");
        assertThat(outgoing.difference()).isEqualByComparingTo("1500");
        assertThat(outgoing.note())
                .isEqualTo("Actual outflow was 1500 higher than your Ideal entries.")
                .doesNotContainIgnoringCase("overspend");
        assertThat(outgoing.differencePercent()).isEqualByComparingTo("18.8");
    }

    @Test
    void compare_matchingTotals_saysMatches() {
        var outRow = typeSummary(ActualTxnType.OUTGOING, "5000");
        var inRow = typeSummary(ActualTxnType.INCOMING, "10000");
        when(idealService.summary(eq(USER_ID), eq("2026-08"))).thenReturn(summary("10000", "5000"));
        when(actualTransactionRepository.summarizeByTypeBetween(eq(USER_ID), any(), any()))
                .thenReturn(List.of(outRow, inRow));

        ComparisonResponse response = comparisonService.compare(USER_ID, "2026-08");

        assertThat(response.rows().get(0).note()).isEqualTo("Actual incoming matches your Ideal.");
        assertThat(response.rows().get(1).note()).isEqualTo("Actual outgoing matches your Ideal.");
        assertThat(response.rows().get(0).differencePercent()).isEqualByComparingTo("0.0");
    }

    @Test
    void compare_zeroIdeal_differencePercentIsNull_zeroSafe() {
        var outRow = typeSummary(ActualTxnType.OUTGOING, "700");
        when(idealService.summary(eq(USER_ID), eq("2026-08"))).thenReturn(summary("0", "0"));
        when(actualTransactionRepository.summarizeByTypeBetween(eq(USER_ID), any(), any()))
                .thenReturn(List.of(outRow));

        ComparisonResponse response = comparisonService.compare(USER_ID, "2026-08");

        var incoming = response.rows().get(0);
        assertThat(incoming.differencePercent()).isNull();
        assertThat(incoming.note()).isEqualTo("Actual incoming matches your Ideal.");
        assertThat(response.rows().get(1).differencePercent()).isNull();
    }

    /**
     * §9/§21 aggregate-shape proof: a category scoped only to Ideal appears
     * in the Ideal total and is simply ABSENT from the independently
     * aggregated Actual side — no join, no duplication, no drop.
     */
    @Test
    void compare_idealScopedCategory_contributesZeroToActualSide_byAbsence() {
        var outRow = typeSummary(ActualTxnType.OUTGOING, "1200");
        when(idealService.summary(eq(USER_ID), eq("2026-08"))).thenReturn(summary("10000", "3000"));
        when(actualTransactionRepository.summarizeByTypeBetween(eq(USER_ID), any(), any()))
                .thenReturn(List.of(outRow));

        ComparisonResponse response = comparisonService.compare(USER_ID, "2026-08");

        var outgoing = response.rows().get(1);
        assertThat(outgoing.ideal()).isEqualByComparingTo("3000");
        assertThat(outgoing.actual()).isEqualByComparingTo("1200");
        assertThat(outgoing.difference()).isEqualByComparingTo("-1800");
    }

    private IdealSummaryResponse summary(String totalIncoming, String totalOutgoing) {
        return new IdealSummaryResponse("2026-08", true, BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal(totalIncoming), new BigDecimal(totalOutgoing),
                new BigDecimal(totalIncoming).subtract(new BigDecimal(totalOutgoing)),
                false, BigDecimal.ZERO, BigDecimal.ONE);
    }

    private ActualTransactionRepository.TypeSummaryProjection typeSummary(
            ActualTxnType type, String total) {
        var row = mock(ActualTransactionRepository.TypeSummaryProjection.class);
        when(row.getType()).thenReturn(type);
        when(row.getTotal()).thenReturn(new BigDecimal(total));
        return row;
    }
}
