package com.soham.expensetracker.service;

import com.soham.expensetracker.dto.AccountResponse;
import com.soham.expensetracker.dto.AccountsResponse;
import com.soham.expensetracker.dto.ActualTransactionRequest;
import com.soham.expensetracker.dto.ActualTransactionResponse;
import com.soham.expensetracker.dto.CreateAccountRequest;
import com.soham.expensetracker.dto.UpdateAccountRequest;
import com.soham.expensetracker.entity.AccountEntity;
import com.soham.expensetracker.entity.ActualTransactionEntity;
import com.soham.expensetracker.entity.ActualTxnType;
import com.soham.expensetracker.entity.CategoryEntity;
import com.soham.expensetracker.entity.CategoryScope;
import com.soham.expensetracker.entity.RecurringEntryEntity;
import com.soham.expensetracker.entity.SubcategoryEntity;
import com.soham.expensetracker.exception.DuplicateResourceException;
import com.soham.expensetracker.exception.InvalidRequestException;
import com.soham.expensetracker.exception.ResourceInUseException;
import com.soham.expensetracker.exception.ResourceNotFoundException;
import com.soham.expensetracker.repository.AccountRepository;
import com.soham.expensetracker.repository.ActualTransactionRepository;
import com.soham.expensetracker.repository.CategoryRepository;
import com.soham.expensetracker.repository.RecurringConfirmationRepository;
import com.soham.expensetracker.repository.SubcategoryRepository;
import com.soham.expensetracker.repository.UserRepository;
import com.soham.expensetracker.util.EntityVersionCheck;
import com.soham.expensetracker.util.PeriodParser;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ActualService {

    private final AccountRepository accountRepository;
    private final ActualTransactionRepository actualTransactionRepository;
    private final CategoryRepository categoryRepository;
    private final SubcategoryRepository subcategoryRepository;
    private final RecurringConfirmationRepository recurringConfirmationRepository;
    private final UserRepository userRepository;
    private final UserTimeService userTimeService;

    @Transactional
    public AccountResponse createAccount(UUID userId, CreateAccountRequest request) {
        String name = request.name().trim();
        if (accountRepository.existsByUserIdAndNameIgnoreCase(userId, name)) {
            throw new DuplicateResourceException("An account named '" + name + "' already exists");
        }
        AccountEntity account = new AccountEntity();
        account.setUser(userRepository.getReferenceById(userId));
        account.setName(name);
        account.setAccountType(request.accountType());
        account.setStartingBalance(request.startingBalance());
        return toResponse(accountRepository.save(account), BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO);
    }

    @Transactional(readOnly = true)
    public AccountsResponse listAccounts(UUID userId, boolean includeArchived) {
        List<AccountEntity> accounts = includeArchived
                ? accountRepository.findByUserIdOrderByNameAsc(userId)
                : accountRepository.findByUserIdAndArchivedFalseOrderByNameAsc(userId);
        Map<UUID, ActualTransactionRepository.AccountMovementProjection> movementsByAccount =
                movementsByAccount(userId);
        List<AccountResponse> responses = accounts.stream()
                .map(account -> toResponseWithMovements(account, movementsByAccount.get(account.getId())))
                .toList();
        boolean allConfigured = responses.stream()
                .allMatch(account -> account.startingBalance() != null);
        return new AccountsResponse(responses, allConfigured);
    }

    @Transactional(readOnly = true)
    public AccountResponse getAccount(UUID userId, UUID accountId) {
        AccountEntity account = getOwned(userId, accountId);
        return toResponseWithMovements(account, movementsByAccount(userId).get(accountId));
    }

    @Transactional
    public AccountResponse updateAccount(UUID userId, UUID accountId, UpdateAccountRequest request) {
        AccountEntity account = getOwned(userId, accountId);
        EntityVersionCheck.requireMatching(request.version(), account.getVersion(), "Account");
        String name = request.name().trim();
        if (accountRepository.existsByUserIdAndNameIgnoreCaseAndIdNot(userId, name, accountId)) {
            throw new DuplicateResourceException("An account named '" + name + "' already exists");
        }
        account.setName(name);
        account.setAccountType(request.accountType());
        account.setStartingBalance(request.startingBalance());
        account.setArchived(request.archived());
        accountRepository.flush();
        return toResponseWithMovements(account, movementsByAccount(userId).get(accountId));
    }

    @Transactional
    public void deleteAccount(UUID userId, UUID accountId) {
        AccountEntity account = getOwned(userId, accountId);
        try {
            accountRepository.delete(account);
            accountRepository.flush();
        } catch (DataIntegrityViolationException e) {
            throw new ResourceInUseException(
                    "Account is referenced by transactions and cannot be deleted; archive it instead");
        }
    }

    @Transactional
    public ActualTransactionResponse addTransaction(UUID userId, ActualTransactionRequest request) {
        ResolvedAccounts resolved = validateShape(userId, request);

        ActualTransactionEntity txn = new ActualTransactionEntity();
        txn.setUser(userRepository.getReferenceById(userId));
        applyRequest(userId, txn, request, resolved);
        return ActualTransactionResponse.from(actualTransactionRepository.save(txn));
    }

    @Transactional(readOnly = true)
    public List<ActualTransactionResponse> listTransactions(UUID userId, String rawMonth,
                                                            ActualTxnType type, UUID accountId) {
        YearMonth month = PeriodParser.parseOptionalMonth(rawMonth, () -> userTimeService.currentMonthFor(userId));
        LocalDate start = month.atDay(1);
        LocalDate end = month.atEndOfMonth();

        List<ActualTransactionEntity> txns;
        if (accountId != null) {
            getOwned(userId, accountId);
            txns = type == null
                    ? actualTransactionRepository.findByAccountInvolvementAndDateBetween(
                            userId, accountId, start, end)
                    : actualTransactionRepository.findByAccountInvolvementAndTypeAndDateBetween(
                            userId, accountId, type, start, end);
        } else if (type != null) {
            txns = actualTransactionRepository.findByUserIdAndTypeAndTxnDateBetweenOrderByTxnDateDescIdDesc(
                    userId, type, start, end);
        } else {
            txns = actualTransactionRepository.findByUserIdAndTxnDateBetweenOrderByTxnDateDescIdDesc(
                    userId, start, end);
        }
        return txns.stream().map(ActualTransactionResponse::from).toList();
    }

    @Transactional
    public ActualTransactionResponse updateTransaction(UUID userId, UUID txnId, ActualTransactionRequest request) {
        ActualTransactionEntity txn = actualTransactionRepository.findByUserIdAndId(userId, txnId)
                .orElseThrow(() -> new ResourceNotFoundException("Actual transaction not found"));
        EntityVersionCheck.requireMatching(request.version(), txn.getVersion(), "Actual transaction");
        ResolvedAccounts resolved = validateShape(userId, request);
        applyRequest(userId, txn, request, resolved);
        actualTransactionRepository.flush();
        return ActualTransactionResponse.from(txn);
    }

    @Transactional
    public void deleteTransaction(UUID userId, UUID txnId) {
        ActualTransactionEntity txn = actualTransactionRepository.findByUserIdAndId(userId, txnId)
                .orElseThrow(() -> new ResourceNotFoundException("Actual transaction not found"));
        recurringConfirmationRepository.findByActualTransactionId(txnId).ifPresent(conf -> {
            RecurringEntryEntity template = conf.getRecurringEntry();
            recurringConfirmationRepository.delete(conf);
            recurringConfirmationRepository.flush();
            if (template != null) {
                template.setLastConfirmedMonth(
                        recurringConfirmationRepository.findLatestConfirmedMonth(template.getId()).orElse(null));
            }
        });
        actualTransactionRepository.delete(txn);
    }

    private void applyRequest(UUID userId,
                              ActualTransactionEntity txn,
                              ActualTransactionRequest request,
                              ResolvedAccounts resolved) {
        txn.setType(request.type());
        txn.setAmount(request.amount());
        txn.setCategory(resolveCategory(userId, request));
        txn.setSubcategory(resolveSubcategory(userId, request));
        txn.setAccount(resolved.account());
        txn.setTransferToAccount(resolved.transferToAccount());
        txn.setPaymentMethod(request.paymentMethod());
        txn.setDescription(PeriodParser.trimToNull(request.description()));
        txn.setTxnDate(request.date());
        txn.setNotes(PeriodParser.trimToNull(request.notes()));
    }

    /**
     * Validates the shape rules of §6.5/§24: transfers need two distinct owned
     * accounts and are never income or expense (no category); non-transfers
     * never carry a transfer target. Category scope is enforced as
     * ACTUAL/BOTH only.
     */
    private ResolvedAccounts validateShape(UUID userId, ActualTransactionRequest request) {
        if (request.type() == ActualTxnType.TRANSFER) {
            if (request.categoryId() != null || request.subcategoryId() != null) {
                throw new InvalidRequestException(
                        "Transfers are not income or expense — remove the category/subcategory");
            }
            if (request.accountId() == null || request.transferToAccountId() == null) {
                throw new InvalidRequestException("A transfer requires both a source and a target account");
            }
            if (request.accountId().equals(request.transferToAccountId())) {
                throw new InvalidRequestException("Source and target accounts must be different");
            }
            return new ResolvedAccounts(getOwned(userId, request.accountId()),
                    getOwned(userId, request.transferToAccountId()));
        }

        if (request.transferToAccountId() != null) {
            throw new InvalidRequestException(
                    "transferToAccountId is only valid for TRANSFER transactions");
        }
        AccountEntity account = request.accountId() == null ? null : getOwned(userId, request.accountId());
        return new ResolvedAccounts(account, null);
    }

    private CategoryEntity resolveCategory(UUID userId, ActualTransactionRequest request) {
        if (request.categoryId() == null) {
            return null;
        }
        CategoryEntity category = categoryRepository.findByUserIdAndId(userId, request.categoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Category not found"));
        if (category.getScope() == CategoryScope.IDEAL) {
            throw new InvalidRequestException(
                    "Category '" + category.getName() + "' is not available in the Actual system (scope: IDEAL)");
        }
        return category;
    }

    private SubcategoryEntity resolveSubcategory(UUID userId, ActualTransactionRequest request) {
        if (request.subcategoryId() == null) {
            return null;
        }
        if (request.categoryId() == null) {
            throw new InvalidRequestException("categoryId is required when a subcategoryId is provided");
        }
        SubcategoryEntity subcategory = subcategoryRepository.findByIdAndCategoryUserId(request.subcategoryId(), userId)
                .orElseThrow(() -> new ResourceNotFoundException("Subcategory not found"));
        if (!subcategory.getCategory().getId().equals(request.categoryId())) {
            throw new InvalidRequestException("Subcategory does not belong to the provided category");
        }
        return subcategory;
    }

    private Map<UUID, ActualTransactionRepository.AccountMovementProjection> movementsByAccount(UUID userId) {
        Map<UUID, ActualTransactionRepository.AccountMovementProjection> byId = new HashMap<>();
        LocalDate today = userTimeService.todayFor(userId);
        for (var movement : actualTransactionRepository.summarizeAccountMovements(userId, today)) {
            byId.put(movement.getAccountId(), movement);
        }
        return byId;
    }

    private AccountResponse toResponseWithMovements(
            AccountEntity account,
            ActualTransactionRepository.AccountMovementProjection movement) {
        BigDecimal totalInflow = movement != null && movement.getTotalInflow() != null
                ? movement.getTotalInflow()
                : BigDecimal.ZERO;
        BigDecimal totalOutflow = movement != null && movement.getTotalOutflow() != null
                ? movement.getTotalOutflow()
                : BigDecimal.ZERO;
        BigDecimal projectedInflow = movement != null && movement.getProjectedInflow() != null
                ? movement.getProjectedInflow()
                : totalInflow;
        BigDecimal projectedOutflow = movement != null && movement.getProjectedOutflow() != null
                ? movement.getProjectedOutflow()
                : totalOutflow;
        return toResponse(account, totalInflow, totalOutflow, projectedInflow, projectedOutflow);
    }

    private AccountResponse toResponse(AccountEntity account,
                                       BigDecimal totalInflow,
                                       BigDecimal totalOutflow,
                                       BigDecimal projectedInflow,
                                       BigDecimal projectedOutflow) {
        BigDecimal starting = account.getStartingBalance();
        BigDecimal currentBalance = starting == null
                ? null
                : starting.add(totalInflow).subtract(totalOutflow);
        BigDecimal projectedBalance = starting == null
                ? null
                : starting.add(projectedInflow).subtract(projectedOutflow);
        return new AccountResponse(
                account.getId(),
                account.getName(),
                account.getAccountType(),
                starting,
                account.isArchived(),
                totalInflow,
                totalOutflow,
                currentBalance,
                projectedBalance,
                account.getVersion());
    }

    private AccountEntity getOwned(UUID userId, UUID accountId) {
        return accountRepository.findByUserIdAndId(userId, accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found"));
    }

    private record ResolvedAccounts(AccountEntity account, AccountEntity transferToAccount) {
    }
}
