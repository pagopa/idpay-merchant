package it.gov.pagopa.merchant.connector.transaction.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

@Data
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class MerchantTransactionDTO {
  String trxId;
  String pointOfSaleId;
  String fiscalCode;
  Long effectiveAmountCents;
  Long rewardAmountCents;
  Long partialReversalAmountCents;
  @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
  LocalDateTime trxDate;
  @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
  @JsonProperty("updateDate")
  LocalDateTime elaborationDateTime;
  String status;
  String channel;
}
