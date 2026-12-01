package it.gov.pagopa.merchant.model;

import java.time.Instant;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.MongoId;

@Document("merchant_blacklist")
public record MerchantBlacklistEntry(
    @MongoId String id,
    String initiativeId,
    String fiscalCode,
    String vatNumber,
    boolean enabled,
    Instant createdAt,
    Instant updatedAt) {}
