package it.gov.pagopa.merchant.service.merchant;

import it.gov.pagopa.merchant.exception.custom.MerchantBlacklistDeniedException;
import it.gov.pagopa.merchant.exception.custom.MerchantBlacklistUnavailableException;
import it.gov.pagopa.merchant.model.MerchantBlacklistEntry;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MerchantBlacklistService {
    private final MongoTemplate mongoTemplate;

    public Set<String> findBlockedInitiatives(Collection<String> initiativeIds, String fiscalCode, String vatNumber) {
        if (initiativeIds.isEmpty()) {
            return Set.of();
        }
        List<Criteria> identifiers = new ArrayList<>();
        addIdentifier(identifiers, "fiscalCode", fiscalCode);
        addIdentifier(identifiers, "vatNumber", vatNumber);
        if (identifiers.isEmpty()) {
            throw new MerchantBlacklistUnavailableException(null);
        }

        Query query = Query.query(Criteria.where("initiativeId").in(initiativeIds)
                .and("enabled").is(true).orOperator(identifiers));
        try {
            return Set.copyOf(mongoTemplate.findDistinct(query, "initiativeId",
                    MerchantBlacklistEntry.class, String.class));
        } catch (DataAccessException e) {
            throw new MerchantBlacklistUnavailableException(e);
        }
    }

    public void checkAdhesion(String initiativeId, String fiscalCode, String vatNumber) {
        if (findBlockedInitiatives(Set.of(initiativeId), fiscalCode, vatNumber).contains(initiativeId)) {
            throw new MerchantBlacklistDeniedException();
        }
    }

    private static void addIdentifier(List<Criteria> identifiers, String field, String value) {
        if (value != null && !value.isBlank()) {
            identifiers.add(Criteria.where(field).is(value.strip().toUpperCase(Locale.ROOT)));
        }
    }
}
