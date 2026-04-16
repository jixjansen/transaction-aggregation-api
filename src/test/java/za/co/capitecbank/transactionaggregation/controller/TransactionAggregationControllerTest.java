package za.co.capitecbank.transactionaggregation.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import za.co.capitecbank.transactionaggregation.config.TestSecurityConfig;
import za.co.capitecbank.transactionaggregation.controller.model.CustomerSummaryResponse;
import za.co.capitecbank.transactionaggregation.exception.CustomerNotFoundException;
import za.co.capitecbank.transactionaggregation.service.AggregationService;

@WebMvcTest(TransactionAggregationController.class)
@Import(TestSecurityConfig.class)
@ActiveProfiles("test")
class TransactionAggregationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AggregationService aggregationService;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void getCustomerSummary_returnsOkWithSummary() throws Exception {
        UUID customerId = UUID.randomUUID();
        CustomerSummaryResponse response = CustomerSummaryResponse.builder()
                .customerId(customerId)
                .totalAccounts(2)
                .totalBalance(new BigDecimal("15000.00"))
                .currency("ZAR")
                .accounts(List.of())
                .build();

        when(aggregationService.getCustomerSummary(customerId)).thenReturn(response);

        mockMvc.perform(get("/api/v1/customers/{customerId}/summary", customerId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerId").value(customerId.toString()))
                .andExpect(jsonPath("$.totalAccounts").value(2))
                .andExpect(jsonPath("$.currency").value("ZAR"));
    }

    @Test
    void getCustomerSummary_whenCustomerNotFound_returns404() throws Exception {
        UUID customerId = UUID.randomUUID();
        when(aggregationService.getCustomerSummary(customerId))
                .thenThrow(new CustomerNotFoundException(customerId));

        mockMvc.perform(get("/api/v1/customers/{customerId}/summary", customerId))
                .andExpect(status().isNotFound());
    }

    @Test
    void getCustomerSummary_withInvalidUUID_returns400() throws Exception {
        mockMvc.perform(get("/api/v1/customers/not-a-uuid/summary"))
                .andExpect(status().isBadRequest());
    }
}
