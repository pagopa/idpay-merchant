package it.gov.pagopa.merchant.service.merchant;

import it.gov.pagopa.common.kafka.BaseKafkaConsumer;
import it.gov.pagopa.merchant.connector.file_storage.MerchantFileStorageConnector;
import it.gov.pagopa.merchant.connector.initiative.InitiativeRestConnector;
import it.gov.pagopa.merchant.constants.MerchantConstants;
import it.gov.pagopa.merchant.constants.MerchantConstants.ExceptionMessage;
import it.gov.pagopa.merchant.dto.MerchantUpdateDTO;
import it.gov.pagopa.merchant.dto.QueueCommandOperationDTO;
import it.gov.pagopa.merchant.dto.StorageEventDTO;
import it.gov.pagopa.merchant.dto.initiative.InitiativeDTO;
import it.gov.pagopa.merchant.event.producer.CommandsProducer;
import it.gov.pagopa.merchant.exception.custom.FileOperationException;
import it.gov.pagopa.merchant.exception.custom.InitiativeInvocationException;
import it.gov.pagopa.merchant.exception.custom.MerchantBlacklistDeniedException;
import it.gov.pagopa.merchant.model.Initiative;
import it.gov.pagopa.merchant.model.Merchant;
import it.gov.pagopa.merchant.model.MerchantFile;
import it.gov.pagopa.merchant.repository.MerchantFileRepository;
import it.gov.pagopa.merchant.repository.MerchantRepository;
import it.gov.pagopa.merchant.service.MerchantErrorNotifierService;
import it.gov.pagopa.merchant.utils.AuditUtilities;
import it.gov.pagopa.merchant.utils.Utilities;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.messaging.Message;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.ObjectReader;

import java.io.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static it.gov.pagopa.common.utils.CommonConstants.ZONEID;

@Slf4j
@Service
public class UploadingMerchantServiceImpl extends BaseKafkaConsumer<List<StorageEventDTO>> implements UploadingMerchantService {

    public static final String COMMA = ";";
    public static final String MERCHANT = "merchant";
    public static final int ACQUIRER_INDEX = 0;
    public static final int BUSINESS_NAME_INDEX = 1;
    public static final int LEGAL_OFFICE_ADDRESS_INDEX = 2;
    public static final int LEGAL_OFFICE_MUNICIPALITY_INDEX = 3;
    public static final int LEGAL_OFFICE_PROVINCE_INDEX = 4;
    public static final int LEGAL_OFFICE_ZIP_INDEX = 5;
    public static final int EMAIL_INDEX = 6;
    public static final int FISCAL_CODE_INDEX = 7;
    public static final int VAT_INDEX = 8;
    public static final int IBAN_INDEX = 17;
    public static final String FISCAL_CODE_STRUCTURE_REGEX = "(^([A-Za-z]{6}[0-9lmnpqrstuvLMNPQRSTUV]{2}[abcdehlmprstABCDEHLMPRST][0-9lmnpqrstuvLMNPQRSTUV]{2}[A-Za-z][0-9lmnpqrstuvLMNPQRSTUV]{3}[A-Za-z])$)|(^(\\d{11})$)";
    public static final String IBAN_STRUCTURE_REGEX = "^(it|IT)\\d{2}[A-Za-z]\\d{10}[0-9A-Za-z]{12}$";
    public static final String EMAIL_STRUCTURE_REGEX = "^[a-zA-Z0-9-_.!]+@[(a-zA-Z)]+\\.[(a-zA-Z)]{2,3}$";
    private final MerchantFileRepository merchantFileRepository;

    private final MerchantRepository merchantRepository;

    private final InitiativeRestConnector initiativeRestConnector;

    private final MerchantFileStorageConnector merchantFileStorageConnector;

    private final AuditUtilities auditUtilities;
    private final CommandsProducer commandsProducer;
    private final MerchantErrorNotifierService merchantErrorNotifierService;
    private final ObjectReader objectReader;
    private final MerchantBlacklistService merchantBlacklistService;

    public UploadingMerchantServiceImpl(MerchantFileRepository merchantFileRepository,
                                        MerchantRepository merchantRepository,
                                        InitiativeRestConnector initiativeRestConnector,
                                        MerchantFileStorageConnector merchantFileStorageConnector,
                                        AuditUtilities auditUtilities, CommandsProducer commandsProducer,
                                        MerchantErrorNotifierService merchantErrorNotifierService,
                                        @Value("${spring.application.name}") String applicationName,
                                        ObjectMapper objectMapper,
                                        MerchantBlacklistService merchantBlacklistService) {
        super(applicationName);
        this.merchantFileRepository = merchantFileRepository;
        this.merchantRepository = merchantRepository;
        this.initiativeRestConnector = initiativeRestConnector;
        this.merchantFileStorageConnector = merchantFileStorageConnector;
        this.auditUtilities = auditUtilities;
        this.commandsProducer = commandsProducer;
        this.merchantBlacklistService = merchantBlacklistService;

        this.merchantErrorNotifierService = merchantErrorNotifierService;
        this.objectReader = objectMapper.readerFor(new TypeReference<List<StorageEventDTO>>() {
        });
    }

    @Override
    public MerchantUpdateDTO uploadMerchantFile(MultipartFile file, String entityId, String initiativeId, String organizationUserId, String acquirerId) {
        log.info("[UPLOAD_FILE_MERCHANT] - Starting uploading file {} for initiative {}", file.getOriginalFilename(), initiativeId);
        MerchantUpdateDTO merchantUpdateDTO = fileValidation(file, entityId, initiativeId, acquirerId);

        if (MerchantConstants.Status.VALIDATED.equals(merchantUpdateDTO.getStatus())) {
            storeMerchantFile(entityId, initiativeId, file, organizationUserId);
            auditUtilities.logUploadMerchantOK(initiativeId, entityId, file.getOriginalFilename());
        }
        return merchantUpdateDTO;
    }

    private MerchantUpdateDTO fileValidation(MultipartFile file, String entityId, String initiativeId, String acquirerId) {
        if (file.isEmpty()) {
            log.info("[UPLOAD_FILE_MERCHANT] - Initiative: {}. File is empty", initiativeId);
            auditUtilities.logUploadMerchantKO(initiativeId, entityId, file.getName(), "File is empty");
            return toMerchantUpdateKO(MerchantConstants.Status.KOkeyMessage.INVALID_FILE_EMPTY, null);
        }
        if (!(MerchantConstants.CONTENT_TYPE.equals(file.getContentType()))) {
            log.info("[UPLOAD_FILE_MERCHANT] - Initiative: {}. ContentType not accepted: {}", initiativeId, file.getContentType());
            auditUtilities.logUploadMerchantKO(initiativeId, entityId, file.getName(), "ContentType not accepted");
            return toMerchantUpdateKO(MerchantConstants.Status.KOkeyMessage.INVALID_FILE_FORMAT, null);
        }
        List<MerchantFile> merchantFileList = merchantFileRepository.findByFileNameAndInitiativeId(file.getOriginalFilename(), initiativeId);
        if (!merchantFileList.isEmpty()) {
            log.info("[UPLOAD_FILE_MERCHANT] - Initiative: {}. File name already used: {}", initiativeId, file.getOriginalFilename());
            auditUtilities.logUploadMerchantKO(initiativeId, entityId, file.getName(), "File name already used");
            return toMerchantUpdateKO(MerchantConstants.Status.KOkeyMessage.INVALID_FILE_NAME, null);
        }

        int lineNumber = 1;

        try {
            BufferedReader br = new BufferedReader(new InputStreamReader(file.getInputStream()));
            List<String> lines = br.lines().skip(1).toList();
            for (String line : lines) {
                lineNumber++;

                String[] splitStr = line.split(COMMA, -1);

                List<String> controlString = new ArrayList<>(List.of(Arrays.copyOfRange(splitStr, 0, FISCAL_CODE_INDEX)));
                controlString.add(splitStr[IBAN_INDEX]);

                if (controlString.stream().anyMatch(StringUtils::isBlank)) {
                    log.info("[UPLOAD_FILE_MERCHANT] - Initiative: {}. Missing required fields", initiativeId);
                    auditUtilities.logUploadMerchantKO(initiativeId, entityId, file.getName(), "Missing required fields");
                    return toMerchantUpdateKO(MerchantConstants.Status.KOkeyMessage.MISSING_REQUIRED_FIELDS, lineNumber);
                }

                if (!splitStr[ACQUIRER_INDEX].equals(acquirerId)) {
                    log.info("[UPLOAD_FILE_MERCHANT] - Initiative: {}. Invalid acquirer Id: {}", initiativeId, splitStr[ACQUIRER_INDEX]);
                    auditUtilities.logUploadMerchantKO(initiativeId, entityId, file.getName(), "Invalid acquirer Id");
                    return toMerchantUpdateKO(MerchantConstants.Status.KOkeyMessage.INVALID_FILE_ACQUIRER_WRONG, lineNumber);
                }

                if (!splitStr[FISCAL_CODE_INDEX].matches(FISCAL_CODE_STRUCTURE_REGEX)) {
                    log.info("[UPLOAD_FILE_MERCHANT] - Initiative: {}. Invalid fiscal code: {}", initiativeId, splitStr[FISCAL_CODE_INDEX]);
                    auditUtilities.logUploadMerchantKO(initiativeId, entityId, file.getName(), "Invalid fiscal code");
                    return toMerchantUpdateKO(MerchantConstants.Status.KOkeyMessage.INVALID_FILE_CF_WRONG, lineNumber);
                }

                if (!splitStr[IBAN_INDEX].matches(IBAN_STRUCTURE_REGEX)) {
                    log.info("[UPLOAD_FILE_MERCHANT] - Initiative: {}. Invalid iban: {}", initiativeId, splitStr[IBAN_INDEX]);
                    auditUtilities.logUploadMerchantKO(initiativeId, entityId, file.getName(), "Invalid iban");
                    return toMerchantUpdateKO(MerchantConstants.Status.KOkeyMessage.INVALID_FILE_IBAN_WRONG, lineNumber);
                }

                if (!splitStr[EMAIL_INDEX].matches(EMAIL_STRUCTURE_REGEX)) {
                    log.info("[UPLOAD_FILE_MERCHANT] - Initiative: {}. Invalid certified email: {}", initiativeId, splitStr[EMAIL_INDEX]);
                    auditUtilities.logUploadMerchantKO(initiativeId, entityId, file.getName(), "Invalid certified email");
                    return toMerchantUpdateKO(MerchantConstants.Status.KOkeyMessage.INVALID_FILE_EMAIL_WRONG, lineNumber);
                }
            }
            br.close();
        } catch (Exception e) {
            log.error("[UPLOAD_FILE_MERCHANT] - Generic Error: {}", e.getMessage());
            auditUtilities.logUploadMerchantKO(initiativeId, entityId, file.getName(), e.getMessage());
            throw new FileOperationException(
                    ExceptionMessage.CSV_READING_ERROR, e);
        }
        log.info("[UPLOAD_FILE_MERCHANT] - Initiative: {}. Merchants file {} validated", initiativeId, file.getOriginalFilename());
        auditUtilities.logValidationMerchantOK(initiativeId, entityId, file.getName());
        return MerchantUpdateDTO.builder()
                .status(MerchantConstants.Status.VALIDATED)
                .elabTimeStamp(LocalDateTime.now(ZONEID)).build();
    }


    public void storeMerchantFile(String entityId, String initiativeId, MultipartFile file, String organizationUserId) {
        long startTime = System.currentTimeMillis();
        try {
            log.info("[UPLOAD_FILE_MERCHANT] - Initiative: {}. Merchants file {} sent to storage", initiativeId, file.getOriginalFilename());
            InputStream inputStreamFile = file.getInputStream();
            merchantFileStorageConnector.uploadMerchantFile(inputStreamFile, String.format(MerchantConstants.MERCHANT_FILE_PATH_TEMPLATE, entityId, initiativeId, file.getOriginalFilename()), file.getContentType());
            saveMerchantFile(file.getOriginalFilename(), entityId, initiativeId, organizationUserId, MerchantConstants.Status.ON_EVALUATION);
            Utilities.performanceLog(startTime, "STORE_MERCHANT_FILE");
        } catch (Exception e) {
            log.info("[UPLOAD_FILE_MERCHANT] - Initiative: {}. Merchants file {} storage failed", initiativeId, file.getOriginalFilename());
            auditUtilities.logUploadMerchantKO(initiativeId, entityId, file.getOriginalFilename(), "Error during file storage");
            saveMerchantFile(file.getOriginalFilename(), entityId, initiativeId, organizationUserId, MerchantConstants.Status.STORAGE_KO);
            Utilities.performanceLog(startTime, "STORE_MERCHANT_FILE");
            throw new FileOperationException(
                    ExceptionMessage.STORAGE_ERROR, e);
        }
    }

    private void saveMerchantFile(String fileName, String organizationId, String initiativeId, String organizationUserId, String status) {
        MerchantFile merchantFile =
                MerchantFile.builder()
                        .fileName(fileName)
                        .initiativeId(initiativeId)
                        .entityId(organizationId)
                        .organizationUserId(organizationUserId)
                        .status(status)
                        .uploadDate(LocalDateTime.now(ZONEID))
                        .enabled(true).build();

        merchantFileRepository.save(merchantFile);
    }

    @Override
    protected void onError(Message<String> message, Throwable e) {
        merchantErrorNotifierService.notifyMerchantFileUpload(message,
                "[MERCHANT_UPLOAD_FILE] An error occurred uploading the merchant file", true, e);
    }

    @Override
    protected ObjectReader getObjectReader() {
        return this.objectReader;
    }

    @Override
    protected void onDeserializationError(Message<String> message, Throwable e) {
        merchantErrorNotifierService.notifyMerchantFileUpload(message, "[MERCHANT_UPLOAD_FILE] Unexpected JSON", true, e);
    }

    @Override
    public void execute(List<StorageEventDTO> storageEventDTOList, Message<String> message) {
        log.info("[SAVE_MERCHANTS] - Saving merchants started");
        StorageEventDTO storageEventDTO = storageEventDTOList.stream().findFirst().orElse(null);
        if (storageEventDTO != null && StringUtils.isNotBlank(storageEventDTO.getSubject())) {
            String[] subjectPathSplit = storageEventDTO.getSubject().split("/");
            if (MERCHANT.equals(subjectPathSplit[4]) && subjectPathSplit.length == 9) {
                String fileName = subjectPathSplit[8];
                String entityId = subjectPathSplit[6];
                String initiativeId = subjectPathSplit[7];
                ByteArrayOutputStream downloadedMerchantFile = downloadMerchantFile(fileName, entityId, initiativeId);
                if(saveMerchants(downloadedMerchantFile, fileName, entityId, initiativeId)) {
                    merchantFileRepository.setMerchantFileStatus(initiativeId, fileName, MerchantConstants.Status.PROCESSED);
                    log.info("[SAVE_MERCHANTS] - Initiative: {} - file {}. Saving merchants completed", initiativeId, fileName);
                    auditUtilities.logSavingMerchantsOK(initiativeId, entityId, fileName);
                }
            }
        }
    }

    private ByteArrayOutputStream downloadMerchantFile(String fileName, String organizationId, String initiativeId) {
        long startTime = System.currentTimeMillis();
        try {
            log.info("[SAVE_MERCHANTS] - Initiative: {}. Downloading merchants file {}", initiativeId, fileName);
            String fileNamePath = String.format(MerchantConstants.MERCHANT_FILE_PATH_TEMPLATE, organizationId, initiativeId, fileName);
            ByteArrayOutputStream merchantFile = merchantFileStorageConnector.downloadMerchantFile(fileNamePath);
            Utilities.performanceLog(startTime, "DOWNLOAD_MERCHANT_FILE");
            return merchantFile;
        } catch (Exception e) {
            log.info("[SAVE_MERCHANTS] - Initiative: {}. Merchants file {} download failed", initiativeId, fileName);
            auditUtilities.logUploadMerchantKO(initiativeId, organizationId, fileName, e.getMessage());
            merchantFileRepository.setMerchantFileStatus(initiativeId, fileName, MerchantConstants.Status.DOWNLOAD_KO);
            Utilities.performanceLog(startTime, "DOWNLOAD_MERCHANT_FILE");
            throw new FileOperationException(
                    ExceptionMessage.DOWNLOAD_ERROR, e);
        }
    }

    private boolean saveMerchants(ByteArrayOutputStream byteFile, String fileName, String entityId, String initiativeId) {
        long startTime = System.currentTimeMillis();

        InitiativeDTO initiativeDTO = getInitiativeInfo(initiativeId);
        if (initiativeDTO == null) {
            log.error("[INITIATIVE REST CONNECTOR] - Initiative not found {}", initiativeId);
            merchantFileRepository.setMerchantFileStatus(initiativeId, fileName, MerchantConstants.Status.INITIATIVE_NOT_FOUND);
            return false;
        }

        log.info("[SAVE_MERCHANTS] - Initiative: {} - file {}. Saving merchants", initiativeId, fileName);
        try (byteFile;
             BufferedReader br = new BufferedReader(new InputStreamReader(new ByteArrayInputStream(byteFile.toByteArray())))) {

            Set<Integer> blockedRows = Boolean.TRUE.equals(initiativeDTO.getMerchantsBlacklist())
                    ? findBlacklistedRows(byteFile, initiativeId) : Set.of();

            br.readLine(); // CSV header
            int rowNumber = 1;
            int savedRows = 0;
            String line;
            while ((line = br.readLine()) != null) {
                if (!blockedRows.contains(++rowNumber)) {
                    saveMerchantRow(line.split(COMMA), initiativeDTO, initiativeId);
                    savedRows++;
                }
            }

            if (!blockedRows.isEmpty()) {
                recordBlacklistRejections(initiativeId, entityId, fileName, blockedRows, savedRows);
                return false;
            }
            return true;
        } catch (Exception e) {
            log.error("[SAVE_MERCHANTS] - Initiative: {} - file: {}. Merchants saving failed:", initiativeId, fileName, e);
            merchantFileRepository.setMerchantFileStatus(initiativeId, fileName, MerchantConstants.Status.MERCHANT_SAVING_KO);
            auditUtilities.logUploadMerchantKO(initiativeId, entityId, fileName, e.getMessage());
            throw new FileOperationException(ExceptionMessage.MERCHANT_SAVING_ERROR, e);
        } finally {
            Utilities.performanceLog(startTime, "SAVE_MERCHANTS");
        }
    }

    private Set<Integer> findBlacklistedRows(ByteArrayOutputStream byteFile, String initiativeId) throws IOException {
        Set<Integer> blockedRows = new LinkedHashSet<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new ByteArrayInputStream(byteFile.toByteArray())))) {
            reader.readLine(); // CSV header
            int rowNumber = 1;
            String line;
            while ((line = reader.readLine()) != null) {
                rowNumber++;
                String[] fields = line.split(COMMA);
                Merchant merchant = findOrCreateMerchant(fields);
                boolean alreadyAdhered = merchant.getInitiativeList() != null
                        && merchant.getInitiativeList().stream().anyMatch(i -> initiativeId.equals(i.getInitiativeId()));
                if (!alreadyAdhered) {
                    try {
                        checkBlacklist(initiativeId, merchant, fields[VAT_INDEX]);
                    } catch (MerchantBlacklistDeniedException e) {
                        blockedRows.add(rowNumber);
                    }
                }
            }
        }
        return blockedRows;
    }

    private void recordBlacklistRejections(String initiativeId, String entityId, String fileName,
                                           Set<Integer> blockedRows, int savedRows) {
        String status = savedRows == 0 ? MerchantConstants.Status.MERCHANT_SAVING_KO
                : MerchantConstants.Status.PARTIALLY_PROCESSED;
        merchantFileRepository.setMerchantFileStatus(initiativeId, fileName, status);
        auditUtilities.logUploadMerchantKO(initiativeId, entityId, fileName,
                MerchantConstants.ExceptionCode.MERCHANT_ADHESION_NOT_ALLOWED_BLACKLIST + " rows=" + blockedRows);
    }

    private void saveMerchantRow(String[] fields, InitiativeDTO initiativeDTO, String initiativeId) {
        Merchant merchant = findOrCreateMerchant(fields);
        if (merchant.getInitiativeList() == null) {
            merchant.setInitiativeList(new ArrayList<>());
        }
        if (merchant.getInitiativeList().stream().noneMatch(i -> i.getInitiativeId().equals(initiativeId))) {
            merchant.getInitiativeList().add(createMerchantInitiative(initiativeDTO));
        }
        if (!fields[IBAN_INDEX].equals(merchant.getIban())) {
            merchant.setBusinessName(fields[BUSINESS_NAME_INDEX]);
            merchant.setLegalOfficeAddress(fields[LEGAL_OFFICE_ADDRESS_INDEX]);
            merchant.setLegalOfficeMunicipality(fields[LEGAL_OFFICE_MUNICIPALITY_INDEX]);
            merchant.setLegalOfficeProvince(fields[LEGAL_OFFICE_PROVINCE_INDEX]);
            merchant.setLegalOfficeZipCode(fields[LEGAL_OFFICE_ZIP_INDEX]);
            merchant.setCertifiedEmail(fields[EMAIL_INDEX]);
            merchant.setVatNumber(fields[VAT_INDEX]);
            merchant.setIban(fields[IBAN_INDEX]);
            merchant.setEnabled(true);
        }
        merchant.setUpdateDate(LocalDateTime.now(ZONEID));
        merchantRepository.save(merchant);
        initializeMerchantStatistics(initiativeId, merchant.getMerchantId());
    }

    private Merchant findOrCreateMerchant(String[] fields) {
        return merchantRepository.findByFiscalCodeAndAcquirerId(fields[FISCAL_CODE_INDEX], fields[ACQUIRER_INDEX])
                .orElseGet(() -> createNewMerchant(fields));
    }

    private void checkBlacklist(String initiativeId, Merchant merchant, String uploadedVatNumber) {
        merchantBlacklistService.checkAdhesion(initiativeId, merchant.getFiscalCode(), merchant.getVatNumber());
        if (!Objects.equals(merchant.getVatNumber(), uploadedVatNumber)) {
            merchantBlacklistService.checkAdhesion(initiativeId, merchant.getFiscalCode(), uploadedVatNumber);
        }
    }

    private InitiativeDTO getInitiativeInfo(String initiativeId) {
        InitiativeDTO initiativeDTO;
        try {
            initiativeDTO = initiativeRestConnector.getInitiativeDetail(initiativeId);
        } catch (Exception e) {
            log.error("[INITIATIVE REST CONNECTOR] - General exception: {}", e.getMessage());
            throw new InitiativeInvocationException(ExceptionMessage.INITIATIVE_CONNECTOR_ERROR);
        }
        return initiativeDTO;
    }

    private Merchant createNewMerchant(String[] splitStr) {
        return Merchant.builder()
                .merchantId(Utilities.toUUID(splitStr[FISCAL_CODE_INDEX].concat("_").concat(splitStr[ACQUIRER_INDEX])))
                .acquirerId(splitStr[ACQUIRER_INDEX])
                .businessName(splitStr[BUSINESS_NAME_INDEX])
                .legalOfficeAddress(splitStr[LEGAL_OFFICE_ADDRESS_INDEX])
                .legalOfficeMunicipality(splitStr[LEGAL_OFFICE_MUNICIPALITY_INDEX])
                .legalOfficeProvince(splitStr[LEGAL_OFFICE_PROVINCE_INDEX])
                .legalOfficeZipCode(splitStr[LEGAL_OFFICE_ZIP_INDEX])
                .certifiedEmail(splitStr[EMAIL_INDEX])
                .fiscalCode(splitStr[FISCAL_CODE_INDEX])
                .vatNumber(splitStr[VAT_INDEX])
                .iban(splitStr[IBAN_INDEX])
                .initiativeList(new ArrayList<>())
                .enabled(true)
                .build();
    }

    private Initiative createMerchantInitiative(InitiativeDTO initiativeDTO) {
        return Initiative.builder()
                .initiativeId(initiativeDTO.getInitiativeId())
                .initiativeName(initiativeDTO.getInitiativeName())
                .organizationId(initiativeDTO.getOrganizationId())
                .organizationName(initiativeDTO.getOrganizationName())
                .serviceId(initiativeDTO.getAdditionalInfo().getServiceId())
                .startDate(initiativeDTO.getGeneral().getStartDate())
                .endDate(initiativeDTO.getGeneral().getEndDate())
                .status(initiativeDTO.getStatus())
                .merchantStatus("UPLOADED")
                .creationDate(LocalDateTime.now(ZONEID))
                .updateDate(LocalDateTime.now(ZONEID))
                .enabled(true).build();
    }

    private MerchantUpdateDTO toMerchantUpdateKO(String errorKey, Integer errorRow) {
        return MerchantUpdateDTO.builder()
                .status(MerchantConstants.Status.KO)
                .errorKey(errorKey)
                .errorRow(errorRow)
                .elabTimeStamp(LocalDateTime.now(ZONEID)).build();
    }

    private void initializeMerchantStatistics(String initiativeId, String merchantId) {
        QueueCommandOperationDTO createMerchantStatistics = QueueCommandOperationDTO.builder()
                .entityId(initiativeId.concat("_").concat(merchantId))
                .operationType(MerchantConstants.OPERATION_TYPE_CREATE_MERCHANT_STATISTICS)
                .operationTime(LocalDateTime.now(ZONEID))
                .build();
        if (!commandsProducer.sendCommand(createMerchantStatistics)) {
            log.error("[CREATE_MERCHANT_STATISTICS] - Initiative: {}. Something went wrong while sending the message on Commands Queue", initiativeId);
        }
    }
}
