package za.co.capitecbank.transactionaggregation.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.capitecbank.transactionaggregation.controller.model.CustomerSummaryResponse;
import za.co.capitecbank.transactionaggregation.domain.Account;
import za.co.capitecbank.transactionaggregation.domain.Transaction;
import za.co.capitecbank.transactionaggregation.service.AggregationService;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Transaction Aggregation")
@SecurityRequirement(name = "bearerAuth")
public class TransactionAggregationController {

    private final AggregationService aggregationService;

    @GetMapping("/customers/{customerId}/summary")
    @Operation(summary = "Aggregated account and transaction summary for a customer")
    public ResponseEntity<CustomerSummaryResponse> getCustomerSummary(@PathVariable UUID customerId) {
        return ResponseEntity.ok(aggregationService.getCustomerSummary(customerId));
    }

    @GetMapping("/customers/{customerId}/accounts")
    @Operation(summary = "List all accounts for a customer")
    public ResponseEntity<List<Account>> getCustomerAccounts(@PathVariable UUID customerId) {
        return ResponseEntity.ok(aggregationService.getCustomerAccounts(customerId));
    }

    @GetMapping("/accounts/{accountId}/transactions")
    @Operation(summary = "List all transactions for an account")
    public ResponseEntity<List<Transaction>> getAccountTransactions(@PathVariable UUID accountId) {
        return ResponseEntity.ok(aggregationService.getAccountTransactions(accountId));
    }
}
