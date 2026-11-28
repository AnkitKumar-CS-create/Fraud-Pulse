package com.fraudengine.api;

import com.fraudengine.domain.model.Decision;
import com.fraudengine.infrastructure.persistence.AuditLogEntity;
import com.fraudengine.infrastructure.persistence.AuditLogJpaRepository;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class TransactionSearchController {

    private static final int MAX_PAGE = 10_000;

    private final AuditLogJpaRepository repository;

    public TransactionSearchController(AuditLogJpaRepository repository) {
        this.repository = repository;
    }

    @GetMapping("/api/v1/transactions")
    public SearchResult search(
            @RequestParam(required = false) String transactionId,
            @RequestParam(required = false) String accountId,
            @RequestParam(required = false) String merchantId,
            @RequestParam(required = false) Decision decision,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant before,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        if (page < 0 || page > MAX_PAGE || size < 1 || size > 100
                || (from != null && before != null && !from.isBefore(before))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid page, size or time range");
        }

        var result = repository.findAll((root, query, builder) -> {
            List<Predicate> filters = new ArrayList<>();
            if (transactionId != null) filters.add(builder.equal(root.get("transactionId"), transactionId));
            if (accountId != null) filters.add(builder.equal(root.get("accountId"), accountId));
            if (merchantId != null) filters.add(builder.equal(root.get("merchantId"), merchantId));
            if (decision != null) filters.add(builder.equal(root.get("decision"), decision));
            if (from != null) filters.add(builder.greaterThanOrEqualTo(root.get("createdAt"), from));
            if (before != null) filters.add(builder.lessThan(root.get("createdAt"), before));
            return builder.and(filters.toArray(Predicate[]::new));
        }, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id")));

        return new SearchResult(result.map(this::summary).getContent(), page, page < MAX_PAGE && result.hasNext());
    }

    private TransactionSummary summary(AuditLogEntity row) {
        return new TransactionSummary(row.getTransactionId(), row.getAccountId(), row.getMerchantId(),
                row.getAmount(), row.getCurrency(), row.getRiskScore(), row.getDecision(),
                row.getReasons(), row.getCreatedAt());
    }

    public record SearchResult(List<TransactionSummary> items, int page, boolean hasNext) {
    }

    public record TransactionSummary(String transactionId, String accountId, String merchantId,
                                     java.math.BigDecimal amount, String currency, Integer riskScore,
                                     Decision decision, List<String> reasons, Instant decidedAt) {
    }
}
