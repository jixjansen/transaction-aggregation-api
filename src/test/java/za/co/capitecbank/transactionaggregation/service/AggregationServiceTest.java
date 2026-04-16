package za.co.capitecbank.transactionaggregation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.capitecbank.transactionaggregation.controller.model.CustomerSummaryResponse;
import za.co.capitecbank.transactionaggregation.domain.Account;
import za.co.capitecbank.transactionaggregation.domain.Transaction;
import za.co.capitecbank.transactionaggregation.exception.CustomerNotFoundException;
import za.co.capitecbank.transactionaggregation.repository.AccountRepository;
import za.co.capitecbank.transactionaggregation.repository.TransactionRepository;

@ExtendWith(MockitoExtension.class)
class AggregationServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @InjectMocks
    private AggregationService aggregationService;

    private UUID customerId;
    private UUID accountId;
    private Account account;
    private Transaction debitTx;
    private Transaction creditTx;

    @BeforeEach
    void setUp() {
        customerId = UUID.randomUUID();
        accountId = UUID.randomUUID();

        account = new Account();
        account.setId(accountId);
        account.setCustomerId(customerId);
        account.setAccountNumber("ACC00000001");
        account.setAccountType(Account.AccountType.CHEQUE);
        account.setBalance(new BigDecimal("5000.00"));
        account.setCurrency("ZAR");
        account.setStatus(Account.AccountStatus.ACTIVE);
        account.setCreatedAt(LocalDateTime.now());

        debitTx = new Transaction();
        debitTx.setId(UUID.randomUUID());
        debitTx.setAccountId(accountId);
        debitTx.setReference("TXN-0000000001");
        debitTx.setAmount(new BigDecimal("200.00"));
        debitTx.setType(Transaction.TransactionType.DEBIT);
        debitTx.setDescription("Grocery store purchase");
        debitTx.setTransactionDate(LocalDateTime.now().minusDays(1));
        debitTx.setStatus(Transaction.TransactionStatus.COMPLETED);

        creditTx = new Transaction();
        creditTx.setId(UUID.randomUUID());
        creditTx.setAccountId(accountId);
        creditTx.setReference("TXN-0000000002");
        creditTx.setAmount(new BigDecimal("10000.00"));
        creditTx.setType(Transaction.TransactionType.CREDIT);
        creditTx.setDescription("Salary deposit");
        creditTx.setTransactionDate(LocalDateTime.now().minusDays(2));
        creditTx.setStatus(Transaction.TransactionStatus.COMPLETED);
    }

    @Test
    void getCustomerSummary_withOneAccountAndTwoTransactions_returnsAggregatedSummary() {
        when(accountRepository.findByCustomerId(customerId)).thenReturn(List.of(account));
        when(transactionRepository.findByAccountIdIn(List.of(accountId)))
                .thenReturn(List.of(debitTx, creditTx));

        CustomerSummaryResponse result = aggregationService.getCustomerSummary(customerId);

        assertThat(result.getCustomerId()).isEqualTo(customerId);
        assertThat(result.getTotalAccounts()).isEqualTo(1);
        assertThat(result.getTotalBalance()).isEqualByComparingTo(new BigDecimal("5000.00"));
        assertThat(result.getCurrency()).isEqualTo("ZAR");
        assertThat(result.getAccounts()).hasSize(1);

        var accountSummary = result.getAccounts().getFirst();
        assertThat(accountSummary.getTransactionCount()).isEqualTo(2);
        assertThat(accountSummary.getTotalDebits()).isEqualByComparingTo(new BigDecimal("200.00"));
        assertThat(accountSummary.getTotalCredits()).isEqualByComparingTo(new BigDecimal("10000.00"));
    }

    @Test
    void getCustomerSummary_withNoAccounts_throwsCustomerNotFoundException() {
        when(accountRepository.findByCustomerId(customerId)).thenReturn(List.of());

        assertThatThrownBy(() -> aggregationService.getCustomerSummary(customerId))
                .isInstanceOf(CustomerNotFoundException.class)
                .hasMessageContaining(customerId.toString());
    }

    @Test
    void getCustomerSummary_withAccountButNoTransactions_returnsZeroTotals() {
        when(accountRepository.findByCustomerId(customerId)).thenReturn(List.of(account));
        when(transactionRepository.findByAccountIdIn(List.of(accountId))).thenReturn(List.of());

        CustomerSummaryResponse result = aggregationService.getCustomerSummary(customerId);

        var accountSummary = result.getAccounts().getFirst();
        assertThat(accountSummary.getTransactionCount()).isEqualTo(0);
        assertThat(accountSummary.getTotalDebits()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(accountSummary.getTotalCredits()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void getCustomerSummary_withMultipleAccounts_sumsTotalBalanceAcrossAll() {
        Account account2 = new Account();
        account2.setId(UUID.randomUUID());
        account2.setCustomerId(customerId);
        account2.setAccountNumber("ACC00000002");
        account2.setAccountType(Account.AccountType.SAVINGS);
        account2.setBalance(new BigDecimal("3000.00"));
        account2.setCurrency("ZAR");
        account2.setStatus(Account.AccountStatus.ACTIVE);
        account2.setCreatedAt(LocalDateTime.now());

        when(accountRepository.findByCustomerId(customerId)).thenReturn(List.of(account, account2));
        when(transactionRepository.findByAccountIdIn(List.of(accountId, account2.getId())))
                .thenReturn(List.of());

        CustomerSummaryResponse result = aggregationService.getCustomerSummary(customerId);

        assertThat(result.getTotalAccounts()).isEqualTo(2);
        assertThat(result.getTotalBalance()).isEqualByComparingTo(new BigDecimal("8000.00"));
    }
}
