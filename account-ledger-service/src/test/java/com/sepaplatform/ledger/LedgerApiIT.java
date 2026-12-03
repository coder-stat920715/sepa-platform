package com.sepaplatform.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sepaplatform.ledger.web.LedgerDtos.AccountResponse;
import com.sepaplatform.ledger.web.LedgerDtos.TransferResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@Disabled
class LedgerApiIT extends AbstractPostgresIT {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper objectMapper;

    // ---------- accounts ----------

    @Test
    void createAccountReturns201WithLocationAndZeroBalance() throws Exception {
        String iban = TestIbans.next();

        mvc.perform(post("/api/v1/accounts").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("iban", iban, "ownerName", "Alice"))))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/accounts/" + iban))
                .andExpect(jsonPath("$.iban").value(iban))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.currency").value("EUR"));

        assertThat(account(iban).balance()).isEqualByComparingTo("0.00");
    }

    @Test
    void createDuplicateAccountReturns409Problem() throws Exception {
        String iban = TestIbans.next();
        createAccount(iban);

        mvc.perform(post("/api/v1/accounts").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("iban", iban, "ownerName", "Alice"))))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("duplicate-account"));
    }

    @Test
    void createAccountWithInvalidIbanReturns400WithFieldErrors() throws Exception {
        mvc.perform(post("/api/v1/accounts").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("iban", "NL00INVALID", "ownerName", "Alice"))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("validation-failed"))
                .andExpect(jsonPath("$.errors[0].field").value("iban"));
    }

    @Test
    void getUnknownAccountReturns404AndEchoesCorrelationId() throws Exception {
        mvc.perform(get("/api/v1/accounts/" + TestIbans.next()).header("X-Correlation-ID", "test-corr-123"))
                .andExpect(status().isNotFound())
                .andExpect(header().string("X-Correlation-ID", "test-corr-123"))
                .andExpect(jsonPath("$.code").value("account-not-found"))
                .andExpect(jsonPath("$.correlationId").value("test-corr-123"));
    }

    @Test
    void malformedIbanInPathReturns400() throws Exception {
        mvc.perform(get("/api/v1/accounts/NOTANIBAN"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid-request"));
    }

    @Test
    void correlationIdIsGeneratedWhenAbsent() throws Exception {
        mvc.perform(get("/api/v1/accounts/" + TestIbans.next()))
                .andExpect(header().exists("X-Correlation-ID"));
    }

    @Test
    void depositIncreasesBalanceAndAppearsInStatement() throws Exception {
        String iban = TestIbans.next();
        createAccount(iban);

        deposit(iban, "250.50").andExpect(status().isOk());

        assertThat(account(iban).balance()).isEqualByComparingTo("250.50");
        mvc.perform(get("/api/v1/accounts/" + iban + "/entries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].entryType").value("DEPOSIT"));
    }

    @Test
    void depositWithMoreThanTwoDecimalsIsRejected() throws Exception {
        String iban = TestIbans.next();
        createAccount(iban);

        deposit(iban, "1.001")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation-failed"));
    }

    @Test
    void blockedAccountRejectsDeposits() throws Exception {
        String iban = TestIbans.next();
        createAccount(iban);

        mvc.perform(patch("/api/v1/accounts/" + iban + "/status").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "BLOCKED"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"));

        deposit(iban, "10.00")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("account-not-active"));
    }

    // ---------- transfers ----------

    @Test
    void transferSettlesAndReplayIsIdempotent() throws Exception {
        String debtor = fundedAccount("100.00");
        String creditor = fundedAccount("0.00");
        UUID paymentId = UUID.randomUUID();

        transfer(paymentId, debtor, creditor, "40.00")
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/transfers/" + paymentId))
                .andExpect(jsonPath("$.status").value("SETTLED"));

        transfer(paymentId, debtor, creditor, "40.00").andExpect(status().isOk());

        assertThat(account(debtor).balance()).isEqualByComparingTo("60.00");
        assertThat(account(creditor).balance()).isEqualByComparingTo("40.00");
    }

    @Test
    void transferWithInsufficientFundsReturns422AndLeavesBalancesUntouched() throws Exception {
        String debtor = fundedAccount("10.00");
        String creditor = fundedAccount("0.00");

        transfer(UUID.randomUUID(), debtor, creditor, "10.01")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("insufficient-funds"));

        assertThat(account(debtor).balance()).isEqualByComparingTo("10.00");
        assertThat(account(creditor).balance()).isEqualByComparingTo("0.00");
    }

    @Test
    void reusingPaymentIdWithDifferentAmountReturns409() throws Exception {
        String debtor = fundedAccount("100.00");
        String creditor = fundedAccount("0.00");
        UUID paymentId = UUID.randomUUID();

        transfer(paymentId, debtor, creditor, "10.00").andExpect(status().isCreated());
        transfer(paymentId, debtor, creditor, "11.00")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("idempotency-conflict"));
    }

    @Test
    void transferToUnknownAccountReturns404() throws Exception {
        String debtor = fundedAccount("10.00");

        transfer(UUID.randomUUID(), debtor, TestIbans.next(), "1.00")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("account-not-found"));
    }

    @Test
    void reversalRestoresBalancesAndIsIdempotent() throws Exception {
        String debtor = fundedAccount("100.00");
        String creditor = fundedAccount("0.00");
        UUID paymentId = UUID.randomUUID();
        transfer(paymentId, debtor, creditor, "25.00").andExpect(status().isCreated());

        mvc.perform(post("/api/v1/transfers/" + paymentId + "/reversal"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVERSED"));
        mvc.perform(post("/api/v1/transfers/" + paymentId + "/reversal")).andExpect(status().isOk());

        assertThat(account(debtor).balance()).isEqualByComparingTo("100.00");
        assertThat(account(creditor).balance()).isEqualByComparingTo("0.00");

        TransferResponse stored = objectMapper.readValue(
                mvc.perform(get("/api/v1/transfers/" + paymentId)).andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString(), TransferResponse.class);
        assertThat(stored.reversedAt()).isNotNull();
    }

    @Test
    void getUnknownTransferReturns404() throws Exception {
        mvc.perform(get("/api/v1/transfers/" + UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("transfer-not-found"));
    }

    @Test
    void nonUuidPaymentIdReturns400() throws Exception {
        mvc.perform(get("/api/v1/transfers/not-a-uuid")).andExpect(status().isBadRequest());
    }

    // ---------- helpers ----------

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private void createAccount(String iban) throws Exception {
        mvc.perform(post("/api/v1/accounts").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("iban", iban, "ownerName", "Test Owner"))))
                .andExpect(status().isCreated());
    }

    private String fundedAccount(String balance) throws Exception {
        String iban = TestIbans.next();
        createAccount(iban);
        if (new BigDecimal(balance).signum() > 0) {
            deposit(iban, balance).andExpect(status().isOk());
        }
        return iban;
    }

    private ResultActions deposit(String iban, String amount) throws Exception {
        return mvc.perform(post("/api/v1/accounts/" + iban + "/deposits").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("amount", new BigDecimal(amount), "reference", "test"))));
    }

    private ResultActions transfer(UUID paymentId, String debtor, String creditor, String amount) throws Exception {
        return mvc.perform(post("/api/v1/transfers").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("paymentId", paymentId, "debtorIban", debtor, "creditorIban", creditor,
                        "amount", new BigDecimal(amount), "reference", "invoice"))));
    }

    private AccountResponse account(String iban) throws Exception {
        return objectMapper.readValue(
                mvc.perform(get("/api/v1/accounts/" + iban)).andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString(), AccountResponse.class);
    }
}
