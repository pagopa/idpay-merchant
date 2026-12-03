package it.gov.pagopa.merchant.service.merchant;

import com.azure.storage.blob.models.BlobStorageException;
import feign.FeignException;
import feign.Request;
import feign.RequestTemplate;
import it.gov.pagopa.common.utils.TestUtils;
import it.gov.pagopa.merchant.connector.file_storage.MerchantFileStorageConnector;
import it.gov.pagopa.merchant.connector.initiative.InitiativeRestConnector;
import it.gov.pagopa.merchant.constants.MerchantConstants;
import it.gov.pagopa.merchant.constants.MerchantConstants.ExceptionCode;
import it.gov.pagopa.merchant.constants.MerchantConstants.ExceptionMessage;
import it.gov.pagopa.merchant.dto.MerchantUpdateDTO;
import it.gov.pagopa.merchant.dto.StorageEventDTO;
import it.gov.pagopa.merchant.dto.initiative.InitiativeDTO;
import it.gov.pagopa.merchant.event.producer.CommandsProducer;
import it.gov.pagopa.merchant.exception.custom.FileOperationException;
import it.gov.pagopa.merchant.exception.custom.MerchantBlacklistDeniedException;
import it.gov.pagopa.merchant.model.Merchant;
import it.gov.pagopa.merchant.model.MerchantFile;
import it.gov.pagopa.merchant.repository.MerchantFileRepository;
import it.gov.pagopa.merchant.repository.MerchantRepository;
import it.gov.pagopa.merchant.service.MerchantErrorNotifierService;
import it.gov.pagopa.merchant.test.fakers.InitiativeBeneficiaryViewDTOFaker;
import it.gov.pagopa.merchant.test.fakers.MerchantFaker;
import it.gov.pagopa.merchant.test.fakers.MerchantFileFaker;
import it.gov.pagopa.merchant.test.fakers.StorageEventDTOFaker;
import it.gov.pagopa.merchant.utils.AuditUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ClassPathResource;
import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.util.StreamUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.*;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UploadingMerchantServiceTest {
    UploadingMerchantService uploadingMerchantService;
    UploadingMerchantServiceImpl uploadingMerchantServiceImpl;

    @Mock
    private MerchantRepository repositoryMock;
    @Mock
    private MerchantFileRepository merchantFileRepositoryMock;
    @Mock
    private InitiativeRestConnector initiativeRestConnectorMock;
    @Mock
    private AuditUtilities auditUtilitiesMock;
    @Mock
    private MerchantFileStorageConnector merchantFileStorageConnectorMock;
    @Mock
    private CommandsProducer commandsProducerMock;
    @Mock
    private MerchantErrorNotifierService merchantErrorNotifierServiceMock;
    @Mock
    private MerchantBlacklistService merchantBlacklistService;
    @Mock
    Message<String> message;
    @Mock
    Throwable exception;

    private static final String INITIATIVE_ID = "INITIATIVEID1";
    private static final String ENTITY_ID = "ORGANIZATION_ID";
    private static final String ACQUIRER_ID = "PAGOPA";
    private static final String ORGANIZATION_USER_ID = "ORGANIZATION_USER_ID";
    private static final String FILENAME = "test.csv";
    private static final String PATH_VALID_FILE = "merchantExampleFiles/example_valid.csv";
    private static final String PATH_VALID_FILE_2 = "merchantExampleFiles/example_merchant_valid_iban.csv";
    private static final String APPLICATION_NAME = "applicationName";

    @BeforeEach
    void setUp() {
        uploadingMerchantService = new UploadingMerchantServiceImpl(merchantFileRepositoryMock, repositoryMock, initiativeRestConnectorMock,
                merchantFileStorageConnectorMock, auditUtilitiesMock, commandsProducerMock, merchantErrorNotifierServiceMock, APPLICATION_NAME, TestUtils.objectMapper,
                merchantBlacklistService);
        uploadingMerchantServiceImpl = new UploadingMerchantServiceImpl(merchantFileRepositoryMock, repositoryMock, initiativeRestConnectorMock,
                merchantFileStorageConnectorMock, auditUtilitiesMock, commandsProducerMock, merchantErrorNotifierServiceMock, APPLICATION_NAME, TestUtils.objectMapper,
                merchantBlacklistService);
    }
    @Test
    void uploadMerchantFile_ValidFile() throws IOException {
        File file1 = new ClassPathResource(PATH_VALID_FILE_2).getFile();
        FileInputStream inputStream = new FileInputStream(file1);
        MultipartFile file = new MockMultipartFile("file", FILENAME, "text/csv", inputStream);
        when(merchantFileRepositoryMock.findByFileNameAndInitiativeId(Mockito.anyString(), Mockito.anyString())).thenReturn(Collections.emptyList());

        MerchantUpdateDTO result = uploadingMerchantService.uploadMerchantFile(file, ENTITY_ID, INITIATIVE_ID, ORGANIZATION_USER_ID, ACQUIRER_ID);

        assertEquals(MerchantConstants.Status.VALIDATED, result.getStatus());
        assertNotNull(result.getElabTimeStamp());
        inputStream.close();
    }

    @ParameterizedTest
    @CsvSource({"empty_file.csv, text/csv, merchant.invalid.file.empty",
            "example_merchant_invalid_format.xml, application/pdf, merchant.invalid.file.format"})
    void uploadMerchantFile_EmptyFile(String path, String content, String error) throws IOException {
        File file1 = new ClassPathResource("merchantExampleFiles" + File.separator + path).getFile();
        FileInputStream inputStream = new FileInputStream(file1);
        MultipartFile file = new MockMultipartFile("file", FILENAME, content, inputStream);

        MerchantUpdateDTO result = uploadingMerchantService.uploadMerchantFile(file, ENTITY_ID, INITIATIVE_ID, ORGANIZATION_USER_ID, ACQUIRER_ID);

        assertEquals(MerchantConstants.Status.KO, result.getStatus());
        assertEquals(error, result.getErrorKey());
        assertNotNull(result.getElabTimeStamp());
        inputStream.close();
    }

    @Test
    void uploadMerchantFile_InvalidFileName() throws IOException {
        MerchantFile merchantFile = MerchantFileFaker.mockInstance(1);
        File file1 = new ClassPathResource(PATH_VALID_FILE_2).getFile();
        FileInputStream inputStream = new FileInputStream(file1);
        MultipartFile file = new MockMultipartFile("file", FILENAME, "text/csv", inputStream);
        when(merchantFileRepositoryMock.findByFileNameAndInitiativeId(Mockito.anyString(), Mockito.anyString())).thenReturn(List.of(merchantFile));

        MerchantUpdateDTO result = uploadingMerchantService.uploadMerchantFile(file, ENTITY_ID, INITIATIVE_ID, ORGANIZATION_USER_ID, ACQUIRER_ID);

        assertEquals(MerchantConstants.Status.KO, result.getStatus());
        assertEquals(MerchantConstants.Status.KOkeyMessage.INVALID_FILE_NAME, result.getErrorKey());
        assertNotNull(result.getElabTimeStamp());
        inputStream.close();
    }

    @ParameterizedTest
    @CsvSource({"example_merchant_missing_required_fields.csv, merchant.missing.required.fields",
            "example_merchant_invalid_acquirer.csv, merchant.invalid.file.acquirer.wrong",
            "example_merchant_invalid_cf.csv, merchant.invalid.file.cf.wrong",
            "example_merchant_invalid_iban.csv, merchant.invalid.file.iban.wrong",
            "example_merchant_invalid_mail.csv, merchant.invalid.file.email.wrong"})
    void uploadMerchantFile_ReadingFileError(String path, String error) throws IOException {
        File file1 = new ClassPathResource("merchantExampleFiles" + File.separator + path).getFile();
        FileInputStream inputStream = new FileInputStream(file1);
        MultipartFile file = new MockMultipartFile("file", FILENAME, "text/csv", inputStream);

        MerchantUpdateDTO result = uploadingMerchantService.uploadMerchantFile(file, ENTITY_ID, INITIATIVE_ID, ORGANIZATION_USER_ID, ACQUIRER_ID);

        assertEquals(MerchantConstants.Status.KO, result.getStatus());
        assertEquals(error, result.getErrorKey());
        assertNotNull(result.getElabTimeStamp());
    }
    @Test
    void uploadMerchantFile_exception() throws IOException {
        File file1 = new ClassPathResource("merchantExampleFiles/example_invalid.csv").getFile();
        FileInputStream inputStream = new FileInputStream(file1);
        MultipartFile file = new MockMultipartFile("file", FILENAME, "text/csv", inputStream);

        FileOperationException result = assertThrows(FileOperationException.class,
                () -> uploadingMerchantService.uploadMerchantFile(file, ENTITY_ID, INITIATIVE_ID, ORGANIZATION_USER_ID, ACQUIRER_ID));
        assertEquals(ExceptionCode.GENERIC_ERROR, result.getCode());
        assertEquals(ExceptionMessage.CSV_READING_ERROR, result.getMessage());
        inputStream.close();
    }
    @Test
    void uploadMerchantFile_storeMerchantException() throws IOException {
        File file1 = new ClassPathResource(PATH_VALID_FILE_2).getFile();
        FileInputStream inputStream = new FileInputStream(file1);
        MultipartFile file = new MockMultipartFile("file", FILENAME, "text/csv", inputStream);

        doThrow(new BlobStorageException(null, null, null)).when(merchantFileStorageConnectorMock)
                .uploadMerchantFile(any(), Mockito.anyString(), Mockito.anyString());

        FileOperationException result = assertThrows(FileOperationException.class,
                () -> uploadingMerchantService.uploadMerchantFile(file, ENTITY_ID, INITIATIVE_ID, ORGANIZATION_USER_ID, ACQUIRER_ID));
        assertEquals(ExceptionCode.GENERIC_ERROR, result.getCode());
        assertEquals(ExceptionMessage.STORAGE_ERROR, result.getMessage());
        inputStream.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"",
            "/blobServices/containers/merchant/refund/blobs/ORGANIZATIONID1/INITIATIVEID1/test.csv",
            "/blobServices/containers/merchant/refund/blobs/ORGANIZATIONID1/INITIATIVEID1/test.csv",
            "/blobServices/containers/refund/merchant/blobs/ORGANIZATIONID1/INITIATIVEID1/test.csv/test"})
    void ingestionMerchantFile_subjectPathSplitConditionsAndEmptySubject(String subject) {
        StorageEventDTO storageEventDTO = StorageEventDTOFaker.mockInstance(1);
        storageEventDTO.setSubject(subject);
        List<StorageEventDTO> storageEventDTOS = List.of(storageEventDTO);
        assertDoesNotThrow(() ->
                uploadingMerchantService.execute(buildMessage(storageEventDTOS))
        );
        verify(merchantFileRepositoryMock, times(0))
                .setMerchantFileStatus(Mockito.anyString(), Mockito.anyString(), Mockito.anyString());
    }

    @Test
    void ingestionMerchantFile_storageEventDTOEmptyList() {

        assertDoesNotThrow(() ->
                uploadingMerchantService.execute(buildMessage(null))
        );

        verify(merchantFileRepositoryMock, never())
                .setMerchantFileStatus(
                        anyString(),
                        anyString(),
                        anyString()
                );
    }

    @Test
    void ingestionMerchantFile_downloadException() {
        StorageEventDTO storageEventDTO = StorageEventDTOFaker.mockInstance(1);
        List<StorageEventDTO> storageEventDTOS = List.of(storageEventDTO);

        when(merchantFileStorageConnectorMock.downloadMerchantFile(Mockito.anyString())).thenThrow(new BlobStorageException(null, null, null));

        Mockito.doNothing().when(merchantErrorNotifierServiceMock).notifyMerchantFileUpload(any(), anyString(), anyBoolean(), any());

        uploadingMerchantService.execute(buildMessage(storageEventDTOS));

        verify(merchantFileRepositoryMock, times(1)).setMerchantFileStatus(anyString(), anyString(), anyString());
    }
    @Test
    void ingestionMerchantFile_initiativeException() throws IOException {
        StorageEventDTO storageEventDTO = StorageEventDTOFaker.mockInstance(1);
        List<StorageEventDTO> storageEventDTOS = List.of(storageEventDTO);

        configureMerchantFileDownloadMock(PATH_VALID_FILE);

        Request request =
                Request.create(Request.HttpMethod.PUT, "url", new HashMap<>(), null, new RequestTemplate());

        doThrow(new FeignException.BadRequest("", request, new byte[0], null))
                .when(initiativeRestConnectorMock)
                .getInitiativeDetail(Mockito.anyString());
        assertDoesNotThrow(() ->
                uploadingMerchantService.execute(buildMessage(storageEventDTOS))
        );
        verify(merchantFileStorageConnectorMock, times(1)).downloadMerchantFile(Mockito.anyString());
    }

    @Test
    void ingestionMerchantFile_saveMerchantCheck() throws IOException {
        InitiativeDTO initiativeDTO = InitiativeBeneficiaryViewDTOFaker.mockInstance(1);
        when(initiativeRestConnectorMock.getInitiativeDetail(Mockito.anyString())).thenReturn(initiativeDTO);

        StorageEventDTO storageEventDTO = StorageEventDTOFaker.mockInstance(1);
        List<StorageEventDTO> storageEventDTOS = List.of(storageEventDTO);

        ClassPathResource resource = new ClassPathResource(PATH_VALID_FILE_2);
        InputStream inputStream = resource.getInputStream();
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        StreamUtils.copy(inputStream, outputStream);
        when(merchantFileStorageConnectorMock.downloadMerchantFile(Mockito.anyString())).thenReturn(outputStream);

        when(repositoryMock.findByFiscalCodeAndAcquirerId(Mockito.anyString(), Mockito.anyString())).thenReturn(Optional.empty());
        when(commandsProducerMock.sendCommand(any())).thenReturn(true);
        assertDoesNotThrow(() ->
                uploadingMerchantService.execute(buildMessage(storageEventDTOS))
        );
        verify(repositoryMock, times(3)).findByFiscalCodeAndAcquirerId(Mockito.anyString(),Mockito.anyString());
        verifyNoInteractions(merchantBlacklistService);

        inputStream.close();
        outputStream.close();
    }

    @Test
    void ingestionMerchantFile_blocksOnMatchWithVatNumberFromFile() throws IOException {
        configureMerchantFileDownloadMock(PATH_VALID_FILE_2);
        InitiativeDTO initiative = InitiativeBeneficiaryViewDTOFaker.mockInstance(1);
        initiative.setMerchantsBlacklist(true);
        when(initiativeRestConnectorMock.getInitiativeDetail(INITIATIVE_ID)).thenReturn(initiative);
        Merchant merchant = Merchant.builder().fiscalCode("RNZPMP80A44X000M").vatNumber("01234567890").build();
        when(repositoryMock.findByFiscalCodeAndAcquirerId(anyString(), eq(ACQUIRER_ID)))
                .thenAnswer(invocation -> "RNZPMP80A44X000M".equals(invocation.getArgument(0))
                        ? Optional.of(merchant) : Optional.empty());
        doAnswer(invocation -> {
            if ("RNZPMP80A44X000M".equals(invocation.getArgument(2))) {
                throw new MerchantBlacklistDeniedException();
            }
            return null;
        }).when(merchantBlacklistService)
                .checkAdhesion(eq(INITIATIVE_ID), anyString(), anyString());

        uploadingMerchantService.execute(buildMessage(List.of(StorageEventDTOFaker.mockInstance(1))));

        verify(merchantBlacklistService).checkAdhesion(INITIATIVE_ID, "RNZPMP80A44X000M", "01234567890");
        verify(merchantBlacklistService).checkAdhesion(INITIATIVE_ID, "RNZPMP80A44X000M", "RNZPMP80A44X000M");
        verify(merchantFileRepositoryMock).setMerchantFileStatus(
                INITIATIVE_ID, FILENAME, MerchantConstants.Status.PARTIALLY_PROCESSED);
        verify(auditUtilitiesMock).logUploadMerchantKO(INITIATIVE_ID, "ORGANIZATIONID1", FILENAME,
                ExceptionCode.MERCHANT_ADHESION_NOT_ALLOWED_BLACKLIST + " rows=[2]");
        verify(repositoryMock, never()).save(merchant);
        verify(repositoryMock, times(2)).save(any());
        verify(commandsProducerMock, times(2)).sendCommand(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"RNZPMP80A44X000N", "12345678901"})
    void ingestionMerchantFile_savesOtherRowsWhenLaterRowIsBlacklisted(String blockedFiscalCode)
            throws IOException {
        configureMerchantFileDownloadMock(PATH_VALID_FILE_2);
        InitiativeDTO initiative = InitiativeBeneficiaryViewDTOFaker.mockInstance(1);
        initiative.setMerchantsBlacklist(true);
        when(initiativeRestConnectorMock.getInitiativeDetail(INITIATIVE_ID)).thenReturn(initiative);
        doAnswer(invocation -> {
            if (blockedFiscalCode.equals(invocation.getArgument(1))) {
                throw new MerchantBlacklistDeniedException();
            }
            return null;
        }).when(merchantBlacklistService).checkAdhesion(eq(INITIATIVE_ID), anyString(), anyString());

        uploadingMerchantService.execute(buildMessage(List.of(StorageEventDTOFaker.mockInstance(1))));

        verify(merchantBlacklistService).checkAdhesion(INITIATIVE_ID, "RNZPMP80A44X000M", "RNZPMP80A44X000M");
        verify(merchantBlacklistService).checkAdhesion(INITIATIVE_ID, blockedFiscalCode, blockedFiscalCode);
        verify(merchantFileRepositoryMock).setMerchantFileStatus(
                INITIATIVE_ID, FILENAME, MerchantConstants.Status.PARTIALLY_PROCESSED);
        verify(repositoryMock, times(2)).save(argThat(merchant -> !blockedFiscalCode.equals(merchant.getFiscalCode())));
        verify(repositoryMock, never()).save(argThat(merchant -> blockedFiscalCode.equals(merchant.getFiscalCode())));
        verify(commandsProducerMock, times(2)).sendCommand(any());
    }

    @Test
    void ingestionMerchantFile_savesNothingWhenAllRowsAreBlacklisted() throws IOException {
        configureMerchantFileDownloadMock(PATH_VALID_FILE_2);
        InitiativeDTO initiative = InitiativeBeneficiaryViewDTOFaker.mockInstance(1);
        initiative.setMerchantsBlacklist(true);
        when(initiativeRestConnectorMock.getInitiativeDetail(INITIATIVE_ID)).thenReturn(initiative);
        doThrow(new MerchantBlacklistDeniedException()).when(merchantBlacklistService)
                .checkAdhesion(eq(INITIATIVE_ID), anyString(), anyString());

        uploadingMerchantService.execute(buildMessage(List.of(StorageEventDTOFaker.mockInstance(1))));

        verify(merchantBlacklistService, times(3)).checkAdhesion(eq(INITIATIVE_ID), anyString(), anyString());
        verify(merchantFileRepositoryMock).setMerchantFileStatus(
                INITIATIVE_ID, FILENAME, MerchantConstants.Status.MERCHANT_SAVING_KO);
        verify(repositoryMock, never()).save(any());
        verifyNoInteractions(commandsProducerMock);
    }

    @Test
    void ingestionMerchantFile_savesNewMerchantsAfterSuccessfulBlacklistChecks() throws IOException {
        configureMerchantFileDownloadMock(PATH_VALID_FILE_2);
        InitiativeDTO initiative = InitiativeBeneficiaryViewDTOFaker.mockInstance(1);
        initiative.setMerchantsBlacklist(true);
        when(initiativeRestConnectorMock.getInitiativeDetail(INITIATIVE_ID)).thenReturn(initiative);
        when(commandsProducerMock.sendCommand(any())).thenReturn(true);

        uploadingMerchantService.execute(buildMessage(List.of(StorageEventDTOFaker.mockInstance(1))));

        verify(merchantBlacklistService, times(3)).checkAdhesion(eq(INITIATIVE_ID), anyString(), anyString());
        verify(repositoryMock, times(3)).save(any());
        verify(merchantFileRepositoryMock).setMerchantFileStatus(
                INITIATIVE_ID, FILENAME, MerchantConstants.Status.PROCESSED);
    }

    @Test
    void ingestionMerchantFile_saveMerchantCheckIban() throws IOException {
        StorageEventDTO storageEventDTO = StorageEventDTOFaker.mockInstance(1);
        List<StorageEventDTO> storageEventDTOS = List.of(storageEventDTO);

        ClassPathResource resource = new ClassPathResource(PATH_VALID_FILE_2);
        InputStream inputStream = resource.getInputStream();
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        StreamUtils.copy(inputStream, outputStream);
        when(merchantFileStorageConnectorMock.downloadMerchantFile(Mockito.anyString())).thenReturn(outputStream);

        InitiativeDTO initiativeDTO = InitiativeBeneficiaryViewDTOFaker.mockInstance(1);
        when(initiativeRestConnectorMock.getInitiativeDetail(Mockito.anyString())).thenReturn(initiativeDTO);

        Merchant merchant = MerchantFaker.mockInstance(1);
        when(repositoryMock.findByFiscalCodeAndAcquirerId(Mockito.anyString(), Mockito.anyString())).thenReturn(Optional.of(merchant));
        when(commandsProducerMock.sendCommand(any())).thenReturn(false);
        assertDoesNotThrow(() ->
                uploadingMerchantService.execute(buildMessage(storageEventDTOS))
        );
        verify(repositoryMock, times(3)).findByFiscalCodeAndAcquirerId(Mockito.anyString(),Mockito.anyString());

        inputStream.close();
        outputStream.close();
    }

    @Test
    void ingestionMerchantFile_saveException() throws IOException {

        StorageEventDTO storageEventDTO = StorageEventDTOFaker.mockInstance(1);
        List<StorageEventDTO> storageEventDTOS = List.of(storageEventDTO);

        configureMerchantFileDownloadMock(PATH_VALID_FILE_2);

        InitiativeDTO initiativeDTO = InitiativeBeneficiaryViewDTOFaker.mockInstance(1);
        when(initiativeRestConnectorMock.getInitiativeDetail(Mockito.anyString())).thenReturn(initiativeDTO);

        when(repositoryMock.findByFiscalCodeAndAcquirerId(Mockito.anyString(),Mockito.anyString())).thenReturn(null);
        assertDoesNotThrow(() ->
                uploadingMerchantService.execute(buildMessage(storageEventDTOS))
        );
        verify(repositoryMock, times(1)).findByFiscalCodeAndAcquirerId(Mockito.anyString(),Mockito.anyString());
    }

    @Test
    void ingestionMerchantFile_initiativeNotFound() throws IOException {
        StorageEventDTO storageEventDTO = StorageEventDTOFaker.mockInstance(1);
        List<StorageEventDTO> storageEventDTOS = List.of(storageEventDTO);

        configureMerchantFileDownloadMock(PATH_VALID_FILE);

        doReturn(null)
                .when(initiativeRestConnectorMock)
                .getInitiativeDetail(Mockito.anyString());

        uploadingMerchantService.execute(buildMessage(storageEventDTOS));

        verify(merchantFileStorageConnectorMock).downloadMerchantFile(Mockito.anyString());
        verify(merchantFileRepositoryMock).setMerchantFileStatus("INITIATIVEID1", "test.csv", MerchantConstants.Status.INITIATIVE_NOT_FOUND);
    }
    @Test
    void testOnDeserializationError() {

        uploadingMerchantServiceImpl.onDeserializationError(message, exception);

        verify(merchantErrorNotifierServiceMock).notifyMerchantFileUpload(
                message,
                "[MERCHANT_UPLOAD_FILE] Unexpected JSON",
                true,
                exception
        );
    }

    private void configureMerchantFileDownloadMock(String pathValidFile) throws IOException {
        ClassPathResource resource = new ClassPathResource(pathValidFile);
        try(InputStream inputStream = resource.getInputStream()) {
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            StreamUtils.copy(inputStream, outputStream);
            when(merchantFileStorageConnectorMock.downloadMerchantFile(Mockito.anyString())).thenReturn(outputStream);
        }
    }

    private Message<String> buildMessage(List<StorageEventDTO> storageEventDTOS) {
        return MessageBuilder.withPayload(TestUtils.jsonSerializer(storageEventDTOS)).build();
    }
}
