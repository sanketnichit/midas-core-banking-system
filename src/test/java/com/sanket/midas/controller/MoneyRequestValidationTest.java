package com.sanket.midas.controller;

import com.sanket.midas.exception.GlobalExceptionHandler;
import com.sanket.midas.service.AccountService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MoneyRequestValidationTest {

    @Test
    void rejectsFractionalMinorUnitsAndOversizedAmounts() throws Exception {
        AccountService service = mock(AccountService.class);
        try (LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean()) {
            validator.afterPropertiesSet();
            MockMvc mvc = MockMvcBuilders.standaloneSetup(new AccountController(service))
                    .setControllerAdvice(new GlobalExceptionHandler())
                    .setValidator(validator)
                    .build();

            for (String amount : new String[]{"1.001", "10000000000000000.00"}) {
                mvc.perform(post("/api/accounts/1/deposit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":" + amount + "}"))
                        .andExpect(status().isBadRequest());
                mvc.perform(post("/api/accounts/1/withdraw")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":" + amount + "}"))
                        .andExpect(status().isBadRequest());
                mvc.perform(post("/api/accounts/transfer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"senderAccountId\":1,\"recipientAccountId\":2,\"amount\":" + amount + "}"))
                        .andExpect(status().isBadRequest());
                mvc.perform(post("/api/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Test\",\"email\":\"test@example.com\",\"balance\":" + amount + "}"))
                        .andExpect(status().isBadRequest());
            }
        }
        verifyNoInteractions(service);
    }
}
