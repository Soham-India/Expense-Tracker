package com.soham.expensetracker.service;

import com.soham.expensetracker.dto.BalancesResponse;
import com.soham.expensetracker.dto.SettlementRequest;
import com.soham.expensetracker.dto.SettlementResponse;
import com.soham.expensetracker.dto.SplitExpenseRequest;
import com.soham.expensetracker.dto.SplitExpenseResponse;
import com.soham.expensetracker.entity.PersonEntity;
import com.soham.expensetracker.entity.SettlementEntity;
import com.soham.expensetracker.entity.SplitExpenseEntity;
import com.soham.expensetracker.entity.SplitMethod;
import com.soham.expensetracker.entity.SplitParticipantEntity;
import com.soham.expensetracker.exception.ConflictException;
import com.soham.expensetracker.exception.InvalidRequestException;
import com.soham.expensetracker.repository.ActualTransactionRepository;
import com.soham.expensetracker.repository.GroupMemberRepository;
import com.soham.expensetracker.repository.PersonRepository;
import com.soham.expensetracker.repository.SettlementRepository;
import com.soham.expensetracker.repository.SplitExpenseRepository;
import com.soham.expensetracker.repository.SplitGroupRepository;
import com.soham.expensetracker.repository.SplitParticipantRepository;
import com.soham.expensetracker.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SplitServiceTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 7, 15);

    @Mock
    private PersonRepository personRepository;
    @Mock
    private SplitGroupRepository splitGroupRepository;
    @Mock
    private GroupMemberRepository groupMemberRepository;
    @Mock
    private SplitExpenseRepository splitExpenseRepository;
    @Mock
    private SplitParticipantRepository splitParticipantRepository;
    @Mock
    private SettlementRepository settlementRepository;
    @Mock
    private ActualTransactionRepository actualTransactionRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private UserTimeService userTimeService;

    @InjectMocks
    private SplitService splitService;

    @Test
    void createExpense_equalSplit_computesCanonicalShares() {
        PersonEntity self = person("Me", false, false);
        PersonEntity alice = person("Alice", false, false);
        PersonEntity bob = person("Bob", false, false);
        when(personRepository.findByUserIdAndId(USER_ID, self.getId())).thenReturn(Optional.of(self));
        when(personRepository.findByUserIdAndId(USER_ID, alice.getId())).thenReturn(Optional.of(alice));
        when(personRepository.findByUserIdAndId(USER_ID, bob.getId())).thenReturn(Optional.of(bob));
        when(userRepository.getReferenceById(USER_ID)).thenReturn(new com.soham.expensetracker.entity.UserEntity());
        when(splitExpenseRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(splitParticipantRepository.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var request = new SplitExpenseRequest(null, self.getId(), "Lunch",
                new BigDecimal("100.00"), SplitMethod.EQUAL, LocalDate.of(2026, 8, 15),
                List.of(
                        new SplitExpenseRequest.ParticipantInput(self.getId(), new BigDecimal("100.00"), null),
                        new SplitExpenseRequest.ParticipantInput(alice.getId(), null, null),
                        new SplitExpenseRequest.ParticipantInput(bob.getId(), null, null)));

        var response = splitService.createExpense(USER_ID, request);

        assertThat(sumShares(response)).isEqualByComparingTo("100.00");
        assertThat(response.participants().get(0).shareAmount()).isEqualByComparingTo("33.34");
        assertThat(response.participants().get(0).paidAmount()).isEqualByComparingTo("100.00");
        assertThat(response.participants().get(1).shareAmount()).isEqualByComparingTo("33.33");
    }

    @Test
    void createExpense_duplicateParticipant_rejected() {
        PersonEntity self = person("Me", false, false);
        when(personRepository.findByUserIdAndId(USER_ID, self.getId())).thenReturn(Optional.of(self));
        when(userRepository.getReferenceById(USER_ID)).thenReturn(new com.soham.expensetracker.entity.UserEntity());

        var request = new SplitExpenseRequest(null, self.getId(), null,
                new BigDecimal("100"), SplitMethod.EQUAL, LocalDate.of(2026, 8, 15),
                List.of(
                        new SplitExpenseRequest.ParticipantInput(self.getId(), null, null),
                        new SplitExpenseRequest.ParticipantInput(self.getId(), null, null)));

        assertThatThrownBy(() -> splitService.createExpense(USER_ID, request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("only once");
    }

    @Test
    void deletePerson_selfRecord_blocked() {
        PersonEntity self = person("Me", true, false);
        when(personRepository.findByUserIdAndId(USER_ID, self.getId())).thenReturn(Optional.of(self));

        assertThatThrownBy(() -> splitService.deletePerson(USER_ID, self.getId()))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("cannot be deleted");
    }

    @Test
    void balances_settlementOverpay_flipsThePair_asStated() {
        PersonEntity self = person("Me", true, false);
        PersonEntity alice = person("Alice", false, false);
        UUID expenseId = UUID.randomUUID();

        var selfNet = participantProjection(expenseId, self.getId(), "66.66", "0.00");
        var aliceNet = participantProjection(expenseId, alice.getId(), "33.34", "100.00");
        var settlement = settlementProjection(self.getId(), alice.getId(), "90.00");

        when(userTimeService.todayFor(USER_ID)).thenReturn(TODAY);
        when(personRepository.findByUserIdAndSelfTrue(USER_ID)).thenReturn(Optional.of(self));
        when(splitParticipantRepository.findNetsNeedingPairingUpTo(USER_ID, TODAY))
                .thenReturn(List.of(selfNet, aliceNet));
        when(settlementRepository.sumByPairForUserUpTo(USER_ID, TODAY))
                .thenReturn(List.of(settlement));
        when(personRepository.findByUserIdOrderByNameAsc(USER_ID)).thenReturn(List.of(self, alice));

        BalancesResponse balances = splitService.balances(USER_ID);

        // Expense: I owe Alice 66.66. Settlement of 90.00 is recorded as
        // stated and overpays, flipping the pair: Alice now owes me 23.34.
        BigDecimal expectedNet = new BigDecimal("90.00").subtract(new BigDecimal("66.66"));

        assertThat(balances.youOwe()).isEqualByComparingTo("0");
        assertThat(balances.owedToYou()).isEqualByComparingTo(expectedNet);
        assertThat(balances.netBalance()).isEqualByComparingTo(expectedNet);
        assertThat(balances.people().get(0).amount()).isEqualByComparingTo(expectedNet.negate());
        assertThat(balances.pairs()).anySatisfy(pair -> {
            assertThat(pair.fromPersonId()).isEqualTo(alice.getId());
            assertThat(pair.toPersonId()).isEqualTo(self.getId());
            assertThat(pair.amount()).isEqualByComparingTo(expectedNet);
        });
    }

    @Test
    void createExpense_blankOrPartialPaidAmounts_rejected_M1() {
        PersonEntity self = person("Me", true, false);
        PersonEntity alice = person("Alice", false, false);
        PersonEntity bob = person("Bob", false, false);
        when(personRepository.findByUserIdAndId(USER_ID, self.getId())).thenReturn(Optional.of(self));
        when(personRepository.findByUserIdAndId(USER_ID, alice.getId())).thenReturn(Optional.of(alice));
        when(personRepository.findByUserIdAndId(USER_ID, bob.getId())).thenReturn(Optional.of(bob));
        when(userRepository.getReferenceById(USER_ID)).thenReturn(new com.soham.expensetracker.entity.UserEntity());

        var blankPaid = new SplitExpenseRequest(null, self.getId(), "Dinner",
                new BigDecimal("900.00"), SplitMethod.EQUAL, LocalDate.of(2026, 8, 15),
                List.of(
                        new SplitExpenseRequest.ParticipantInput(self.getId(), null, null),
                        new SplitExpenseRequest.ParticipantInput(alice.getId(), null, null),
                        new SplitExpenseRequest.ParticipantInput(bob.getId(), null, null)));

        assertThatThrownBy(() -> splitService.createExpense(USER_ID, blankPaid))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Sum of paid amounts");

        var partialPaid = new SplitExpenseRequest(null, self.getId(), "Dinner",
                new BigDecimal("900.00"), SplitMethod.EQUAL, LocalDate.of(2026, 8, 15),
                List.of(
                        new SplitExpenseRequest.ParticipantInput(self.getId(), new BigDecimal("500.00"), null),
                        new SplitExpenseRequest.ParticipantInput(alice.getId(), BigDecimal.ZERO, null),
                        new SplitExpenseRequest.ParticipantInput(bob.getId(), BigDecimal.ZERO, null)));

        assertThatThrownBy(() -> splitService.createExpense(USER_ID, partialPaid))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Sum of paid amounts");
    }

    @Test
    void updateExpense_keepsExistingArchivedParticipant_blocksNewArchivedParticipant_M6() {
        PersonEntity self = person("Me", true, false);
        PersonEntity bob = person("Bob", false, true);
        PersonEntity carol = person("Carol", false, true);
        SplitExpenseEntity expense = new SplitExpenseEntity();
        expense.setId(UUID.randomUUID());
        expense.setVersion(0L);
        SplitParticipantEntity existingSelf = new SplitParticipantEntity();
        existingSelf.setPerson(self);
        SplitParticipantEntity existingBob = new SplitParticipantEntity();
        existingBob.setPerson(bob);

        when(splitExpenseRepository.findByUserIdAndId(USER_ID, expense.getId())).thenReturn(Optional.of(expense));
        when(splitParticipantRepository.findBySplitExpenseIdOrderByCreatedAtAscIdAsc(expense.getId()))
                .thenReturn(List.of(existingSelf, existingBob));
        when(personRepository.findByUserIdAndId(USER_ID, self.getId())).thenReturn(Optional.of(self));
        when(personRepository.findByUserIdAndId(USER_ID, bob.getId())).thenReturn(Optional.of(bob));
        when(splitParticipantRepository.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var validEdit = new SplitExpenseRequest(null, self.getId(), "Updated typo",
                new BigDecimal("100.00"), SplitMethod.EQUAL, LocalDate.of(2026, 8, 15),
                List.of(
                        new SplitExpenseRequest.ParticipantInput(self.getId(), new BigDecimal("100.00"), null),
                        new SplitExpenseRequest.ParticipantInput(bob.getId(), BigDecimal.ZERO, null)),
                0L);

        SplitExpenseResponse response = splitService.updateExpense(USER_ID, expense.getId(), validEdit);
        assertThat(response.participants()).hasSize(2);
        assertThat(response.participants().get(1).shareAmount()).isEqualByComparingTo("50.00");

        when(personRepository.findByUserIdAndId(USER_ID, carol.getId())).thenReturn(Optional.of(carol));
        var addingNewArchived = new SplitExpenseRequest(null, self.getId(), "Bad add",
                new BigDecimal("100.00"), SplitMethod.EQUAL, LocalDate.of(2026, 8, 15),
                List.of(
                        new SplitExpenseRequest.ParticipantInput(self.getId(), new BigDecimal("100.00"), null),
                        new SplitExpenseRequest.ParticipantInput(carol.getId(), BigDecimal.ZERO, null)),
                0L);

        assertThatThrownBy(() -> splitService.updateExpense(USER_ID, expense.getId(), addingNewArchived))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("archived");
    }

    @Test
    void updateAndDeleteSettlement_editsAmount_checksVersion_andDeletes_M5() {
        PersonEntity self = person("Me", true, false);
        PersonEntity alice = person("Alice", false, false);
        SettlementEntity settlement = new SettlementEntity();
        settlement.setId(UUID.randomUUID());
        settlement.setFromPerson(self);
        settlement.setToPerson(alice);
        settlement.setAmount(new BigDecimal("5000.00"));
        settlement.setSettlementDate(LocalDate.of(2026, 8, 10));
        settlement.setVersion(1L);

        when(settlementRepository.findByUserIdAndId(USER_ID, settlement.getId()))
                .thenReturn(Optional.of(settlement));
        when(personRepository.findByUserIdAndId(USER_ID, self.getId())).thenReturn(Optional.of(self));
        when(personRepository.findByUserIdAndId(USER_ID, alice.getId())).thenReturn(Optional.of(alice));

        var fixTypo = new SettlementRequest(self.getId(), alice.getId(), new BigDecimal("500.00"),
                LocalDate.of(2026, 8, 10), "Fixed typo", null, 1L);
        SettlementResponse updated = splitService.updateSettlement(USER_ID, settlement.getId(), fixTypo);
        assertThat(updated.amount()).isEqualByComparingTo("500.00");
        assertThat(updated.note()).isEqualTo("Fixed typo");

        var stale = new SettlementRequest(self.getId(), alice.getId(), new BigDecimal("600.00"),
                LocalDate.of(2026, 8, 10), null, null, 0L);
        assertThatThrownBy(() -> splitService.updateSettlement(USER_ID, settlement.getId(), stale))
                .isInstanceOf(ConflictException.class);

        splitService.deleteSettlement(USER_ID, settlement.getId());
        org.mockito.Mockito.verify(settlementRepository).delete(settlement);
    }

    @Test
    void createSettlement_rejectsMoreThanTwoDecimalPlaces_M8() {
        var req = new SettlementRequest(UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("0.001"), LocalDate.of(2026, 8, 10), null, null);
        assertThatThrownBy(() -> splitService.createSettlement(USER_ID, req))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("decimal places");
    }

    private PersonEntity person(String name, boolean self, boolean archived) {
        PersonEntity entity = new PersonEntity();
        entity.setId(UUID.randomUUID());
        entity.setName(name);
        entity.setSelf(self);
        entity.setArchived(archived);
        return entity;
    }

    private SplitParticipantRepository.ParticipantNetProjection participantProjection(
            UUID expenseId, UUID personId, String share, String paid) {
        var proj = mock(SplitParticipantRepository.ParticipantNetProjection.class);
        when(proj.getExpenseId()).thenReturn(expenseId);
        when(proj.getPersonId()).thenReturn(personId);
        when(proj.getNet()).thenReturn(new BigDecimal(paid).subtract(new BigDecimal(share)));
        return proj;
    }

    private SettlementRepository.PairTotalProjection settlementProjection(
            UUID fromId, UUID toId, String amount) {
        var proj = mock(SettlementRepository.PairTotalProjection.class);
        when(proj.getFromPersonId()).thenReturn(fromId);
        when(proj.getToPersonId()).thenReturn(toId);
        when(proj.getTotalAmount()).thenReturn(new BigDecimal(amount));
        return proj;
    }

    private BigDecimal sumShares(SplitExpenseResponse response) {
        return response.participants().stream()
                .map(SplitExpenseResponse.ParticipantResponse::shareAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
