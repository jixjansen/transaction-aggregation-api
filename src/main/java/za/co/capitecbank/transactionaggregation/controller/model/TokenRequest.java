package za.co.capitecbank.transactionaggregation.controller.model;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class TokenRequest {
    @NotBlank
    private String username;

    @NotBlank
    private String password;
}
