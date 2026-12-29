/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
package io.github.carlos_emr.carlos.oscarLab.ca.all.upload.handlers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.DefaultHandler;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for {@link DefaultHandler} path-validation and XML leaf extraction behaviour.
 *
 * <p>Lab filenames can carry patient-identifying text, so a rejected path must not
 * be echoed back in the thrown message where it would reach logs or a response.
 *
 * @since 2026-06-01
 */
@Tag("unit")
@Tag("lab")
@DisplayName("DefaultHandler unit tests")
class DefaultHandlerUnitTest extends CarlosUnitTestBase {

    @BeforeEach
    void setUpMessageUploaderBeans() {
        registerMock(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class));
        registerMock(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class));
        registerMock(RecycleBinDao.class, mock(RecycleBinDao.class));
        registerMock(Hl7TextInfoDao.class, mock(Hl7TextInfoDao.class));
        registerMock(Hl7TextMessageDao.class, mock(Hl7TextMessageDao.class));
        registerMock(MeasurementsExtDao.class, mock(MeasurementsExtDao.class));
        registerMock(MeasurementDao.class, mock(MeasurementDao.class));
        registerMock(FileUploadCheckDao.class, mock(FileUploadCheckDao.class));
        registerMock(DemographicManager.class, mock(DemographicManager.class));
    }

    @Test
    @DisplayName("should not expose rejected file path in readTextFile errors")
    void shouldNotExposeRejectedFilePath_inReadTextFileErrors() throws Exception {
        Path documentDir = Files.createTempDirectory("default-handler-document-dir");
        Path uploadFile = Files.createTempFile("default-handler-upload", ".txt");
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");

        try {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());

            DefaultHandler handler = new DefaultHandler();

            assertThatThrownBy(() -> handler.readTextFile(uploadFile.toString()))
                    .isInstanceOf(IOException.class)
                    .hasMessageNotContaining(uploadFile.toString());
        } finally {
            if (previousDocumentDir == null) {
                CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            } else {
                CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previousDocumentDir);
            }
            Files.deleteIfExists(uploadFile);
            Files.deleteIfExists(documentDir);
        }
    }

    @Test
    @DisplayName("should parse pretty-printed CDATA and comment-prefixed XML lab wrappers once per leaf")
    void shouldParsePrettyPrintedCdataAndCommentPrefixedXml_whenRoutingLeafMessages(@TempDir Path documentDir) throws Exception {
        String hl7One = "MSH|^~\\&|FAKELAB|TEST|CARLOS|CLINIC|20260310120000||ORU^R01|FAKE-XML-1|P|2.3\n"
                + "PID|1||9999999999||FAKE^ONE||19800102|F\n"
                + "OBR|1||ACC1|CHEM^Chemistry\n"
                + "OBX|1|NM|K^Potassium||4.1|mmol/L|3.5-5.0|N|||F";
        String hl7Two = "MSH|^~\\&|FAKELAB|TEST|CARLOS|CLINIC|20260310120000||ORU^R01|FAKE-XML-2|P|2.3\n"
                + "PID|1||9999999998||FAKE^TWO||19810203|M\n"
                + "OBR|1||ACC2|CHEM^Chemistry\n"
                + "OBX|1|NM|NA^Sodium||140|mmol/L|135-145|N|||F";
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<HL7Batch>\n"
                + "  <Message>\n"
                + "    <![CDATA[" + hl7One + "]]>\n"
                + "  </Message>\n"
                + "  <Message><!-- synthetic wrapper comment -->" + hl7Two.replace("&", "&amp;") + "</Message>\n"
                + "</HL7Batch>\n";
        Path xmlFile = documentDir.resolve("synthetic-batch.xml");
        Files.writeString(xmlFile, xml);

        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        List<String> routed = new ArrayList<>();
        try (MockedStatic<MessageUploader> uploader = mockStatic(MessageUploader.class)) {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
            uploader.when(() -> MessageUploader.routeReport(any(), anyString(), anyString(), anyString(), anyInt()))
                    .thenAnswer(invocation -> {
                        routed.add(invocation.getArgument(3));
                        return "success";
                    });

            String outcome = new DefaultHandler().parse(new LoggedInInfo(), "HL7", xmlFile.toString(), 42, "127.0.0.1");

            assertThat(outcome).isEqualTo("success");
            assertThat(routed).containsExactly(hl7One, hl7Two);
        } finally {
            if (previousDocumentDir == null) {
                CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            } else {
                CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previousDocumentDir);
            }
        }
    }
}
