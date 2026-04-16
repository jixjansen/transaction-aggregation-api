package za.co.capitecbank.transactionaggregation.controller.model;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class TokenResponse {
    private String token;
    private long expiresIn;
}
