package com.soham.expensetracker.service;

import com.soham.expensetracker.entity.AccountEntity;
import com.soham.expensetracker.entity.ActualTransactionEntity;
import com.soham.expensetracker.entity.CategoryEntity;
import com.soham.expensetracker.entity.GroupMemberEntity;
import com.soham.expensetracker.entity.IdealMonthEntity;
import com.soham.expensetracker.entity.IdealTransactionEntity;
import com.soham.expensetracker.entity.PersonEntity;
import com.soham.expensetracker.entity.RecurringEntryEntity;
import com.soham.expensetracker.entity.SettlementEntity;
import com.soham.expensetracker.entity.SplitExpenseEntity;
import com.soham.expensetracker.entity.SplitGroupEntity;
import com.soham.expensetracker.entity.SplitParticipantEntity;
import com.soham.expensetracker.entity.SubcategoryEntity;
import com.soham.expensetracker.exception.ResourceNotFoundException;
import com.soham.expensetracker.repository.AccountRepository;
import com.soham.expensetracker.repository.ActualTransactionRepository;
import com.soham.expensetracker.repository.CategoryRepository;
import com.soham.expensetracker.repository.GroupMemberRepository;
import com.soham.expensetracker.repository.IdealMonthRepository;
import com.soham.expensetracker.repository.IdealTransactionRepository;
import com.soham.expensetracker.repository.PersonRepository;
import com.soham.expensetracker.repository.RecurringEntryRepository;
import com.soham.expensetracker.repository.SettlementRepository;
import com.soham.expensetracker.repository.SplitExpenseRepository;
import com.soham.expensetracker.repository.SplitGroupRepository;
import com.soham.expensetracker.repository.SplitParticipantRepository;
import com.soham.expensetracker.repository.SubcategoryRepository;
import com.soham.expensetracker.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Generates a user-scoped, spreadsheet-safe (RFC-4180 + formula-neutralized)
 * CSV archive covering all domains: categories, accounts, Ideal, Actual, Splits,
 * and recurring templates (E11).
 */
@Service
@RequiredArgsConstructor
public class DataExportService {

    private static final LocalDate MIN_EXPORT_DATE = LocalDate.of(1, 1, 1);
    private static final LocalDate MAX_EXPORT_DATE = LocalDate.of(9999, 12, 31);

    private static final String[] HEADERS = {
            "record_type", "id", "domain", "date_or_month", "type_or_status",
            "amount", "name_or_description", "category", "subcategory",
            "account_or_from", "to_account_or_person", "payment_or_split_method",
            "extra", "notes"
    };

    private final UserRepository userRepository;
    private final CategoryRepository categoryRepository;
    private final SubcategoryRepository subcategoryRepository;
    private final AccountRepository accountRepository;
    private final IdealMonthRepository idealMonthRepository;
    private final IdealTransactionRepository idealTransactionRepository;
    private final ActualTransactionRepository actualTransactionRepository;
    private final PersonRepository personRepository;
    private final SplitGroupRepository splitGroupRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final SplitExpenseRepository splitExpenseRepository;
    private final SplitParticipantRepository splitParticipantRepository;
    private final SettlementRepository settlementRepository;
    private final RecurringEntryRepository recurringEntryRepository;

    @Transactional(readOnly = true)
    public String exportCsv(UUID userId) {
        if (!userRepository.existsById(userId)) {
            throw new ResourceNotFoundException("User not found");
        }

        StringBuilder out = new StringBuilder();
        out.append('\uFEFF');
        appendRow(out, (Object[]) HEADERS);

        Map<UUID, List<SubcategoryEntity>> subsByCat = subcategoryRepository
                .findByCategoryUserIdOrderBySortOrderAscNameAsc(userId).stream()
                .collect(Collectors.groupingBy(s -> s.getCategory().getId()));
        for (CategoryEntity c : categoryRepository.findByUserIdOrderBySortOrderAscNameAsc(userId)) {
            List<SubcategoryEntity> subs = subsByCat.getOrDefault(c.getId(), List.of());
            if (subs.isEmpty()) {
                appendRow(out, "CATEGORY", c.getId(), c.getScope().name(), null,
                        c.isHidden() ? "HIDDEN" : "ACTIVE", null, c.getName(), c.getName(),
                        null, null, null, null, "sortOrder=" + c.getSortOrder(), null);
            } else {
                for (SubcategoryEntity s : subs) {
                    appendRow(out, "CATEGORY", c.getId(), c.getScope().name(), null,
                            (c.isHidden() || s.isHidden()) ? "HIDDEN" : "ACTIVE", null,
                            s.getName(), c.getName(), s.getName(), null, null, null,
                            "subId=" + s.getId(), null);
                }
            }
        }

        for (AccountEntity a : accountRepository.findByUserIdOrderByNameAsc(userId)) {
            appendRow(out, "ACCOUNT", a.getId(), "ACTUAL", null,
                    a.isArchived() ? "ARCHIVED" : "ACTIVE", a.getStartingBalance(), a.getName(),
                    null, null, null, null, a.getAccountType().name(), null, null);
        }

        for (IdealMonthEntity m : idealMonthRepository.findByUserIdOrderByMonthDesc(userId)) {
            appendRow(out, "IDEAL_MONTH", m.getId(), "IDEAL", m.getMonth().toString().substring(0, 7),
                    "STARTED", m.getStartingIncoming(), "Starting incoming",
                    null, null, null, null, null, null, null);
        }

        for (IdealTransactionEntity t : idealTransactionRepository
                .findByUserIdAndTxnDateBetweenOrderByTxnDateDescIdDesc(userId, MIN_EXPORT_DATE, MAX_EXPORT_DATE)) {
            appendRow(out, "IDEAL_TRANSACTION", t.getId(), "IDEAL", t.getTxnDate(), t.getType().name(),
                    t.getAmount(), t.getDescription(),
                    t.getCategory() != null ? t.getCategory().getName() : null,
                    t.getSubcategory() != null ? t.getSubcategory().getName() : null,
                    null, null, null, null, t.getNotes());
        }

        for (ActualTransactionEntity t : actualTransactionRepository
                .findByUserIdAndTxnDateBetweenOrderByTxnDateDescIdDesc(userId, MIN_EXPORT_DATE, MAX_EXPORT_DATE)) {
            appendRow(out, "ACTUAL_TRANSACTION", t.getId(), "ACTUAL", t.getTxnDate(), t.getType().name(),
                    t.getAmount(), t.getDescription(),
                    t.getCategory() != null ? t.getCategory().getName() : null,
                    t.getSubcategory() != null ? t.getSubcategory().getName() : null,
                    t.getAccount() != null ? t.getAccount().getName() : null,
                    t.getTransferToAccount() != null ? t.getTransferToAccount().getName() : null,
                    t.getPaymentMethod() != null ? t.getPaymentMethod().name() : null,
                    null, t.getNotes());
        }

        for (PersonEntity p : personRepository.findByUserIdOrderByNameAsc(userId)) {
            appendRow(out, "SPLIT_PERSON", p.getId(), "SPLITS", null,
                    p.isArchived() ? "ARCHIVED" : "ACTIVE", null, p.getName(),
                    null, null, null, null, null,
                    p.isSelf() ? "self=true" : null, p.getContactInfo());
        }

        Map<UUID, List<GroupMemberEntity>> membersByGroup = groupMemberRepository
                .findByUserIdOrderByJoinedAtAsc(userId).stream()
                .collect(Collectors.groupingBy(m -> m.getGroup().getId()));
        for (SplitGroupEntity g : splitGroupRepository.findByUserIdOrderByCreatedAtDesc(userId)) {
            String memberNames = membersByGroup.getOrDefault(g.getId(), List.of()).stream()
                    .map(m -> m.getPerson().getName())
                    .collect(Collectors.joining("; "));
            appendRow(out, "SPLIT_GROUP", g.getId(), "SPLITS", null, g.getStatus().name(),
                    null, g.getName(), null, null, null, null, null,
                    memberNames.isEmpty() ? null : memberNames, g.getDescription());
        }

        List<SplitExpenseEntity> expenses = splitExpenseRepository
                .findByUserIdAndExpenseDateBetweenOrderByExpenseDateDescIdDesc(userId, MIN_EXPORT_DATE, MAX_EXPORT_DATE);
        // By user, not by a list of ids: PostgreSQL allows at most 65,535 parameters.
        Map<UUID, List<SplitParticipantEntity>> participantsByExpense = splitParticipantRepository
                .findByUserIdOrderByCreatedAtAscIdAsc(userId).stream()
                .collect(Collectors.groupingBy(p -> p.getSplitExpense().getId()));

        for (SplitExpenseEntity e : expenses) {
            appendRow(out, "SPLIT_EXPENSE", e.getId(), "SPLITS", e.getExpenseDate(), "EXPENSE",
                    e.getTotalAmount(), e.getDescription(), null, null,
                    e.getCreatedBy().getName(),
                    e.getGroup() != null ? e.getGroup().getName() : null,
                    e.getSplitMethod().name(), null, null);
            for (SplitParticipantEntity p : participantsByExpense.getOrDefault(e.getId(), List.of())) {
                appendRow(out, "SPLIT_PARTICIPANT", p.getId(), "SPLITS", e.getExpenseDate(),
                        "PARTICIPANT", p.getShareAmount(), e.getDescription(), null, null,
                        p.getPerson().getName(), e.getId().toString(), e.getSplitMethod().name(),
                        splitDetails(p), null);
            }
        }

        for (SettlementEntity s : settlementRepository
                .findByUserIdAndSettlementDateBetweenOrderBySettlementDateDescIdDesc(
                        userId, MIN_EXPORT_DATE, MAX_EXPORT_DATE)) {
            appendRow(out, "SETTLEMENT", s.getId(), "SPLITS", s.getSettlementDate(), "SETTLEMENT",
                    s.getAmount(), s.getNote(), null, null,
                    s.getFromPerson().getName(), s.getToPerson().getName(), null,
                    s.getActualTransaction() != null ? "actualTxnId=" + s.getActualTransaction().getId() : null,
                    s.getNote());
        }

        for (RecurringEntryEntity r : recurringEntryRepository.findByUserIdOrderByCreatedAtDesc(userId)) {
            appendRow(out, "RECURRING_TEMPLATE", r.getId(), r.getDomain().name(),
                    r.getLastConfirmedMonth(), r.isActive() ? "ACTIVE" : "PAUSED",
                    r.getAmount(), r.getDescription(),
                    r.getCategory() != null ? r.getCategory().getName() : null,
                    r.getSubcategory() != null ? r.getSubcategory().getName() : null,
                    r.getAccount() != null ? r.getAccount().getName() : null,
                    null, r.getType(), "dayOfMonth=" + r.getDayOfMonth(), null);
        }

        return out.toString();
    }

    private static String splitDetails(SplitParticipantEntity p) {
        String details = "paid=" + p.getPaidAmount();
        if (p.getSplitPercentage() != null) {
            details += "; percentage=" + p.getSplitPercentage().stripTrailingZeros().toPlainString();
        }
        if (p.getSplitUnits() != null) {
            details += "; units=" + p.getSplitUnits().stripTrailingZeros().toPlainString();
        }
        return details;
    }

    private void appendRow(StringBuilder out, Object... cols) {
        if (cols.length != HEADERS.length) {
            throw new IllegalStateException("CSV column count mismatch: expected "
                    + HEADERS.length + ", got " + cols.length);
        }
        for (int i = 0; i < cols.length; i++) {
            if (i > 0) {
                out.append(',');
            }
            out.append(escapeCsvCell(cols[i]));
        }
        out.append("\r\n");
    }

    static String escapeCsvCell(Object value) {
        if (value == null) {
            return "";
        }
        String str = value.toString();
        boolean isText = !(value instanceof Number);
        if (isText && !str.isEmpty()) {
            char first = str.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r'
                    || first == '\n') {
                str = "'" + str;
            }
        }
        if (str.indexOf('"') >= 0 || str.indexOf(',') >= 0 || str.indexOf('\n') >= 0 || str.indexOf('\r') >= 0) {
            return '"' + str.replace("\"", "\"\"") + '"';
        }
        return str;
    }
}
