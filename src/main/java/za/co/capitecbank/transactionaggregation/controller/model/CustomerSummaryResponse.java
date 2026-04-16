package za.co.capitecbank.transactionaggregation.controller.model;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class CustomerSummaryResponse {
    private UUID customerId;
    private int totalAccounts;
    private BigDecimal totalBalance;
    private String currency;
    private List<AccountSummary> accounts;
}
