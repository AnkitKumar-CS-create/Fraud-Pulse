package com.fraudengine.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.OffsetDateTime;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/admin/cases")
public class CaseController {

    private final JdbcClient jdbc;

    public CaseController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/{transactionId}")
    public CaseStatus get(@PathVariable String transactionId) {
        return jdbc.sql("""
                SELECT a.transaction_id, r.disposition, r.analyst_note, r.resolved_at
                FROM audit_log a LEFT JOIN case_resolutions r USING (transaction_id)
                WHERE a.transaction_id = :id AND a.decision = 'REVIEW'
                """)
                .param("id", transactionId)
                .query((row, index) -> {
                    String disposition = row.getString("disposition");
                    OffsetDateTime resolvedAt = row.getObject("resolved_at", OffsetDateTime.class);
                    return new CaseStatus(transactionId, disposition == null ? "OPEN" : "RESOLVED",
                            disposition, row.getString("analyst_note"),
                            resolvedAt == null ? null : resolvedAt.toInstant());
                })
                .optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Review case not found"));
    }

    @PostMapping("/{transactionId}/resolution")
    public CaseStatus resolve(@PathVariable String transactionId, @Valid @RequestBody Resolution resolution) {
        int inserted = jdbc.sql("""
                INSERT INTO case_resolutions (transaction_id, disposition, analyst_note)
                SELECT transaction_id, :disposition, :note
                FROM audit_log WHERE transaction_id = :id AND decision = 'REVIEW'
                ON CONFLICT (transaction_id) DO NOTHING
                """)
                .param("id", transactionId)
                .param("disposition", resolution.disposition().name())
                .param("note", resolution.note().strip())
                .update();
        CaseStatus result = get(transactionId);
        if (inserted == 0 && (!resolution.disposition().name().equals(result.disposition())
                || !resolution.note().strip().equals(result.note()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Case already resolved");
        }
        return result;
    }

    public enum Disposition { APPROVED, BLOCKED }

    public record Resolution(@NotNull Disposition disposition, @NotBlank @Size(max = 500) String note) {
    }

    public record CaseStatus(String transactionId, String status, String disposition, String note,
                             Instant resolvedAt) {
    }
}
