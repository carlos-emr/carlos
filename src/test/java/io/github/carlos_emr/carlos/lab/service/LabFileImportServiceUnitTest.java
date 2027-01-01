/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab.service;

import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ByteArrayResource;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.lab.FileUploadCheck;
import io.github.carlos_emr.carlos.lab.FileUploadCheck.StoreOutcome;
import io.github.carlos_emr.carlos.lab.service.LabFileImportService.Outcome;
import io.github.carlos_emr.carlos.lab.service.LabFileImportService.Result;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("lab")
@Tag("upload")
@DisplayName("Reading in laboratory files")
class LabFileImportServiceUnitTest {

    private final LabFileImportService labFiles = new LabFileImportService(
            mock(io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao.class),
            mock(io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao.class),
            mock(org.springframework.transaction.PlatformTransactionManager.class),
            mock(io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader.class),
            mock(io.github.carlos_emr.carlos.lab.ca.all.upload.RepeatedLabReport.class),
            mock(io.github.carlos_emr.carlos.integration.hl7.handlers.PhsStarHandlerFactory.class));

    @ParameterizedTest
    @CsvSource({"PHS,PHS", "phs,PHS", "' Pdfdoc ',PDFDOC", "iha,IHA",
            // The types of the list may be typed as well, also those that the general reader takes.
            "spire,Spire", "excellerison,ExcellerisON", "Excelleris,EXCELLERIS"})
    void shouldFindATypedType_inAnyLetterCase(String typed, String type) {
        assertThat(labFiles.findType(typed)).contains(type);
    }

    @ParameterizedTest
    @ValueSource(strings = {"NOSUCHLAB", "CML2", "", " ", "<b>CML</b>"})
    void shouldFindNothing_forAnUnknownType(String typed) {
        assertThat(labFiles.findType(typed)).isEmpty();
    }

    @Test
    void shouldStillTellThatAFileExists_whenItsFirstUploadCannotBeRead(@TempDir Path documents) {
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documents.toString());
        try (var configuration = mockStatic(CarlosProperties.class); var uploads = mockStatic(FileUploadCheck.class)) {
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            uploads.when(() -> FileUploadCheck.storeSavedFileIfNew(any(), any(), any(), any(), any(), any(), any()))
                    .thenReturn(StoreOutcome.ALREADY_RECORDED);
            uploads.when(() -> FileUploadCheck.findFirstUpload(any(), any(), any()))
                    .thenThrow(new IllegalStateException("FAKE failure"));

            assertThat(labFiles.importFile(new ByteArrayResource(new byte[] {1}), "fake.hl7", "CML",
                    mock(LoggedInInfo.class), "192.0.2.10"))
                    .isEqualTo(new Result(Outcome.EXISTS, null, null));
        }
    }
}
