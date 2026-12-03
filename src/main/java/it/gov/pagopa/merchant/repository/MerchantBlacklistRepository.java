package it.gov.pagopa.merchant.repository;

import it.gov.pagopa.merchant.model.MerchantBlacklistEntry;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class MerchantBlacklistRepository {
    private static final String INITIATIVE_ID = "initiativeId";
    private static final String FISCAL_CODE = "fiscalCode";
    private static final String VAT_NUMBER = "vatNumber";
    private static final String ENABLED = "enabled";

    private final MongoTemplate mongoTemplate;

    public Set<String> findBlockedInitiatives(Collection<String> initiativeIds, String fiscalCode, String vatNumber) {
        List<Criteria> identifiers = new ArrayList<>();
        if (fiscalCode != null) {
            identifiers.add(Criteria.where(FISCAL_CODE).is(fiscalCode));
        }
        if (vatNumber != null) {
            identifiers.add(Criteria.where(VAT_NUMBER).is(vatNumber));
        }
        if (initiativeIds.isEmpty() || identifiers.isEmpty()) {
            return Set.of();
        }

        Query query = Query.query(Criteria.where(INITIATIVE_ID).in(initiativeIds)
                .and(ENABLED).is(true).orOperator(identifiers));
        return Set.copyOf(mongoTemplate.findDistinct(query, INITIATIVE_ID,
                MerchantBlacklistEntry.class, String.class));
    }
}
