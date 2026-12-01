package it.gov.pagopa.merchant.controller.merchant_portal;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import it.gov.pagopa.common.web.dto.ErrorDTO;
import it.gov.pagopa.merchant.dto.pdnd.PageResponse;
import it.gov.pagopa.merchant.dto.*;
import it.gov.pagopa.merchant.dto.initiative.InitiativeResponse;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/idpay/merchant/portal")
public interface MerchantPortalMerchantController {

    @Operation(summary = "Returns the list of initiatives of a specific merchant")
    @GetMapping("/initiatives")
    @ResponseStatus(code = HttpStatus.OK)
    List<InitiativeDTO> getMerchantInitiativeList(@RequestHeader("x-merchant-id") String merchantId);

    @Operation(summary = "Returns the merchant detail")
    @GetMapping("/initiatives/{initiativeId}")
    MerchantDetailDTO getMerchantDetail(
            @RequestHeader("x-merchant-id") String merchantId,
            @PathVariable("initiativeId") String initiativeId
    );

    @Operation(summary = "Patches the iban and/or the holder of a merchant")
    @PatchMapping("/initiatives/{initiativeId}")
    ResponseEntity<MerchantDetailDTO> patchMerchant(
            @RequestHeader("x-merchant-id") String merchantId,
            @PathVariable("initiativeId") String initiativeId,
            @RequestBody MerchantIbanPatchDTO merchantIbanPatchDTO
    );

    @Operation(summary = "Create a new reported user")
    @PostMapping("/initiatives/{initiativeId}/reported-user/{userId}")
    ReportedUserCreateResponseDTO createReportedUser(@RequestHeader ("x-merchant-id") String merchantId,
                                                     @PathVariable ("initiativeId") String initiativeId,
                                                     @PathVariable String userId);

    @Operation(summary = "Returns the reported user")
    @GetMapping("/initiatives/{initiativeId}/reported-user/{userId}")
    List<ReportedUserDTO> getReportedUser(
            @RequestHeader ("x-merchant-id") String merchantId,
            @PathVariable ("initiativeId") String initiativeId,
            @PathVariable String userId);

    @Operation(summary = "Delete the reported user")
    @DeleteMapping("/initiatives/{initiativeId}/reported-user/{userId}")
    ReportedUserCreateResponseDTO deleteReportedUser(@RequestHeader ("x-merchant-id") String merchantId,
                                                     @PathVariable ("initiativeId") String initiativeId,
                                                     @PathVariable String userId);


    @GetMapping("/initiatives/available")
    ResponseEntity<PageResponse<InitiativeResponse>> getAvailableInitiatives(
            @RequestHeader ("x-merchant-id") String merchantId,
            @RequestParam (required = false) String initiativeName,
            Pageable pageable);

    @PutMapping("/initiatives/{initiativeId}/onboarding")
    ResponseEntity<OnboardingResponse> onboardMerchantInitiative(
            @RequestHeader ("x-merchant-id") String merchantId,
            @PathVariable("initiativeId") String initiativeId);
}
