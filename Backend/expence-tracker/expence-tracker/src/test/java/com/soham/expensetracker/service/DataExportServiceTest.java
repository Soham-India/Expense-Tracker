package com.soham.expensetracker.service;

import com.soham.expensetracker.entity.AccountEntity;
import com.soham.expensetracker.entity.AccountType;
import com.soham.expensetracker.entity.CategoryEntity;
import com.soham.expensetracker.entity.CategoryScope;
import com.soham.expensetracker.entity.PersonEntity;
import com.soham.expensetracker.entity.SplitGroupEntity;
import com.soham.expensetracker.entity.SplitGroupStatus;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DataExportServiceTest {

    private static final UUID USER_ID = UUID.randomUUID();

    @Mock private UserRepository userRepository;
    @Mock private CategoryRepository categoryRepository;
    @Mock private SubcategoryRepository subcategoryRepository;
    @Mock private AccountRepository accountRepository;
    @Mock private IdealMonthRepository idealMonthRepository;
    @Mock private IdealTransactionRepository idealTransactionRepository;
    @Mock private ActualTransactionRepository actualTransactionRepository;
    @Mock private PersonRepository personRepository;
    @Mock private SplitGroupRepository splitGroupRepository;
    @Mock private GroupMemberRepository groupMemberRepository;
    @Mock private SplitExpenseRepository splitExpenseRepository;
    @Mock private SplitParticipantRepository splitParticipantRepository;
    @Mock private SettlementRepository settlementRepository;
    @Mock private RecurringEntryRepository recurringEntryRepository;

    @InjectMocks
    private DataExportService exportService;

    @Test
    void exportCsv_neutralizesFormulaInjection_andMatchesHeaderColumnCount() {
        when(userRepository.existsById(USER_ID)).thenReturn(true);

        CategoryEntity cat = new CategoryEntity();
        cat.setId(UUID.randomUUID());
        cat.setName("Food");
        cat.setScope(CategoryScope.BOTH);
        when(categoryRepository.findByUserIdOrderBySortOrderAscNameAsc(USER_ID)).thenReturn(List.of(cat));

        AccountEntity account = new AccountEntity();
        account.setId(UUID.randomUUID());
        account.setName("=CMD('calc')");
        account.setAccountType(AccountType.BANK);
        account.setStartingBalance(new BigDecimal("1250.50"));
        when(accountRepository.findByUserIdOrderByNameAsc(USER_ID)).thenReturn(List.of(account));

        PersonEntity person = new PersonEntity();
        person.setId(UUID.randomUUID());
        person.setName("Me");
        person.setSelf(true);
        when(personRepository.findByUserIdOrderByNameAsc(USER_ID)).thenReturn(List.of(person));

        SplitGroupEntity group = new SplitGroupEntity();
        group.setId(UUID.randomUUID());
        group.setName("Trip");
        group.setStatus(SplitGroupStatus.ACTIVE);
        when(splitGroupRepository.findByUserIdOrderByCreatedAtDesc(USER_ID)).thenReturn(List.of(group));

        String csv = exportService.exportCsv(USER_ID);
        assertThat(csv).startsWith("\uFEFF");
        String[] lines = csv.substring(1).split("\r\n");
        assertThat(lines).hasSize(5);
        int headerCols = lines[0].split(",", -1).length;
        assertThat(headerCols).isEqualTo(14);
        for (String line : lines) {
            assertThat(line.split(",", -1)).hasSize(headerCols);
        }
        assertThat(lines[2]).contains(",'=CMD('calc'),");
        assertThat(lines[2]).contains(",1250.50,");
    }
}
