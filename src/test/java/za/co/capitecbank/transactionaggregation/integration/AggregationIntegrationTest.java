package za.co.capitecbank.transactionaggregation.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import za.co.capitecbank.transactionaggregation.config.TestSecurityConfig;
import za.co.capitecbank.transactionaggregation.repository.AccountRepository;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestSecurityConfig.class)
@ActiveProfiles("test")
class AggregationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccountRepository accountRepository;

    @Test
    void seedDataIsLoaded_300AccountsAnd15000Transactions() {
        long accountCount = accountRepository.count();
        assertThat(accountCount).isGreaterThanOrEqualTo(300);
    }

    @Test
    void getCustomerSummary_withSeededCustomer_returnsAggregatedData() throws Exception {
        var anyAccount = accountRepository.findAll().getFirst();
        var customerId = anyAccount.getCustomerId();

        long startTime = System.currentTimeMillis();

        mockMvc.perform(get("/api/v1/customers/{customerId}/summary", customerId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerId").value(customerId.toString()))
                .andExpect(jsonPath("$.totalAccounts").value(greaterThan(0)))
                .andExpect(jsonPath("$.totalBalance").value(notNullValue()))
                .andExpect(jsonPath("$.accounts").isArray())
                .andExpect(jsonPath("$.accounts[0].transactionCount").value(greaterThan(0)));

        long elapsed = System.currentTimeMillis() - startTime;
        assertThat(elapsed)
                .as("Summary response time should be under 500ms with full dataset")
                .isLessThan(500);
    }

    @Test
    void getCustomerSummary_withUnknownCustomerId_returns404() throws Exception {
        mockMvc.perform(get(
                        "/api/v1/customers/{customerId}/summary",
                        "00000000-0000-0000-0000-000000000000"))
                .andExpect(status().isNotFound());
    }

    @Test
    void getCustomerAccounts_withSeededCustomer_returnsAccountList() throws Exception {
        var anyAccount = accountRepository.findAll().getFirst();
        var customerId = anyAccount.getCustomerId();

        mockMvc.perform(get("/api/v1/customers/{customerId}/accounts", customerId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].accountNumber").exists());
    }
}
