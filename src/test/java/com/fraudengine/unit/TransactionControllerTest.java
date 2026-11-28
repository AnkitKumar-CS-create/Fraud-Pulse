package com.fraudengine.unit;

import com.fraudengine.api.TransactionController;
import com.fraudengine.application.TransactionEvaluationService;
import com.fraudengine.application.TransactionIngestionService;
import com.fraudengine.domain.exception.TransactionNotFoundException;
import com.fraudengine.domain.model.Decision;
import com.fraudengine.domain.model.FraudDecision;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.kafka.KafkaException;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TransactionController.class)
class TransactionControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private TransactionIngestionService ingestionService;
    @MockBean
    private TransactionEvaluationService evaluationService;

    private static final String VALID_BODY = """
            {"transactionId":"tx-1","accountId":"acc_001","amount":100.00,"currency":"USD",
             "merchantId":"merch_999","merchantName":"Clean","location":"United States",
             "timestamp":"2026-05-30T12:00:00Z"}""";

    @Test
    void valid_transaction_is_accepted_with_202() throws Exception {
        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PROCESSING"))
                .andExpect(jsonPath("$.transactionId").value("tx-1"));
    }

    @Test
    void negative_amount_is_rejected_with_422() throws Exception {
        String body = VALID_BODY.replace("100.00", "-5");
        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors.amount").exists());
    }

    @Test
    void blank_merchant_is_rejected_with_422() throws Exception {
        String body = VALID_BODY.replace("\"merch_999\"", "\"\"");
        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void malformed_json_returns_400_problem_detail() throws Exception {
        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Malformed request"));
    }

    @Test
    void unsupported_media_type_returns_415() throws Exception {
        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.TEXT_PLAIN).content(VALID_BODY))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.status").value(415));
    }

    @Test
    void unsupported_method_preserves_the_allow_header() throws Exception {
        mockMvc.perform(put("/api/v1/transactions"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().exists("Allow"))
                .andExpect(jsonPath("$.status").value(405));
    }

    @Test
    void amount_exceeding_storage_precision_is_rejected() throws Exception {
        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY.replace("100.00", "100.001")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors.amount").exists());
    }

    @Test
    void broker_failure_suggests_retrying_with_the_same_id() throws Exception {
        doThrow(new KafkaException("Internal broker detail")).when(ingestionService).accept(any());
        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("Retry using the same transaction ID."));
    }

    @Test
    void existing_decision_is_returned_with_200() throws Exception {
        when(evaluationService.findDecision("tx-1")).thenReturn(
                new FraudDecision("tx-1", Decision.BLOCKED, 90, List.of("BLACKLISTED_MERCHANT"), Instant.now()));

        mockMvc.perform(get("/api/v1/transactions/tx-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decision").value("BLOCKED"))
                .andExpect(jsonPath("$.riskScore").value(90));
    }

    @Test
    void unknown_transaction_returns_404_problem_detail() throws Exception {
        when(evaluationService.findDecision(eq("missing")))
                .thenThrow(new TransactionNotFoundException("missing"));

        mockMvc.perform(get("/api/v1/transactions/missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Transaction not found"));
    }
}
