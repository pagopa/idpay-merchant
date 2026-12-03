package it.gov.pagopa.merchant.service.merchant;

import it.gov.pagopa.merchant.exception.custom.MerchantBlacklistDeniedException;
import it.gov.pagopa.merchant.exception.custom.MerchantBlacklistUnavailableException;
import it.gov.pagopa.merchant.repository.MerchantBlacklistRepository;
import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MerchantBlacklistService {
    private final MerchantBlacklistRepository merchantBlacklistRepository;

    public Set<String> findBlockedInitiatives(Collection<String> initiativeIds, String fiscalCode, String vatNumber) {
        if (initiativeIds.isEmpty()) {
            return Set.of();
        }
        String normalizedFiscalCode = normalizeIdentifier(fiscalCode);
        String normalizedVatNumber = normalizeIdentifier(vatNumber);
        if (normalizedFiscalCode == null && normalizedVatNumber == null) {
            throw new MerchantBlacklistUnavailableException(null);
        }

        try {
            return merchantBlacklistRepository.findBlockedInitiatives(initiativeIds, normalizedFiscalCode, normalizedVatNumber);
        } catch (DataAccessException e) {
            throw new MerchantBlacklistUnavailableException(e);
        }
    }

    public void checkAdhesion(String initiativeId, String fiscalCode, String vatNumber) {
        if (findBlockedInitiatives(Set.of(initiativeId), fiscalCode, vatNumber).contains(initiativeId)) {
            throw new MerchantBlacklistDeniedException();
        }
    }

    private static String normalizeIdentifier(String value) {
        return value == null || value.isBlank() ? null : value.strip().toUpperCase(Locale.ROOT);
    }
}
