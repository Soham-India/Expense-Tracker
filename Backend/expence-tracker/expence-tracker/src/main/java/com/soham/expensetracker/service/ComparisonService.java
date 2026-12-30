package com.soham.expensetracker.service;

import com.soham.expensetracker.dto.ComparisonResponse;
import com.soham.expensetracker.dto.IdealSummaryResponse;
import com.soham.expensetracker.entity.ActualTxnType;
import com.soham.expensetracker.report.ReportMath;
import com.soham.expensetracker.repository.ActualTransactionRepository;
import com.soham.expensetracker.util.PeriodParser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

/**
 * Ideal vs Actual comparison (§21) — neutral and analytical.
 *
 * Aggregate shape note: the two sides below are INDEPENDENT per-domain
 * aggregates (never a category join). A category scoped to only one domain
 * therefore contributes zero to the other side by absence from its row set,
 * not by join arithmetic — a joined query could silently drop or duplicate
 * rows, so none is used.
 */
@Service
@RequiredArgsConstructor
public class ComparisonService {

    private final IdealService idealService;
    private final ActualTransactionRepository actualTransactionRepository;
    private final UserTimeService userTimeService;

    @Transactional(readOnly = true)
    public ComparisonResponse compare(UUID userId, String monthStr) {
        YearMonth month = PeriodParser.parseOptionalMonth(monthStr, () -> userTimeService.currentMonthFor(userId));

        IdealSummaryResponse ideal = idealService.summary(userId, month.toString());

        BigDecimal actualIn = BigDecimal.ZERO;
        BigDecimal actualOut = BigDecimal.ZERO;
        for (var row : actualTransactionRepository.summarizeByTypeBetween(
                userId, month.atDay(1), month.atEndOfMonth())) {
            if (row.getType() == ActualTxnType.INCOMING) {
                actualIn = actualIn.add(row.getTotal());
            } else if (row.getType() == ActualTxnType.OUTGOING) {
                actualOut = actualOut.add(row.getTotal());
            }
        }

        return new ComparisonResponse(month.toString(), List.of(
                row("Incoming", ideal.totalIncoming(), actualIn),
                row("Outgoing", ideal.totalOutgoing(), actualOut)));
    }

    private ComparisonResponse.ComparisonRow row(String metric, BigDecimal ideal, BigDecimal actual) {
        BigDecimal difference = actual.subtract(ideal);
        BigDecimal differencePercent = (ideal.signum() > 0)
                ? difference.multiply(BigDecimal.valueOf(100)).divide(ideal, 1, java.math.RoundingMode.HALF_UP)
                : null;
        return new ComparisonResponse.ComparisonRow(
                metric, ideal, actual, difference, differencePercent, neutralNote(metric, difference));
    }

    /**
     * §21 wording: differences are stated, never judged. No "overspent".
     */
    private String neutralNote(String metric, BigDecimal difference) {
        if (difference.signum() == 0) {
            return "Actual " + metric.toLowerCase() + " matches your Ideal.";
        }
        if (metric.equals("Incoming")) {
            return "Actual incoming was " + difference.abs() + " "
                    + (difference.signum() > 0 ? "higher" : "lower") + " than your Ideal incoming.";
        }
        return "Actual outflow was " + difference.abs() + " "
                + (difference.signum() > 0 ? "higher" : "lower") + " than your Ideal entries.";
    }
}
