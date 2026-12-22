package it.gov.pagopa.merchant.exception.custom;

import it.gov.pagopa.common.web.exception.ServiceException;

import static it.gov.pagopa.merchant.constants.MerchantConstants.ExceptionCode.MERCHANT_ELIGIBILITY_UNAVAILABLE;

public class MerchantBlacklistUnavailableException extends ServiceException {
    public MerchantBlacklistUnavailableException(Throwable cause) {
        super(MERCHANT_ELIGIBILITY_UNAVAILABLE, "Impossibile raggiungere il server per verificare l’adesione. Riprova più tardi.",
                null, false, cause);
    }
}
