/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.hl7.handlers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import ca.uhn.hl7v2.HL7Exception;
import ca.uhn.hl7v2.util.Terser;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.test.hl7.HostileHl7Xml;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * {@link PhsStarHandler#init(String)} is the only production code that hands text to HAPI's XML
 * parser, through {@code GenericParser}, and it is reached by a PHS/STAR lab upload (issue #5414).
 * A message that declares a document type must be refused before it is parsed and before the
 * handler touches any record; ordinary pipe and XML messages must still be read.
 */
@Tag("unit")
@Tag("security")
@Tag("hl7")
@DisplayName("PhsStarHandler XML boundary")
class PhsStarHandlerXmlBoundaryUnitTest extends CarlosUnitTestBase {

    private HostileHl7Xml hostile;
    private DemographicDao demographicDao;
    private OscarAppointmentDao appointmentDao;
    private AppointmentArchiveDao appointmentArchiveDao;
    private ProviderDao providerDao;
    private ProgramDao programDao;
    private AdmissionDao admissionDao;
    private PhsStarHandler handler;

    @BeforeEach
    void setUp() throws Exception {
        hostile = HostileHl7Xml.start();
        demographicDao = createAndRegisterMock(DemographicDao.class);
        appointmentDao = createAndRegisterMock(OscarAppointmentDao.class);
        appointmentArchiveDao = createAndRegisterMock(AppointmentArchiveDao.class);
        providerDao = createAndRegisterMock(ProviderDao.class);
        programDao = createAndRegisterMock(ProgramDao.class);
        admissionDao = createAndRegisterMock(AdmissionDao.class);
        handler = new PhsStarHandler(demographicDao, appointmentDao, appointmentArchiveDao, providerDao, programDao,
                org.mockito.Mockito.mock(org.springframework.transaction.PlatformTransactionManager.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DemographicExtDao.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DemographicExtArchiveDao.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao.class));
    }

    @AfterEach
    void tearDown() throws Exception {
        hostile.close();
    }

    private void assertNoRecordTouched() {
        verifyNoInteractions(demographicDao, appointmentDao, appointmentArchiveDao, providerDao, programDao,
                admissionDao);
    }

    @Test
    @DisplayName("should refuse a message with an external file entity before parsing it")
    void shouldRefuseMessage_withExternalFileEntity() throws Exception {
        String message = hostile.externalFileEntity();
        assertThatThrownBy(() -> handler.init(message))
                .isInstanceOf(HL7Exception.class).hasMessageContaining("document type");
        assertThat(handler.msg).isNull();
        assertNoRecordTouched();
    }

    @Test
    @DisplayName("should refuse a message that points at an external DTD without calling out")
    void shouldRefuseMessage_withExternalDtd() throws Exception {
        String message = hostile.externalDtd();
        assertThatThrownBy(() -> handler.init(message))
                .isInstanceOf(HL7Exception.class).hasMessageContaining("document type");
        assertThat(hostile.requestCount()).isZero();
        assertNoRecordTouched();
    }

    @Test
    @DisplayName("should refuse a message that expands entities exponentially")
    void shouldRefuseMessage_withEntityExpansion() throws Exception {
        String message = hostile.internalEntityExpansion(9);
        assertThatThrownBy(() -> handler.init(message))
                .isInstanceOf(HL7Exception.class).hasMessageContaining("document type");
        assertNoRecordTouched();
    }

    @Test
    void shouldAuditTheDischargeEventWithoutCopyingItsPatientMessage() throws Exception {
        PhsStarHandler incoming = spy(handler);
        doReturn(731).when(incoming).doKeyMatching(anyMap());
        doNothing().when(incoming).updateAppointmentStatus("E");
        LoggedInInfo actor = new LoggedInInfo();
        actor.setLoggedInProvider(new Provider("999998"));
        String control = "FAKE-CTRL-123";
        String message = "MSH|^~\\&|TEST|CLINIC|CARLOS|CLINIC|202610011000||ADT^A03|"
                + control + "|P|2.3\rEVN|A03|202610011000\rPID|1||TEST-731^^^TEST^MR||Synthetic^Patient\rPV1|1|I\r";

        incoming.init(message, actor, "127.0.0.1");

        logActionMock.verify(() -> LogAction.addLog("999998", "incoming_hl7", "ADT^A03",
                control, "127.0.0.1", "731", null));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    @DisplayName("should still read a well-formed HL7 v2 XML message")
    void shouldReadMessage_whenXmlIsWellFormed() throws Exception {
        handler.init(hostile.validXml());
        assertThat(handler.msg).isNotNull();
        assertThat(new Terser(handler.msg).get("/MSH-9-1")).isEqualTo("ADT");
        assertThat(new Terser(handler.msg).get("/PID-5-1")).isEqualTo(HostileHl7Xml.FAMILY_NAME);
    }

    @Test
    @DisplayName("should still read a pipe-delimited message as the uploader supplies it, one segment per line")
    void shouldReadMessage_whenPipeDelimited() throws Exception {
        handler.init(hostile.validPipe().replace('\r', '\n'));
        assertThat(handler.msg).isNotNull();
        assertThat(new Terser(handler.msg).get("/PID-5-1")).isEqualTo(HostileHl7Xml.FAMILY_NAME);
    }
    @Test
    void shouldReadStructuredAndUnformattedXtn_onThePatientHandler() throws Exception {
        handler.init(hostile.validPipe());
        var terser = new Terser(handler.msg);
        terser.set("/PID-13-1", "");
        terser.set("/PID-13-5", "1");
        terser.set("/PID-13-6", "416");
        terser.set("/PID-13-7", "5550100");
        terser.set("/PID-13-8", "22");
        terser.set("/PID-14-1", "");
        terser.set("/PID-14-12", "416-555-0101");
        assertThat(handler.getPhone()).isEqualTo("+1 416 5550100 x22");
        assertThat(handler.getBusinessPhone()).isEqualTo("416-555-0101");
        terser.set("/PID-14-12", "");
        assertThat(handler.getBusinessPhone()).isEmpty();
    }

    @Test
    void shouldPersistStructuredStaffPhonesAndTheFourthRepetition() throws Exception {
        var tx = org.mockito.Mockito.mock(org.springframework.transaction.PlatformTransactionManager.class);
        org.mockito.Mockito.when(tx.getTransaction(org.mockito.ArgumentMatchers.any()))
                .thenReturn(new org.springframework.transaction.support.SimpleTransactionStatus());
        var dao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao.class);
        var existing = new io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist(41);
        existing.setFaxNumber("416-555-0100");
        org.mockito.Mockito.when(dao.getByReferralNo("DUMMY")).thenReturn(existing);
        org.springframework.test.util.ReflectionTestUtils.setField(handler, "transactionManager", tx);
        org.springframework.test.util.ReflectionTestUtils.setField(handler, "professionalSpecialistDao", dao);
        var message = new ca.uhn.hl7v2.model.v25.message.MFN_M02();
        handler.t = new Terser(message);
        handler.t.set("/MF_STAFF/MFE-1", "MUP");
        handler.t.set("/MF_STAFF/MFE-4-1", "DUMMY");
        for (int i = 0; i < 4; i++) handler.t.set("/MF_STAFF/STF-10(" + i + ")-2", "WPN");
        String phone = "/MF_STAFF/STF-10(0)-";
        handler.t.set(phone + "3", "PH");
        handler.t.set(phone + "5", "1");
        handler.t.set(phone + "6", "604");
        handler.t.set(phone + "7", "5550123");
        handler.t.set(phone + "8", "22");
        handler.t.set("/MF_STAFF/STF-10(3)-3", "FX");
        handler.t.set("/MF_STAFF/STF-10(3)-12", "604-555-0124");
        handler.handleStaffMasterFile();
        org.mockito.Mockito.verify(dao).merge(existing);
        org.mockito.Mockito.verify(tx).commit(org.mockito.ArgumentMatchers.any());
        assertThat(existing.phoneNumberAsNumber().stored()).isEqualTo("+16045550123;ext=22");
        assertThat(existing.faxNumberAsNumber().stored()).isEqualTo("+16045550124");
    }

    @Test
    void shouldOmitTheIdentifier_whenMultipleChartsMatch() {
        var id = new io.github.carlos_emr.carlos.integration.hl7.model.PatientId("synthetic-id", "unit", "MR");
        var duplicate = new io.github.carlos_emr.carlos.commn.model.Demographic();
        org.mockito.Mockito.when(demographicDao.getClientsByChartNo("synthetic-id"))
                .thenReturn(java.util.List.of(duplicate, duplicate));
        assertThatThrownBy(() -> handler.doKeyMatching(java.util.Map.of("MR", id)))
                .isInstanceOf(ca.uhn.hl7v2.HL7Exception.class).hasMessageNotContaining("synthetic-id");
        assertThat(handler.convertToDate("bad-date")).isNull();
    }

    @Test
    void shouldRejectAnUnconfiguredRoot_beforeReadingTheMessage(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir)
            throws Exception {
        var source = java.nio.file.Files.createFile(dir.resolve("in.hl7"));
        var cleaned = new java.util.concurrent.atomic.AtomicInteger();
        try (var reader = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.lab.ca.all.util.LabFileText.class);
                var properties = org.mockito.Mockito.mockStatic(io.github.carlos_emr.CarlosProperties.class)) {
            var config = org.mockito.Mockito.mock(io.github.carlos_emr.CarlosProperties.class);
            properties.when(io.github.carlos_emr.CarlosProperties::getInstance).thenReturn(config);
            org.mockito.Mockito.when(config.getProperty("DOCUMENT_DIR")).thenReturn("  ");
            var uploader = new io.github.carlos_emr.carlos.integration.hl7.handlers.upload.PhsStarHandler() {
                @Override
                protected void cleanUpload(io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader messageUploader, int fileId) {
                    cleaned.set(fileId);
                }
            };
            var factory = org.mockito.Mockito.mock(PhsStarHandlerFactory.class);
            org.mockito.Mockito.when(factory.create()).thenReturn(handler);
            assertThatThrownBy(() -> uploader.parse(null, "unit", source.toString(), 17, "127.0.0.1",
                    org.mockito.Mockito.mock(io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader.class),
                    null, factory))
                    .isInstanceOf(SecurityException.class);
            reader.verifyNoInteractions();
            assertThat(cleaned.get()).isEqualTo(17);
            assertNoRecordTouched();
        }
    }

    @Test
    void shouldKeepAccentedNames_forFilesInLatin1AndUtf8(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir)
            throws Exception {
        String message = "MSH|^~\\&|TEST|CLINIC|CARLOS|CLINIC|202610011000||ADT^A03|FAKE-1|P|2.3||||||8859/1\n"
                + "PID|1||TEST-731^^^TEST^MR||FAKEH\u00c9BERT^REN\u00c9E\n";
        for (String written : java.util.List.of("windows-1252", "UTF-8")) {
            var source = java.nio.file.Files.writeString(dir.resolve("in.hl7"), message.replace("\n", "\r\n"),
                    java.nio.charset.Charset.forName(written));
            var created = org.mockito.Mockito.mock(PhsStarHandler.class);
            var factory = org.mockito.Mockito.mock(PhsStarHandlerFactory.class);
            org.mockito.Mockito.when(factory.create()).thenReturn(created);
            try (var properties = org.mockito.Mockito.mockStatic(io.github.carlos_emr.CarlosProperties.class)) {
                var config = org.mockito.Mockito.mock(io.github.carlos_emr.CarlosProperties.class);
                properties.when(io.github.carlos_emr.CarlosProperties::getInstance).thenReturn(config);
                org.mockito.Mockito.when(config.getProperty("DOCUMENT_DIR")).thenReturn(dir.toString());

                assertThat(new io.github.carlos_emr.carlos.integration.hl7.handlers.upload.PhsStarHandler()
                        .parse(null, "unit", source.toString(), 17, "127.0.0.1",
                                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader.class),
                                null, factory)).isEqualTo("success");

                org.mockito.Mockito.verify(created).init(message, null, "127.0.0.1");
            }
        }
    }
}
