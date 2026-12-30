package com.soham.expensetracker.service;

import com.soham.expensetracker.exception.InvalidRequestException;
import com.soham.expensetracker.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * M9 tests: "today" and "current month" must follow the user's configured time
 * zone rather than the server host clock.
 */
@ExtendWith(MockitoExtension.class)
class UserTimeServiceTest {

    @Mock
    private UserRepository userRepository;

    @Test
    void todayForAndCurrentMonthFor_respectUserTimezoneAcrossUtcMidnightBoundary_M9() {
        // 2026-06-30T19:00:00Z == 2026-06-30 in UTC, 2026-07-01T00:30:00+05:30 in Asia/Kolkata,
        // and 2026-06-30T15:00:00-04:00 in America/New_York.
        Clock fixedClock = Clock.fixed(Instant.parse("2026-06-30T19:00:00Z"), ZoneOffset.UTC);
        UserTimeService service = new UserTimeService(userRepository, fixedClock);

        UUID utcUser = UUID.randomUUID();
        UUID istUser = UUID.randomUUID();
        UUID nyUser = UUID.randomUUID();
        UUID missingUser = UUID.randomUUID();

        when(userRepository.findTimezoneById(utcUser)).thenReturn(Optional.of("UTC"));
        when(userRepository.findTimezoneById(istUser)).thenReturn(Optional.of("Asia/Kolkata"));
        when(userRepository.findTimezoneById(nyUser)).thenReturn(Optional.of("America/New_York"));
        when(userRepository.findTimezoneById(missingUser)).thenReturn(Optional.empty());

        assertThat(service.todayFor(utcUser)).isEqualTo(LocalDate.of(2026, 6, 30));
        assertThat(service.currentMonthFor(utcUser)).isEqualTo(YearMonth.of(2026, 6));

        assertThat(service.todayFor(istUser)).isEqualTo(LocalDate.of(2026, 7, 1));
        assertThat(service.currentMonthFor(istUser)).isEqualTo(YearMonth.of(2026, 7));

        assertThat(service.todayFor(nyUser)).isEqualTo(LocalDate.of(2026, 6, 30));
        assertThat(service.todayFor(missingUser)).isEqualTo(LocalDate.of(2026, 6, 30));
        assertThat(service.todayFor(null)).isEqualTo(LocalDate.of(2026, 6, 30));
    }

    @Test
    void zoneFor_fallsBackToUtcWhenStoredValueInvalidOrBlank() {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-06-30T19:00:00Z"), ZoneOffset.UTC);
        UserTimeService service = new UserTimeService(userRepository, fixedClock);
        UUID badUser = UUID.randomUUID();
        UUID blankUser = UUID.randomUUID();

        when(userRepository.findTimezoneById(badUser)).thenReturn(Optional.of("Not/A_Zone"));
        when(userRepository.findTimezoneById(blankUser)).thenReturn(Optional.of("   "));

        assertThat(service.zoneFor(badUser)).isEqualTo(ZoneOffset.UTC);
        assertThat(service.zoneFor(blankUser)).isEqualTo(ZoneOffset.UTC);
    }

    @Test
    void normalizeTimezone_validatesAndNormalizes() {
        assertThat(UserTimeService.normalizeTimezone(null)).isNull();
        assertThat(UserTimeService.normalizeTimezone("   ")).isNull();
        assertThat(UserTimeService.normalizeTimezone("  Asia/Kolkata  "))
                .isEqualTo(ZoneId.of("Asia/Kolkata").getId());
        assertThatThrownBy(() -> UserTimeService.normalizeTimezone("Mars/Olympus_Mons"))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Invalid time zone");
        assertThatThrownBy(() -> UserTimeService.normalizeTimezone("A".repeat(65)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("64 characters");
    }
}
