package za.co.capitecbank.transactionaggregation.service;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import za.co.capitecbank.transactionaggregation.controller.model.AccountSummary;
import za.co.capitecbank.transactionaggregation.controller.model.CustomerSummaryResponse;
import za.co.capitecbank.transactionaggregation.domain.Account;
import za.co.capitecbank.transactionaggregation.domain.Transaction;
import za.co.capitecbank.transactionaggregation.exception.CustomerNotFoundException;
import za.co.capitecbank.transactionaggregation.repository.AccountRepository;
import za.co.capitecbank.transactionaggregation.repository.TransactionRepository;

@Service
@RequiredArgsConstructor
public class AggregationService {

    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    private static final int RECENT_TRANSACTION_LIMIT = 10;

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;

    public CustomerSummaryResponse getCustomerSummary(UUID customerId) {
        List<Account> accounts = accountRepository.findByCustomerId(customerId);
        if (accounts.isEmpty()) {
            throw new CustomerNotFoundException(customerId);
        }

        List<UUID> accountIds = accounts.stream().map(Account::getId).toList();
        List<Transaction> allTransactions = transactionRepository.findByAccountIdIn(accountIds);

        Map<UUID, List<Transaction>> txByAccount =
                allTransactions.stream().collect(Collectors.groupingBy(Transaction::getAccountId));

        List<AccountSummary> accountSummaries = accounts.stream()
                .map(account -> buildAccountSummary(
                        account, txByAccount.getOrDefault(account.getId(), List.of())))
                .toList();

        BigDecimal totalBalance = accounts.stream()
                .map(Account::getBalance)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return CustomerSummaryResponse.builder()
                .customerId(customerId)
                .totalAccounts(accounts.size())
                .totalBalance(totalBalance)
                .currency("ZAR")
                .accounts(accountSummaries)
                .build();
    }

    public List<Account> getCustomerAccounts(UUID customerId) {
        List<Account> accounts = accountRepository.findByCustomerId(customerId);
        if (accounts.isEmpty()) {
            throw new CustomerNotFoundException(customerId);
        }
        return accounts;
    }

    public List<Transaction> getAccountTransactions(UUID accountId) {
        return transactionRepository.findByAccountIdIn(List.of(accountId));
    }

    private AccountSummary buildAccountSummary(Account account, List<Transaction> transactions) {
        BigDecimal totalDebits = transactions.stream()
                .filter(t -> t.getType() == Transaction.TransactionType.DEBIT)
                .map(Transaction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalCredits = transactions.stream()
                .filter(t -> t.getType() == Transaction.TransactionType.CREDIT)
                .map(Transaction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<AccountSummary.TransactionSummary> recent = transactions.stream()
                .sorted((a, b) -> b.getTransactionDate().compareTo(a.getTransactionDate()))
                .limit(RECENT_TRANSACTION_LIMIT)
                .map(this::toTransactionSummary)
                .toList();

        return AccountSummary.builder()
                .accountId(account.getId())
                .accountNumber(account.getAccountNumber())
                .accountType(account.getAccountType())
                .balance(account.getBalance())
                .currency(account.getCurrency())
                .status(account.getStatus())
                .transactionCount(transactions.size())
                .totalDebits(totalDebits)
                .totalCredits(totalCredits)
                .recentTransactions(recent)
                .build();
    }

    private AccountSummary.TransactionSummary toTransactionSummary(Transaction t) {
        return AccountSummary.TransactionSummary.builder()
                .transactionId(t.getId())
                .reference(t.getReference())
                .amount(t.getAmount())
                .type(t.getType())
                .description(t.getDescription())
                .transactionDate(t.getTransactionDate().format(DATE_FORMATTER))
                .status(t.getStatus())
                .build();
    }
}
