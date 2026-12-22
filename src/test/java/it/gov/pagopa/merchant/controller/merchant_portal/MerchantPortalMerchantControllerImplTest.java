package it.gov.pagopa.merchant.controller.merchant_portal;

import it.gov.pagopa.common.config.JsonConfig;
import it.gov.pagopa.common.web.dto.ErrorDTO;
import it.gov.pagopa.merchant.configuration.MerchantErrorManagerConfig;
import it.gov.pagopa.merchant.configuration.ServiceExceptionConfig;
import it.gov.pagopa.merchant.constants.MerchantConstants.ExceptionCode;
import it.gov.pagopa.merchant.constants.MerchantConstants.ExceptionMessage;
import it.gov.pagopa.merchant.dto.*;
import it.gov.pagopa.merchant.dto.initiative.InitiativeResponse;
import it.gov.pagopa.merchant.dto.pdnd.PageResponse;
import it.gov.pagopa.merchant.exception.custom.MerchantNotFoundException;
import it.gov.pagopa.merchant.exception.custom.MerchantBlacklistDeniedException;
import it.gov.pagopa.merchant.exception.custom.MerchantBlacklistUnavailableException;
import it.gov.pagopa.merchant.service.MerchantService;
import it.gov.pagopa.merchant.service.ReportedUserService;
import it.gov.pagopa.merchant.service.merchant.MerchantOnboardingService;
import it.gov.pagopa.merchant.test.fakers.InitiativeDTOFaker;
import it.gov.pagopa.merchant.test.fakers.MerchantDetailDTOFaker;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(value={MerchantPortalMerchantControllerImpl.class}, excludeAutoConfiguration = { UserDetailsServiceAutoConfiguration.class , SecurityAutoConfiguration.class})
@AutoConfigureMockMvc(addFilters = false)
@Import({JsonConfig.class, ServiceExceptionConfig.class, MerchantErrorManagerConfig.class})
class MerchantPortalMerchantControllerImplTest {
    @MockitoBean private MerchantService merchantServiceMock;
    @MockitoBean private ReportedUserService reportedUserService;
    @MockitoBean private MerchantOnboardingService merchantOnboardingService;
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    private static final String MERCHANT_ID = "MERCHANT_ID";
    private static final String INITIATIVE_ID = "INITIATIVE_ID";


    @Test
    void getMerchantInitiativeList() throws Exception {
        List<InitiativeDTO> expectedResult = List.of(
                InitiativeDTOFaker.mockInstance(1),
                InitiativeDTOFaker.mockInstance(2));

        when(merchantServiceMock.getMerchantInitiativeList(anyString())).thenReturn(expectedResult);

        MvcResult result = mockMvc.perform(
                        get("/idpay/merchant/portal/initiatives")
                                .header("x-merchant-id", MERCHANT_ID))
                .andExpect(status().is2xxSuccessful())
                .andReturn();

        List<InitiativeDTO> response = objectMapper.readValue(
                result.getResponse().getContentAsString(),
                new TypeReference<>() {}
        );

        Assertions.assertEquals(expectedResult, response);
    }

    @Test
    void patchMerchant() throws Exception {
        MerchantIbanPatchDTO requestDto = new MerchantIbanPatchDTO();
        requestDto.setIban("IT60X0542811101000000123456");

        MerchantDetailDTO responseDto = MerchantDetailDTOFaker.mockInstance(1);
        when(merchantServiceMock.patchMerchant(
                anyString(), anyString(), any(MerchantIbanPatchDTO.class))
        ).thenReturn(responseDto);

        mockMvc.perform(
                        patch("/idpay/merchant/portal/initiatives/{initiativeId}", INITIATIVE_ID)
                                .header("x-merchant-id", "MOCK_MERCHANT_ID")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(requestDto))
                )
                .andExpect(status().isOk());

        verify(merchantServiceMock)
                .patchMerchant(anyString(), anyString(), any(MerchantIbanPatchDTO.class));
    }

    @Test
    void getMerchantInitiativeList_noHeader() throws Exception {
        MvcResult result = mockMvc.perform(
                        get("/idpay/merchant/portal/initiatives"))
                .andExpect(status().isBadRequest())
                .andReturn();

        Assertions.assertEquals("Required request header 'x-merchant-id' for method parameter type String is not present",
                Objects.requireNonNull(result.getResolvedException()).getMessage());
    }

    @Test
    void getMerchantDetailByMerchantIdAndInitiativeId() throws Exception {
        MerchantDetailDTO merchantDetailDTO = MerchantDetailDTOFaker.mockInstanceBuilder(1)
                .initiativeId(INITIATIVE_ID)
                .build();
        when(merchantServiceMock.getMerchantDetail(MERCHANT_ID, INITIATIVE_ID)).thenReturn(merchantDetailDTO);

        MvcResult result = mockMvc.perform(
                get("/idpay/merchant/portal/initiatives/{initiativeId}", INITIATIVE_ID)
                        .header("x-merchant-id", MERCHANT_ID)
        ).andExpect(status().is2xxSuccessful()).andReturn();

        MerchantDetailDTO resultResponse = objectMapper.readValue(
                result.getResponse().getContentAsString(),
                MerchantDetailDTO.class);

        Assertions.assertNotNull(resultResponse);
        Assertions.assertEquals(merchantDetailDTO,resultResponse);
        verify(merchantServiceMock).getMerchantDetail(anyString(), anyString());
    }

    @Test
    void getMerchantDetailByMerchantIdAndInitiativeId_notFound() throws Exception {
        when(merchantServiceMock.getMerchantDetail(MERCHANT_ID, INITIATIVE_ID))
                .thenReturn(null);

        MvcResult result = mockMvc.perform(
                        get("/idpay/merchant/portal/initiatives/{initiativeId}", INITIATIVE_ID)
                                .header("x-merchant-id", MERCHANT_ID))
                .andExpect(status().isNotFound())
                .andExpect(res -> Assertions.assertTrue(res.getResolvedException() instanceof MerchantNotFoundException))
                .andReturn();

        ErrorDTO errorDTO = objectMapper.readValue(
                result.getResponse().getContentAsString(),
                ErrorDTO.class
        );

        Assertions.assertEquals(ExceptionCode.MERCHANT_NOT_ONBOARDED, errorDTO.getCode());
        Assertions.assertEquals(String.format(ExceptionMessage.INITIATIVE_AND_MERCHANT_NOT_FOUND, INITIATIVE_ID),errorDTO.getMessage());
        verify(merchantServiceMock).getMerchantDetail(anyString(), anyString());
    }

    @Test
    void updateIban() throws Exception {
        MerchantIbanPatchDTO requestDto = new MerchantIbanPatchDTO();
        requestDto.setIban("IT60X0542811101000000123456");

        MerchantDetailDTO responseDto = MerchantDetailDTOFaker.mockInstance(1);
        when(merchantServiceMock.patchMerchant(
                anyString(), anyString(), any(MerchantIbanPatchDTO.class))
        ).thenReturn(responseDto);

        mockMvc.perform(
                        patch("/idpay/merchant/portal/initiatives/{initiativeId}", INITIATIVE_ID)
                                .header("x-merchant-id", MERCHANT_ID)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(requestDto))
                )
                .andExpect(status().isOk());

        verify(merchantServiceMock)
                .patchMerchant(anyString(), anyString(), any(MerchantIbanPatchDTO.class));
    }

    @Test
    void createReportedUser_ok() throws Exception {
        ReportedUserCreateResponseDTO expected = objectMapper.convertValue(
                Map.of("result", "CREATED", "status", "CREATED"),
                ReportedUserCreateResponseDTO.class
        );

        when(reportedUserService.createReportedUser("USER1", MERCHANT_ID, INITIATIVE_ID))
                .thenReturn(expected);

        mockMvc.perform(
                        post("/idpay/merchant/portal/initiatives/{initiativeId}/reported-user/{userId}", INITIATIVE_ID, "USER1")
                                .header("x-merchant-id", MERCHANT_ID)
                )
                .andExpect(status().is2xxSuccessful())
                .andExpect(content().string(objectMapper.writeValueAsString(expected)));
    }

    @Test
    void getReportedUser_ok() throws Exception {
        ReportedUserDTO dto = objectMapper.convertValue(
                Map.of("userId", "USER1", "merchantId", MERCHANT_ID, "initiativeId", INITIATIVE_ID),
                ReportedUserDTO.class
        );
        List<ReportedUserDTO> expected = List.of(dto);

        when(reportedUserService.searchReportedUser("USER1", MERCHANT_ID, INITIATIVE_ID))
                .thenReturn(expected);

        MvcResult result = mockMvc.perform(
                        get("/idpay/merchant/portal/initiatives/{initiativeId}/reported-user/{userId}", INITIATIVE_ID, "USER1")
                                .header("x-merchant-id", MERCHANT_ID)
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();

        List<ReportedUserDTO> response = objectMapper.readValue(
                result.getResponse().getContentAsString(),
                new TypeReference<>() {}
        );

        Assertions.assertEquals(expected, response);
    }

    @Test
    void getReportedUser_missingHeaders() throws Exception {
        mockMvc.perform(
                        get("/idpay/merchant/portal/initiatives/{initiativeId}/reported-user/{userId}", INITIATIVE_ID, "USER1")
                )
                .andExpect(status().isBadRequest());
    }

    @Test
    void deleteReportedUser_ok() throws Exception {
        ReportedUserCreateResponseDTO expected = objectMapper.convertValue(
                Map.of("result", "DELETED", "status", "DELETED"),
                ReportedUserCreateResponseDTO.class
        );

        when(reportedUserService.deleteByUserId("USER1", MERCHANT_ID, INITIATIVE_ID))
                .thenReturn(expected);

        mockMvc.perform(
                        delete("/idpay/merchant/portal/initiatives/{initiativeId}/reported-user/{userId}", INITIATIVE_ID, "USER1")
                                .header("x-merchant-id", MERCHANT_ID)
                )
                .andExpect(status().is2xxSuccessful())
                .andExpect(content().string(objectMapper.writeValueAsString(expected)));
    }

    @Test
    void deleteReportedUser_missingHeaders() throws Exception {
        mockMvc.perform(
                        delete("/idpay/merchant/portal/initiatives/{initiativeId}/reported-user/{userId}", INITIATIVE_ID, "USER1")
                )
                .andExpect(status().isBadRequest());
    }

    @Test
    void getAvailableInitiatives_ok() throws Exception {
        Page<InitiativeResponse> mockedPage = new PageImpl<>(
                List.of(
                        InitiativeResponse.builder()
                                .initiativeId(INITIATIVE_ID)
                                .status("ONBOARDING_OK")
                                .build()
                ),
                Pageable.ofSize(10),
                1
        );

        when(merchantServiceMock.processMerchantInitiatives(anyString(), anyString(), any()))
                .thenReturn(mockedPage);

        MvcResult result = mockMvc.perform(
                        get("/idpay/merchant/portal/initiatives/available")
                                .header("x-merchant-id", MERCHANT_ID)
                                .param("initiativeName", "Initiative 1")
                                .param("page", "0")
                                .param("size", "10")
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();

        PageResponse<InitiativeResponse> expectedResponse = new PageResponse<>(
                mockedPage.getContent(),
                mockedPage.getNumber(),
                mockedPage.getSize(),
                mockedPage.getTotalElements()
        );

        PageResponse<InitiativeResponse> response = objectMapper.readValue(
                result.getResponse().getContentAsString(),
                new TypeReference<>() {}
        );

        Assertions.assertEquals(expectedResponse, response);
        verify(merchantServiceMock).processMerchantInitiatives(anyString(), anyString(), any());
    }

    @Test
    void onboardMerchantInitiative_blacklisted() throws Exception {
        when(merchantOnboardingService.onboardMerchant(MERCHANT_ID, INITIATIVE_ID))
                .thenThrow(new MerchantBlacklistDeniedException());

        mockMvc.perform(put("/idpay/merchant/portal/initiatives/{initiativeId}/onboarding", INITIATIVE_ID)
                        .header("x-merchant-id", MERCHANT_ID))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MERCHANT_ADHESION_NOT_ALLOWED_BLACKLIST"));
    }

    @Test
    void onboardMerchantInitiative_blacklistUnavailable() throws Exception {
        when(merchantOnboardingService.onboardMerchant(MERCHANT_ID, INITIATIVE_ID))
                .thenThrow(new MerchantBlacklistUnavailableException(null));

        mockMvc.perform(put("/idpay/merchant/portal/initiatives/{initiativeId}/onboarding", INITIATIVE_ID)
                        .header("x-merchant-id", MERCHANT_ID))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("MERCHANT_ELIGIBILITY_UNAVAILABLE"));
    }

    @Test
    void onboardMerchantInitiative_ok() throws Exception {
        OnboardingResponse expectedResponse = OnboardingResponse.builder()
                .initiativeId(INITIATIVE_ID)
                .status("ONBOARDING_OK")
                .build();

        when(merchantOnboardingService.onboardMerchant(anyString(), anyString()))
                .thenReturn(expectedResponse);

        MvcResult result = mockMvc.perform(
                        put("/idpay/merchant/portal/initiatives/{initiativeId}/onboarding", INITIATIVE_ID)
                                .header("x-merchant-id", MERCHANT_ID)
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();

        OnboardingResponse response = objectMapper.readValue(
                result.getResponse().getContentAsString(),
                OnboardingResponse.class
        );

        Assertions.assertEquals(expectedResponse, response);
        verify(merchantOnboardingService).onboardMerchant(anyString(), anyString());
    }
}

