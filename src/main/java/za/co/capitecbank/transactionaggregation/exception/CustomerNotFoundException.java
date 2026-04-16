package za.co.capitecbank.transactionaggregation.exception;

import java.util.UUID;

public class CustomerNotFoundException extends RuntimeException {
    public CustomerNotFoundException(UUID customerId) {
        super("No accounts found for customer: " + customerId);
    }
}
