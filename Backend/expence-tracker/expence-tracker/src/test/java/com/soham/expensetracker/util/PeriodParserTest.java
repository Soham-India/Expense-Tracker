package com.soham.expensetracker.util;

import com.soham.expensetracker.exception.InvalidRequestException;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PeriodParserTest {

    @Test
    void parseOptionalMonth_blankReturnsCurrent() {
        assertThat(PeriodParser.parseOptionalMonth(null)).isEqualTo(YearMonth.now());
        assertThat(PeriodParser.parseOptionalMonth("   ")).isEqualTo(YearMonth.now());
        assertThat(PeriodParser.parseOptionalMonth(" 2026-08 ")).isEqualTo(YearMonth.of(2026, 8));
    }

    @Test
    void parseRequiredMonth_rejectsBlankAndBadFormat() {
        assertThatThrownBy(() -> PeriodParser.parseRequiredMonth(null))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> PeriodParser.parseRequiredMonth(" "))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> PeriodParser.parseRequiredMonth("2026/08"))
                .isInstanceOf(InvalidRequestException.class);
        assertThat(PeriodParser.parseRequiredMonth("2026-12")).isEqualTo(YearMonth.of(2026, 12));
    }

    @Test
    void parseReportMonthRef_acceptsMonthAndFullDateRejectsGarbage() {
        assertThat(PeriodParser.parseReportMonthRef(null)).isEqualTo(YearMonth.now());
        assertThat(PeriodParser.parseReportMonthRef("2026-08")).isEqualTo(YearMonth.of(2026, 8));
        assertThat(PeriodParser.parseReportMonthRef("2026-08-19")).isEqualTo(YearMonth.of(2026, 8));
        // Only the first seven characters count, as before the parsers were merged.
        assertThat(PeriodParser.parseReportMonthRef("2026-08-19T10:15:00")).isEqualTo(YearMonth.of(2026, 8));
        assertThatThrownBy(() -> PeriodParser.parseReportMonthRef("19-08-2026"))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void parseReportDateRef_parsesIsoOrDefaultsToToday() {
        assertThat(PeriodParser.parseReportDateRef("")).isEqualTo(LocalDate.now());
        assertThat(PeriodParser.parseReportDateRef(" 2026-08-19 ")).isEqualTo(LocalDate.of(2026, 8, 19));
        assertThatThrownBy(() -> PeriodParser.parseReportDateRef("19-08-2026"))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void trimToNull_normalizesWhitespace() {
        assertThat(PeriodParser.trimToNull(null)).isNull();
        assertThat(PeriodParser.trimToNull("   ")).isNull();
        assertThat(PeriodParser.trimToNull("  hello ")).isEqualTo("hello");
    }
}
