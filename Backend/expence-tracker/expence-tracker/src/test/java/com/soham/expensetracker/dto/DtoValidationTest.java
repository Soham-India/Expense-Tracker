package com.soham.expensetracker.dto;

import com.soham.expensetracker.entity.AccountType;
import com.soham.expensetracker.entity.ActualTxnType;
import com.soham.expensetracker.entity.IdealTxnType;
import com.soham.expensetracker.entity.RecurringDomain;
import com.soham.expensetracker.entity.SplitMethod;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * M8 & M17 tests: verify Bean Validation enforces NUMERIC(14,2) limits
 * (@Digits(integer=12, fraction=2)) across all monetary DTOs and permits
 * negative account starting balances.
 */
class DtoValidationTest {

    private static Validator validator;

    private static final BigDecimal MAX_VALID = new BigDecimal("999999999999.99");
    private static final BigDecimal TOO_MANY_INT_DIGITS = new BigDecimal("1000000000000.00");
    private static final BigDecimal TOO_MANY_DECIMALS = new BigDecimal("12.345");
    private static final LocalDate SAMPLE_DATE = LocalDate.of(2026, 7, 10);

    @BeforeAll
    static void initValidator() {
        validator = Validation.buildDefaultValidatorFactory().getValidator();
    }

    @Test
    void moneyDtos_acceptMaxScaleAndRejectOverflowOrExtraDecimals_M8() {
        UUID id = UUID.randomUUID();

        // ActualTransactionRequest
        assertValid(new ActualTransactionRequest(ActualTxnType.OUTGOING, MAX_VALID,
                null, null, null, null, null, "ok", SAMPLE_DATE, null));
        assertInvalid(new ActualTransactionRequest(ActualTxnType.OUTGOING, TOO_MANY_INT_DIGITS,
                null, null, null, null, null, "bad", SAMPLE_DATE, null));
        assertInvalid(new ActualTransactionRequest(ActualTxnType.OUTGOING, TOO_MANY_DECIMALS,
                null, null, null, null, null, "bad", SAMPLE_DATE, null));

        // IdealTransactionRequest
        assertValid(new IdealTransactionRequest(IdealTxnType.OUTGOING, MAX_VALID,
                null, null, "ok", SAMPLE_DATE, null));
        assertInvalid(new IdealTransactionRequest(IdealTxnType.OUTGOING, TOO_MANY_INT_DIGITS,
                null, null, "bad", SAMPLE_DATE, null));
        assertInvalid(new IdealTransactionRequest(IdealTxnType.OUTGOING, TOO_MANY_DECIMALS,
                null, null, "bad", SAMPLE_DATE, null));

        // StartIdealMonthRequest & UpdateIdealMonthRequest
        assertValid(new StartIdealMonthRequest("2026-07", MAX_VALID));
        assertInvalid(new StartIdealMonthRequest("2026-07", TOO_MANY_INT_DIGITS));
        assertInvalid(new StartIdealMonthRequest("2026-07", TOO_MANY_DECIMALS));

        assertValid(new UpdateIdealMonthRequest(MAX_VALID));
        assertInvalid(new UpdateIdealMonthRequest(TOO_MANY_INT_DIGITS));
        assertInvalid(new UpdateIdealMonthRequest(TOO_MANY_DECIMALS));

        // CreateRecurringRequest & UpdateRecurringRequest
        assertValid(new CreateRecurringRequest(RecurringDomain.IDEAL, "OUTGOING", MAX_VALID,
                null, null, null, "Rent", 1));
        assertInvalid(new CreateRecurringRequest(RecurringDomain.IDEAL, "OUTGOING", TOO_MANY_INT_DIGITS,
                null, null, null, "Rent", 1));
        assertInvalid(new CreateRecurringRequest(RecurringDomain.IDEAL, "OUTGOING", TOO_MANY_DECIMALS,
                null, null, null, "Rent", 1));

        assertValid(new UpdateRecurringRequest("OUTGOING", MAX_VALID,
                null, null, null, "Rent", 1, true));
        assertInvalid(new UpdateRecurringRequest("OUTGOING", TOO_MANY_INT_DIGITS,
                null, null, null, "Rent", 1, true));
        assertInvalid(new UpdateRecurringRequest("OUTGOING", TOO_MANY_DECIMALS,
                null, null, null, "Rent", 1, true));

        // SettlementRequest
        UUID p2 = UUID.randomUUID();
        assertValid(new SettlementRequest(id, p2, MAX_VALID, SAMPLE_DATE, "note", null));
        assertInvalid(new SettlementRequest(id, p2, TOO_MANY_INT_DIGITS, SAMPLE_DATE, "note", null));
        assertInvalid(new SettlementRequest(id, p2, TOO_MANY_DECIMALS, SAMPLE_DATE, "note", null));

        // SplitExpenseRequest & ParticipantInput
        var validPart = new SplitExpenseRequest.ParticipantInput(id, MAX_VALID, null);
        assertValid(new SplitExpenseRequest(null, id, "Dinner", MAX_VALID,
                SplitMethod.EXACT, SAMPLE_DATE, List.of(validPart)));
        assertInvalid(new SplitExpenseRequest(null, id, "Dinner", TOO_MANY_INT_DIGITS,
                SplitMethod.EXACT, SAMPLE_DATE, List.of(validPart)));
        assertInvalid(new SplitExpenseRequest(null, id, "Dinner", TOO_MANY_DECIMALS,
                SplitMethod.EXACT, SAMPLE_DATE, List.of(validPart)));

        var badPaidPart = new SplitExpenseRequest.ParticipantInput(id, TOO_MANY_DECIMALS, null);
        assertInvalid(new SplitExpenseRequest(null, id, "Dinner", new BigDecimal("10.00"),
                SplitMethod.EQUAL, SAMPLE_DATE, List.of(badPaidPart)));

        assertInvalid(new SplitExpenseRequest(null, id, "Dinner", new BigDecimal("10.00"),
                SplitMethod.EQUAL, SAMPLE_DATE, List.of()));
    }

    @Test
    void accountDtos_allowNegativeStartingBalanceAndEnforceDigitScale_M8_M17() {
        assertValid(new CreateAccountRequest("Credit Card", AccountType.CARD, new BigDecimal("-4250.75")));
        assertValid(new CreateAccountRequest("Overdrawn", AccountType.BANK, new BigDecimal("-999999999999.99")));
        assertValid(new CreateAccountRequest("No Balance", AccountType.CASH, null));

        assertInvalid(new CreateAccountRequest("Too Big", AccountType.CARD, new BigDecimal("-1000000000000.00")));
        assertInvalid(new CreateAccountRequest("Too Precise", AccountType.CARD, new BigDecimal("-12.345")));

        assertValid(new UpdateAccountRequest("Credit Card", AccountType.CARD, new BigDecimal("-900.00"), false));
        assertInvalid(new UpdateAccountRequest("Too Big", AccountType.CARD, TOO_MANY_INT_DIGITS, false));
        assertInvalid(new UpdateAccountRequest("Too Precise", AccountType.CARD, TOO_MANY_DECIMALS, false));
    }

    private static <T> void assertValid(T dto) {
        Set<ConstraintViolation<T>> violations = validator.validate(dto);
        assertThat(violations).as("Expected no validation violations for %s", dto).isEmpty();
    }

    private static <T> void assertInvalid(T dto) {
        Set<ConstraintViolation<T>> violations = validator.validate(dto);
        assertThat(violations).as("Expected validation violation for %s", dto).isNotEmpty();
    }
}
