package it.gov.pagopa.merchant.exception.custom;

import it.gov.pagopa.common.web.exception.ServiceException;

import static it.gov.pagopa.merchant.constants.MerchantConstants.ExceptionCode.MERCHANT_ADHESION_NOT_ALLOWED_BLACKLIST;

public class MerchantBlacklistDeniedException extends ServiceException {
    public MerchantBlacklistDeniedException() {
        super(MERCHANT_ADHESION_NOT_ALLOWED_BLACKLIST, "La tua attività non ha i requisiti per aderire a questa iniziativa");
    }
}
