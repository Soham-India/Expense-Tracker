package com.soham.expensetracker.service;

import com.soham.expensetracker.dto.AddGroupMemberRequest;
import com.soham.expensetracker.dto.BalancesResponse;
import com.soham.expensetracker.dto.CreateGroupRequest;
import com.soham.expensetracker.dto.CreatePersonRequest;
import com.soham.expensetracker.dto.GroupResponse;
import com.soham.expensetracker.dto.PersonResponse;
import com.soham.expensetracker.dto.SettlementRequest;
import com.soham.expensetracker.dto.SettlementResponse;
import com.soham.expensetracker.dto.SplitExpenseRequest;
import com.soham.expensetracker.dto.SplitExpenseResponse;
import com.soham.expensetracker.dto.UpdateGroupRequest;
import com.soham.expensetracker.dto.UpdatePersonRequest;
import com.soham.expensetracker.entity.ActualTransactionEntity;
import com.soham.expensetracker.entity.GroupMemberEntity;
import com.soham.expensetracker.entity.PersonEntity;
import com.soham.expensetracker.entity.SettlementEntity;
import com.soham.expensetracker.entity.SplitExpenseEntity;
import com.soham.expensetracker.entity.SplitGroupEntity;
import com.soham.expensetracker.entity.SplitMethod;
import com.soham.expensetracker.entity.SplitParticipantEntity;
import com.soham.expensetracker.entity.UserEntity;
import com.soham.expensetracker.exception.DuplicateResourceException;
import com.soham.expensetracker.exception.InvalidRequestException;
import com.soham.expensetracker.exception.ResourceInUseException;
import com.soham.expensetracker.exception.ResourceNotFoundException;
import com.soham.expensetracker.repository.ActualTransactionRepository;
import com.soham.expensetracker.repository.GroupMemberRepository;
import com.soham.expensetracker.repository.PersonRepository;
import com.soham.expensetracker.repository.SettlementRepository;
import com.soham.expensetracker.repository.SplitExpenseRepository;
import com.soham.expensetracker.repository.SplitGroupRepository;
import com.soham.expensetracker.repository.SplitParticipantRepository;
import com.soham.expensetracker.repository.UserRepository;
import com.soham.expensetracker.util.EntityVersionCheck;
import com.soham.expensetracker.util.PeriodParser;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SplitService {

    private final PersonRepository personRepository;
    private final SplitGroupRepository splitGroupRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final SplitExpenseRepository splitExpenseRepository;
    private final SplitParticipantRepository splitParticipantRepository;
    private final SettlementRepository settlementRepository;
    private final ActualTransactionRepository actualTransactionRepository;
    private final UserRepository userRepository;
    private final UserTimeService userTimeService;

    // ------------------------------------------------------------------
    // People
    // ------------------------------------------------------------------

    @Transactional
    public PersonResponse createPerson(UUID userId, CreatePersonRequest request) {
        PersonEntity person = new PersonEntity();
        person.setUser(userRepository.getReferenceById(userId));
        applyPerson(person, request.name(), request.contactInfo(), false);
        return PersonResponse.from(personRepository.save(person));
    }

    @Transactional(readOnly = true)
    public List<PersonResponse> listPeople(UUID userId, boolean includeArchived) {
        return (includeArchived
                ? personRepository.findByUserIdOrderByNameAsc(userId)
                : personRepository.findByUserIdAndArchivedFalseOrderByNameAsc(userId))
                .stream().map(PersonResponse::from).toList();
    }

    @Transactional
    public PersonResponse updatePerson(UUID userId, UUID personId, UpdatePersonRequest request) {
        PersonEntity person = getOwnedPerson(userId, personId);
        EntityVersionCheck.requireMatching(request.version(), person.getVersion(), "Person");
        applyPerson(person, request.name(), request.contactInfo(), request.archived());
        personRepository.flush();
        return PersonResponse.from(person);
    }

    @Transactional
    public void deletePerson(UUID userId, UUID personId) {
        PersonEntity person = getOwnedPerson(userId, personId);
        if (person.isSelf()) {
            throw new InvalidRequestException("Your own person record cannot be deleted");
        }
        try {
            personRepository.delete(person);
            personRepository.flush();
        } catch (DataIntegrityViolationException e) {
            throw new ResourceInUseException(
                    "Person is referenced by splits, groups or settlements and cannot be deleted; archive them instead");
        }
    }

    // ------------------------------------------------------------------
    // Groups
    // ------------------------------------------------------------------

    @Transactional
    public GroupResponse createGroup(UUID userId, CreateGroupRequest request) {
        SplitGroupEntity group = new SplitGroupEntity();
        group.setUser(userRepository.getReferenceById(userId));
        applyGroup(group, request.name(), request.description());
        group = splitGroupRepository.save(group);

        Set<UUID> seen = new HashSet<>();
        if (request.memberPersonIds() != null) {
            for (UUID personId : request.memberPersonIds()) {
                if (seen.add(personId)) {
                    addMemberInternal(userId, group, personId);
                }
            }
        }
        return toGroupResponse(group);
    }

    @Transactional(readOnly = true)
    public List<GroupResponse> listGroups(UUID userId) {
        List<SplitGroupEntity> groups = splitGroupRepository.findByUserIdOrderByCreatedAtDesc(userId);
        if (groups.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<GroupMemberEntity>> membersByGroup = groupMemberRepository
                .findByUserIdOrderByJoinedAtAsc(userId).stream()
                .collect(Collectors.groupingBy(m -> m.getGroup().getId()));
        return groups.stream()
                .map(group -> toGroupResponse(group, membersByGroup.getOrDefault(group.getId(), List.of())))
                .toList();
    }

    @Transactional(readOnly = true)
    public GroupResponse getGroup(UUID userId, UUID groupId) {
        return toGroupResponse(getOwnedGroup(userId, groupId));
    }

    @Transactional
    public GroupResponse updateGroup(UUID userId, UUID groupId, UpdateGroupRequest request) {
        SplitGroupEntity group = getOwnedGroup(userId, groupId);
        EntityVersionCheck.requireMatching(request.version(), group.getVersion(), "Group");
        applyGroup(group, request.name(), request.description());
        group.setStatus(request.status());
        splitGroupRepository.flush();
        return toGroupResponse(group);
    }

    @Transactional
    public GroupResponse addGroupMember(UUID userId, UUID groupId, AddGroupMemberRequest request) {
        SplitGroupEntity group = getOwnedGroup(userId, groupId);
        addMemberInternal(userId, group, request.personId());
        return toGroupResponse(group);
    }

    @Transactional
    public void removeGroupMember(UUID userId, UUID groupId, UUID personId) {
        getOwnedGroup(userId, groupId);
        GroupMemberEntity member = groupMemberRepository.findByGroupIdAndPersonId(groupId, personId)
                .orElseThrow(() -> new ResourceNotFoundException("Person is not a member of this group"));
        groupMemberRepository.delete(member);
    }

    @Transactional
    public void deleteGroup(UUID userId, UUID groupId) {
        SplitGroupEntity group = getOwnedGroup(userId, groupId);
        if (splitExpenseRepository.existsByGroupId(groupId)) {
            throw new ResourceInUseException(
                    "Group has split expenses and cannot be deleted; archive it instead");
        }
        groupMemberRepository.deleteByGroupId(groupId);
        groupMemberRepository.flush();
        splitGroupRepository.delete(group);
    }

    // ------------------------------------------------------------------
    // Split expenses
    // ------------------------------------------------------------------

    @Transactional
    public SplitExpenseResponse createExpense(UUID userId, SplitExpenseRequest request) {
        SplitExpenseEntity expense = new SplitExpenseEntity();
        expense.setUser(userRepository.getReferenceById(userId));
        expense.setCreatedBy(getOwnedPerson(userId, request.createdByPersonId()));
        if (request.groupId() != null) {
            expense.setGroup(getOwnedGroup(userId, request.groupId()));
        }
        applyExpenseFields(expense, request);
        splitExpenseRepository.save(expense);
        List<SplitParticipantEntity> participants = replaceParticipants(userId, expense, request, Set.of());
        return SplitExpenseResponse.from(expense, participants);
    }

    @Transactional(readOnly = true)
    public List<SplitExpenseResponse> listExpenses(UUID userId, String rawMonth, UUID groupId) {
        YearMonth month = PeriodParser.parseOptionalMonth(rawMonth, () -> userTimeService.currentMonthFor(userId));
        List<SplitExpenseEntity> expenses;
        if (groupId != null) {
            getOwnedGroup(userId, groupId);
            expenses = splitExpenseRepository.findByUserIdAndGroupIdAndExpenseDateBetweenOrderByExpenseDateDescIdDesc(
                    userId, groupId, month.atDay(1), month.atEndOfMonth());
        } else {
            expenses = splitExpenseRepository.findByUserIdAndExpenseDateBetweenOrderByExpenseDateDescIdDesc(
                    userId, month.atDay(1), month.atEndOfMonth());
        }
        if (expenses.isEmpty()) {
            return List.of();
        }
        List<UUID> expenseIds = expenses.stream().map(SplitExpenseEntity::getId).toList();
        Map<UUID, List<SplitParticipantEntity>> byExpense = participantsForExpenses(expenseIds);
        return expenses.stream()
                .map(e -> SplitExpenseResponse.from(e, byExpense.getOrDefault(e.getId(), List.of())))
                .toList();
    }

    @Transactional(readOnly = true)
    public SplitExpenseResponse getExpense(UUID userId, UUID expenseId) {
        SplitExpenseEntity expense = getOwnedExpense(userId, expenseId);
        return SplitExpenseResponse.from(expense,
                splitParticipantRepository.findBySplitExpenseIdOrderByCreatedAtAscIdAsc(expenseId));
    }

    @Transactional
    public SplitExpenseResponse updateExpense(UUID userId, UUID expenseId, SplitExpenseRequest request) {
        SplitExpenseEntity expense = getOwnedExpense(userId, expenseId);
        EntityVersionCheck.requireMatching(request.version(), expense.getVersion(), "Split expense");
        Set<UUID> existingParticipantIds = splitParticipantRepository
                .findBySplitExpenseIdOrderByCreatedAtAscIdAsc(expenseId).stream()
                .map(p -> p.getPerson().getId())
                .collect(Collectors.toSet());
        expense.setCreatedBy(getOwnedPerson(userId, request.createdByPersonId()));
        if (request.groupId() != null) {
            expense.setGroup(getOwnedGroup(userId, request.groupId()));
        } else {
            expense.setGroup(null);
        }
        applyExpenseFields(expense, request);
        // Shares live in another table. Touch the expense itself so its version
        // moves even when only the participants changed.
        expense.setUpdatedAt(OffsetDateTime.now());
        List<SplitParticipantEntity> participants = replaceParticipants(
                userId, expense, request, existingParticipantIds);
        splitExpenseRepository.flush();
        return SplitExpenseResponse.from(expense, participants);
    }

    @Transactional
    public void deleteExpense(UUID userId, UUID expenseId) {
        splitExpenseRepository.delete(getOwnedExpense(userId, expenseId));
    }

    // ------------------------------------------------------------------
    // Settlements
    // ------------------------------------------------------------------

    /**
     * Recorded exactly as stated (§7.7): no outstanding-balance validation,
     * no automatic Actual transaction. The actualTransactionId link is only
     * set when the caller explicitly provides one.
     */
    @Transactional
    public SettlementResponse createSettlement(UUID userId, SettlementRequest request) {
        SettlementEntity settlement = new SettlementEntity();
        settlement.setUser(userRepository.getReferenceById(userId));
        applySettlement(userId, settlement, request);
        return SettlementResponse.from(settlementRepository.save(settlement));
    }

    @Transactional(readOnly = true)
    public List<SettlementResponse> listSettlements(UUID userId, String rawMonth) {
        YearMonth month = PeriodParser.parseOptionalMonth(rawMonth, () -> userTimeService.currentMonthFor(userId));
        return settlementRepository
                .findByUserIdAndSettlementDateBetweenOrderBySettlementDateDescIdDesc(
                        userId, month.atDay(1), month.atEndOfMonth())
                .stream().map(SettlementResponse::from).toList();
    }

    @Transactional
    public SettlementResponse updateSettlement(UUID userId, UUID settlementId, SettlementRequest request) {
        SettlementEntity settlement = getOwnedSettlement(userId, settlementId);
        EntityVersionCheck.requireMatching(request.version(), settlement.getVersion(), "Settlement");
        applySettlement(userId, settlement, request);
        settlementRepository.flush();
        return SettlementResponse.from(settlement);
    }

    @Transactional
    public void deleteSettlement(UUID userId, UUID settlementId) {
        settlementRepository.delete(getOwnedSettlement(userId, settlementId));
    }

    // ------------------------------------------------------------------
    // Balances (§7.6) — derived from a pairwise debt matrix:
    // debt[a][b] = amount a owes b. Ledger entries add, settlements
    // subtract (recorded as stated, so they may overpay and flip a pair).
    // ------------------------------------------------------------------

    /** Balances today. Future-dated entries count once their date arrives, as in accounts and reports. */
    @Transactional(readOnly = true)
    public BalancesResponse balances(UUID userId) {
        return balancesAsOf(userId, userTimeService.todayFor(userId));
    }

    @Transactional(readOnly = true)
    public BalancesResponse balancesAsOf(UUID userId, LocalDate asOfDate) {
        return computeBalances(
                userId,
                splitParticipantRepository.sumSinglePayerDebtsUpTo(userId, asOfDate),
                splitParticipantRepository.findNetsNeedingPairingUpTo(userId, asOfDate),
                settlementRepository.sumByPairForUserUpTo(userId, asOfDate));
    }

    private BalancesResponse computeBalances(UUID userId,
                                             List<SplitParticipantRepository.PairDebtProjection> singlePayerDebts,
                                             List<SplitParticipantRepository.ParticipantNetProjection> pairingNets,
                                             List<SettlementRepository.PairTotalProjection> settlementTotals) {
        PersonEntity self = personRepository.findByUserIdAndSelfTrue(userId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Self person record missing — re-registering is required"));

        Map<UUID, Map<UUID, BigDecimal>> debt = new HashMap<>();

        // Normal expenses (one person fronted, fully paid) are summed by the database.
        // Only the rest need the pairing algorithm, so history is not loaded row by row.
        for (SplitParticipantRepository.PairDebtProjection d : singlePayerDebts) {
            debt.computeIfAbsent(d.getDebtorId(), k -> new HashMap<>())
                    .merge(d.getCreditorId(), d.getTotalAmount(), BigDecimal::add);
        }
        Map<UUID, Map<UUID, BigDecimal>> netsByExpense = new HashMap<>();
        for (SplitParticipantRepository.ParticipantNetProjection p : pairingNets) {
            netsByExpense.computeIfAbsent(p.getExpenseId(), k -> new LinkedHashMap<>())
                    .put(p.getPersonId(), p.getNet());
        }
        for (Map<UUID, BigDecimal> nets : netsByExpense.values()) {
            for (SplitAlgorithms.LedgerEntry entry : SplitAlgorithms.greedyPairing(nets)) {
                debt.computeIfAbsent(entry.debtorId(), k -> new HashMap<>())
                        .merge(entry.creditorId(), entry.amount(), BigDecimal::add);
            }
        }
        for (SettlementRepository.PairTotalProjection s : settlementTotals) {
            debt.computeIfAbsent(s.getFromPersonId(), k -> new HashMap<>())
                    .merge(s.getToPersonId(), s.getTotalAmount().negate(), BigDecimal::add);
        }

        Map<UUID, PersonEntity> personById = new HashMap<>();
        personRepository.findByUserIdOrderByNameAsc(userId).forEach(p -> personById.put(p.getId(), p));

        BigDecimal youOwe = BigDecimal.ZERO;
        BigDecimal owedToYou = BigDecimal.ZERO;
        List<BalancesResponse.PersonBalance> peopleBalances = new ArrayList<>();
        List<BalancesResponse.PairDebt> pairs = new ArrayList<>();

        for (Map.Entry<UUID, PersonEntity> entry : personById.entrySet()) {
            PersonEntity person = entry.getValue();
            if (person.isSelf()) {
                continue;
            }
            BigDecimal netWithPerson = netOwes(debt, self.getId(), person.getId());
            if (netWithPerson.signum() > 0) {
                youOwe = youOwe.add(netWithPerson);
            } else if (netWithPerson.signum() < 0) {
                owedToYou = owedToYou.add(netWithPerson.negate());
            }
            if (!person.isArchived() || netWithPerson.signum() != 0) {
                peopleBalances.add(new BalancesResponse.PersonBalance(
                        person.getId(), person.getName(), false, netWithPerson));
            }
        }

        List<UUID> ids = new ArrayList<>(personById.keySet());
        for (int i = 0; i < ids.size(); i++) {
            for (int j = i + 1; j < ids.size(); j++) {
                BigDecimal net = netOwes(debt, ids.get(i), ids.get(j));
                if (net.signum() == 0) {
                    continue;
                }
                UUID debtorId = net.signum() > 0 ? ids.get(i) : ids.get(j);
                UUID creditorId = debtorId.equals(ids.get(i)) ? ids.get(j) : ids.get(i);
                pairs.add(new BalancesResponse.PairDebt(
                        debtorId, personById.get(debtorId).getName(),
                        creditorId, personById.get(creditorId).getName(), net.abs()));
            }
        }
        pairs.sort(java.util.Comparator.comparing(BalancesResponse.PairDebt::fromPersonName)
                .thenComparing(BalancesResponse.PairDebt::toPersonName));

        return new BalancesResponse(youOwe, owedToYou, owedToYou.subtract(youOwe),
                peopleBalances.stream()
                        .sorted(java.util.Comparator.comparing(BalancesResponse.PersonBalance::personName))
                        .toList(),
                pairs);
    }

    /**
     * netOwes(debt, a, b) > 0 means a owes b that amount.
     */
    private BigDecimal netOwes(Map<UUID, Map<UUID, BigDecimal>> debt, UUID a, UUID b) {
        BigDecimal ab = debt.getOrDefault(a, Map.of()).getOrDefault(b, BigDecimal.ZERO);
        BigDecimal ba = debt.getOrDefault(b, Map.of()).getOrDefault(a, BigDecimal.ZERO);
        return ab.subtract(ba);
    }

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

    private void applyPerson(PersonEntity person, String name, String contactInfo, boolean archived) {
        person.setName(name.trim());
        person.setContactInfo(PeriodParser.trimToNull(contactInfo));
        person.setArchived(archived);
    }

    private void applyGroup(SplitGroupEntity group, String name, String description) {
        group.setName(name.trim());
        group.setDescription(PeriodParser.trimToNull(description));
    }

    private void addMemberInternal(UUID userId, SplitGroupEntity group, UUID personId) {
        PersonEntity person = getOwnedPerson(userId, personId);
        if (groupMemberRepository.existsByGroupIdAndPersonId(group.getId(), personId)) {
            throw new DuplicateResourceException("Person is already a member of this group");
        }
        GroupMemberEntity member = new GroupMemberEntity();
        member.setUser(group.getUser());
        member.setGroup(group);
        member.setPerson(person);
        groupMemberRepository.save(member);
    }

    private void applySettlement(UUID userId, SettlementEntity settlement, SettlementRequest request) {
        SplitAlgorithms.requireMoneyScale(request.amount(), "Settlement amount");
        PersonEntity from = getOwnedPerson(userId, request.fromPersonId());
        PersonEntity to = getOwnedPerson(userId, request.toPersonId());
        if (from.getId().equals(to.getId())) {
            throw new InvalidRequestException("A settlement needs two different people");
        }
        settlement.setFromPerson(from);
        settlement.setToPerson(to);
        settlement.setAmount(request.amount().setScale(2, RoundingMode.UNNECESSARY));
        settlement.setSettlementDate(request.date());
        settlement.setNote(PeriodParser.trimToNull(request.note()));
        if (request.actualTransactionId() != null) {
            ActualTransactionEntity txn = actualTransactionRepository
                    .findByUserIdAndId(userId, request.actualTransactionId())
                    .orElseThrow(() -> new ResourceNotFoundException("Actual transaction not found"));
            settlement.setActualTransaction(txn);
        } else {
            settlement.setActualTransaction(null);
        }
    }

    private void applyExpenseFields(SplitExpenseEntity expense, SplitExpenseRequest request) {
        expense.setTotalAmount(request.totalAmount());
        expense.setSplitMethod(request.splitMethod());
        expense.setDescription(PeriodParser.trimToNull(request.description()));
        expense.setExpenseDate(request.date());
    }

    /**
     * Recomputes canonical shares server-side (client hints are never
     * trusted), validates that paid amounts equal the total (M1), preserves
     * existing archived participants on edit while blocking newly added
     * archived people (M6), replaces all participant rows, and returns the
     * fresh set. Ledger is derived at read time, so replacement is always safe.
     */
    private List<SplitParticipantEntity> replaceParticipants(UUID userId,
                                                             SplitExpenseEntity expense,
                                                             SplitExpenseRequest request,
                                                             Set<UUID> existingParticipantIds) {
        List<SplitExpenseRequest.ParticipantInput> inputs = request.participants();
        if (inputs == null || inputs.isEmpty()) {
            throw new InvalidRequestException("At least one participant is required");
        }
        Set<UUID> uniqueIds = new HashSet<>();
        for (var input : inputs) {
            if (!uniqueIds.add(input.personId())) {
                throw new InvalidRequestException("Each person may appear only once in the participants list");
            }
        }

        List<PersonEntity> people = new ArrayList<>();
        BigDecimal totalPaid = BigDecimal.ZERO;
        for (var input : inputs) {
            PersonEntity person = getOwnedPerson(userId, input.personId());
            if (person.isArchived() && !existingParticipantIds.contains(person.getId())) {
                throw new InvalidRequestException(
                        "'" + person.getName() + "' is archived and cannot be added to a split");
            }
            people.add(person);
            BigDecimal paid = input.paidAmount() == null ? BigDecimal.ZERO : input.paidAmount();
            SplitAlgorithms.requireMoneyScale(paid, "Paid amount");
            totalPaid = totalPaid.add(paid);
        }

        if (totalPaid.compareTo(request.totalAmount()) != 0) {
            throw new InvalidRequestException(
                    "Sum of paid amounts (" + totalPaid.setScale(2, RoundingMode.HALF_UP)
                            + ") must equal the total amount ("
                            + request.totalAmount().setScale(2, RoundingMode.HALF_UP) + ")");
        }

        List<BigDecimal> shares = switch (expense.getSplitMethod()) {
            case EQUAL -> SplitAlgorithms.distributeEqual(request.totalAmount(), inputs.size());
            case EXACT -> SplitAlgorithms.distributeExact(request.totalAmount(), shareValues(inputs));
            case PERCENTAGE -> SplitAlgorithms.distributePercentage(request.totalAmount(), shareValues(inputs));
            case SHARE -> SplitAlgorithms.distributeByUnits(request.totalAmount(), shareValues(inputs));
        };

        splitParticipantRepository.deleteBySplitExpenseId(expense.getId());
        splitParticipantRepository.flush();

        List<SplitParticipantEntity> saved = new ArrayList<>();
        for (int i = 0; i < inputs.size(); i++) {
            var input = inputs.get(i);
            SplitParticipantEntity participant = new SplitParticipantEntity();
            participant.setUser(expense.getUser());
            participant.setSplitExpense(expense);
            participant.setPerson(people.get(i));
            participant.setShareAmount(shares.get(i));
            participant.setPaidAmount(input.paidAmount() == null
                    ? BigDecimal.ZERO
                    : input.paidAmount().setScale(2, RoundingMode.UNNECESSARY));
            if (expense.getSplitMethod() == SplitMethod.PERCENTAGE) {
                participant.setSplitPercentage(input.shareValue());
            } else if (expense.getSplitMethod() == SplitMethod.SHARE) {
                participant.setSplitUnits(input.shareValue());
            }
            saved.add(participant);
        }
        return splitParticipantRepository.saveAll(saved);
    }

    private List<BigDecimal> shareValues(List<SplitExpenseRequest.ParticipantInput> inputs) {
        for (var input : inputs) {
            if (input.shareValue() == null || input.shareValue().signum() < 0) {
                throw new InvalidRequestException(
                        "Every participant needs a non-negative shareValue for this split method");
            }
        }
        return inputs.stream().map(SplitExpenseRequest.ParticipantInput::shareValue).toList();
    }

    private Map<UUID, List<SplitParticipantEntity>> participantsForExpenses(Collection<UUID> expenseIds) {
        if (expenseIds.isEmpty()) {
            return Map.of();
        }
        return splitParticipantRepository.findBySplitExpenseIdInOrderByCreatedAtAscIdAsc(expenseIds).stream()
                .collect(Collectors.groupingBy(p -> p.getSplitExpense().getId()));
    }

    private GroupResponse toGroupResponse(SplitGroupEntity group) {
        return toGroupResponse(group, groupMemberRepository.findByGroupIdOrderByJoinedAtAsc(group.getId()));
    }

    private GroupResponse toGroupResponse(SplitGroupEntity group, List<GroupMemberEntity> members) {
        return new GroupResponse(group.getId(), group.getName(), group.getDescription(), group.getStatus(),
                members.stream()
                        .map(m -> GroupResponse.MemberResponse.from(m.getPerson()))
                        .toList(),
                group.getVersion());
    }

    private PersonEntity getOwnedPerson(UUID userId, UUID personId) {
        return personRepository.findByUserIdAndId(userId, personId)
                .orElseThrow(() -> new ResourceNotFoundException("Person not found"));
    }

    private SplitGroupEntity getOwnedGroup(UUID userId, UUID groupId) {
        return splitGroupRepository.findByUserIdAndId(userId, groupId)
                .orElseThrow(() -> new ResourceNotFoundException("Group not found"));
    }

    private SplitExpenseEntity getOwnedExpense(UUID userId, UUID expenseId) {
        return splitExpenseRepository.findByUserIdAndId(userId, expenseId)
                .orElseThrow(() -> new ResourceNotFoundException("Split expense not found"));
    }

    private SettlementEntity getOwnedSettlement(UUID userId, UUID settlementId) {
        return settlementRepository.findByUserIdAndId(userId, settlementId)
                .orElseThrow(() -> new ResourceNotFoundException("Settlement not found"));
    }
}
