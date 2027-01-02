/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.LabRoutingLookupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.commn.dao.utils.AuthUtils;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.integration.hl7.handlers.PhsStarHandlerFactory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RepeatedLabReport;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.OscarAuditLogger;
import io.github.carlos_emr.carlos.webserv.LabUploadWs;
import jakarta.servlet.http.HttpServletRequest;
import java.io.File;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Sends Excelleris files of a clinic outside Ontario through the SOAP upload method, with the real
 * readers and the database behind it.
 *
 * @since 2026-12-25
 */
@Tag("integration")
@Tag("lab")
@Tag("upload")
class SoapExcellerisUploadIntegrationTest extends LabUploadPageTestBase {
    private static final String REPORT = "MSH|^~\\&|PATHL7|LIFELABS|CARLOS|TEST|20260310080000||ORU^R01|FAKE1|P|2.3\r"
            + "PID||9999999999|||FAKE^SOAPUPLOAD||19800102|F\r"
            + "ORC|RE||26-900000001-CH-1|||||||||99999^FAKE^DOCTOR\r"
            + "OBR|1||26-900000001-CH-1|CH^Chemistry||20260310073200|20260310073200|||||||20260310073200||99999^FAKE^DOCTOR"
            + "||||||20260310080000||CHEM1|F|||99999^FAKE^DOCTOR\r"
            + "OBX|1|NM|2823-3^Potassium||6.4|mmol/L|3.5-5.0|H|||F|||20260310080000\r";

    private String originalRegion;

    @BeforeEach
    void beOutsideOntario() {
        originalRegion = CarlosProperties.getInstance().getProperty("billregion");
        CarlosProperties.getInstance().setProperty("billregion", "BC");
        // The method puts its files in "<DOCUMENT_DIR>labs", so the setting ends in a separator as on a server.
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir + File.separator);
    }

    @AfterEach
    void restoreRegion() {
        if (originalRegion == null) CarlosProperties.getInstance().remove("billregion");
        else CarlosProperties.getInstance().setProperty("billregion", originalRegion);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "<HL7Messages><Message MsgID=\"1\"><![CDATA[%s]]></Message></HL7Messages>",
            "<HL7Messages>\n  <Message MsgID=\"1\">\n    <![CDATA[%s]]>\n  </Message>\n</HL7Messages>"})
    void shouldStoreTheReport_forExcellerisXml(String envelope) throws Exception {
        assertStoredAsPathl7(envelope.formatted(REPORT));
    }

    @Test
    void shouldStoreTheReport_forEscapedLineEnds() throws Exception {
        String escaped = REPORT.replace("&", "&amp;").replace("\r", "&#13;");
        assertStoredAsPathl7("<HL7Messages><Message MsgID=\"1\">" + escaped + "</Message></HL7Messages>");
    }

    @Test
    void shouldRefuseTheFile_whenItHoldsNoMessage() throws Exception {
        for (int attempt = 1; attempt <= 2; attempt++) {
            JsonNode reply = send("<HL7Messages>\n</HL7Messages>");
            assertThat(reply.path("success").asInt(-1)).as("attempt %d", attempt).isZero();
            assertThat(reply.path("message").asText()).as("the reason, not \"already uploaded\", on attempt %d", attempt)
                    .isEqualTo("Invalid PATHL7 message envelope.");
            assertThat(recordedFiles()).isZero();
        }
    }

    private void assertStoredAsPathl7(String file) throws Exception {
        assertThat(send(file).path("success").asInt(-1)).isEqualTo(1);
        assertThat(storedMessages()).singleElement().satisfies(message -> {
            assertThat(message.getType()).isEqualTo("PATHL7");
            Hl7TextInfo info = tx.execute(status -> em.createQuery(
                            "select i from Hl7TextInfo i where i.labNumber = :lab", Hl7TextInfo.class)
                    .setParameter("lab", message.getId()).getSingleResult());
            assertThat(info.getLastName()).isEqualTo("FAKE");
            assertThat(info.getHealthNumber()).isEqualTo("9999999999");
            assertThat(info.getAccessionNumber()).isEqualTo("26-900000001");
            assertThat(info.getResultStatus()).as("the high potassium is marked abnormal").isEqualTo("A");
        });
    }

    private JsonNode send(String file) throws Exception {
        MockHttpServletRequest soapRequest = new MockHttpServletRequest("POST", "/ws/LabUploadService");
        LoggedInInfo.setLoggedInInfoIntoRequest(soapRequest, AuthUtils.initLoginContext());
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(LoggedInInfo.class), any(), any(), (String) any())).thenReturn(true);
        class Service extends LabUploadWs {
            @Override
            protected HttpServletRequest getHttpServletRequest() {
                return soapRequest;
            }

            @Override
            protected SecurityInfoManager getSecurityInfoManager() {
                return security;
            }
        }
        PlatformTransactionManager transactionManager = applicationContext.getBean(PlatformTransactionManager.class);
        FileUploadCheckDao fileUploadCheckDao = applicationContext.getBean(FileUploadCheckDao.class);
        OscarAuditLogger auditLogger = auditLogger();
        MessageUploader messageUploader = new MessageUploader(
                applicationContext.getBean(PatientLabRoutingDao.class),
                applicationContext.getBean(ProviderLabRoutingDao.class),
                applicationContext.getBean(RecycleBinDao.class),
                applicationContext.getBean(Hl7TextInfoDao.class),
                applicationContext.getBean(Hl7TextMessageDao.class),
                applicationContext.getBean(MeasurementsExtDao.class),
                applicationContext.getBean(MeasurementDao.class),
                fileUploadCheckDao,
                applicationContext.getBean(DemographicManager.class),
                applicationContext.getBean(DemographicMergedDao.class),
                applicationContext.getBean(MrpRoutingService.class),
                applicationContext.getBean(ProviderDao.class),
                applicationContext.getBean(LabRoutingLookupDao.class),
                transactionManager,
                auditLogger);
        RepeatedLabReport repeatedLabReport = new RepeatedLabReport(
                applicationContext.getBean(Hl7TextMessageDao.class),
                applicationContext.getBean(Hl7TextInfoDao.class),
                auditLogger);
        PhsStarHandlerFactory phsStarHandlerFactory = new PhsStarHandlerFactory(
                applicationContext.getBean(DemographicDao.class),
                applicationContext.getBean(OscarAppointmentDao.class),
                applicationContext.getBean(AppointmentArchiveDao.class),
                applicationContext.getBean(ProviderDao.class),
                applicationContext.getBean(ProgramDao.class),
                transactionManager,
                applicationContext.getBean(DemographicExtDao.class),
                applicationContext.getBean(DemographicArchiveDao.class),
                applicationContext.getBean(DemographicExtArchiveDao.class),
                applicationContext.getBean(ProfessionalSpecialistDao.class),
                applicationContext.getBean(PhoneOriginalDao.class),
                applicationContext.getBean(ProviderPreferenceDao.class));
        Service service = new Service();
        service.setTransactionManager(transactionManager);
        service.setFileUploadCheckDao(fileUploadCheckDao);
        service.setMessageUploader(messageUploader);
        service.setRepeatedLabReport(repeatedLabReport);
        service.setPhsStarHandlerFactory(phsStarHandlerFactory);
        return new ObjectMapper().readTree(service.uploadExcelleris(fileName, file, "0"));
    }
}
