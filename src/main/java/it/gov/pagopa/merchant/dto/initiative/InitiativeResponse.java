package it.gov.pagopa.merchant.dto.initiative;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class InitiativeResponse {
    private String initiativeId;
    private String initiativeName;
    private String organizationName;
    private String status;
    private String onboardStatus;
    private List<String> atecoCodes;
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private Boolean merchantsBlacklist;
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private Boolean blacklisted;
}
