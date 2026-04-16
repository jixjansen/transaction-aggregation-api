package za.co.capitecbank.transactionaggregation.controller.model;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import lombok.Builder;
import lombok.Getter;
import za.co.capitecbank.transactionaggregation.domain.Account;
import za.co.capitecbank.transactionaggregation.domain.Transaction;

@Getter
@Builder
public class AccountSummary {
    private UUID accountId;
    private String accountNumber;
    private Account.AccountType accountType;
    private BigDecimal balance;
    private String currency;
    private Account.AccountStatus status;
    private int transactionCount;
    private BigDecimal totalDebits;
    private BigDecimal totalCredits;
    private List<TransactionSummary> recentTransactions;

    @Getter
    @Builder
    public static class TransactionSummary {
        private UUID transactionId;
        private String reference;
        private BigDecimal amount;
        private Transaction.TransactionType type;
        private String description;
        private String transactionDate;
        private Transaction.TransactionStatus status;
    }
}
