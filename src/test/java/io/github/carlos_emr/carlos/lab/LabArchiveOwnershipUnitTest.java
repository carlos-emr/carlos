/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7LinkDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7MessageDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7MshDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7ObrDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7ObxDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7OrcDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7PidDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.lab.service.CmlLabImportService;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.lab.service.PathNetLabImportService;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.io.File;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockMultipartFile;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Opening an archive path unsuccessfully must never grant ownership of another upload's file.
 * @since 2026-09-25
 */
@Tag("unit")
@Tag("lab")
class LabArchiveOwnershipUnitTest {
    @TempDir Path root;

    @Test
    void shouldPreserveExistingFile_whenArchiveOpenIsDeniedForCml() throws Exception {
        assertPreserved(_ -> { }, "accessDenied",
                () -> new CmlLabImportService(
                        mock(io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao.class),
                        mock(org.springframework.transaction.PlatformTransactionManager.class),
                        mock(PatientLabRoutingDao.class),
                        mock(io.github.carlos_emr.carlos.commn.dao.LabReportInformationDao.class),
                        mock(io.github.carlos_emr.carlos.commn.dao.LabPatientPhysicianInfoDao.class),
                        mock(io.github.carlos_emr.carlos.commn.dao.LabTestResultsDao.class),
                        mock(io.github.carlos_emr.carlos.commn.dao.LabRoutingLookupDao.class),
                        mock(ProviderLabRoutingDao.class)).receive("999998", "fixture-key", upload()));
    }

    /** The database fails first, so the batch is only to be kept for somebody to look at. */
    @Test
    void shouldPreserveExistingFile_whenArchiveOpenIsDeniedForPathNet() throws Exception {
        assertPreserved(checks -> checks.when(() -> FileUploadCheck.storeIfNew(anyString(), any(), anyString(), any(), any(), any()))
                .thenThrow(new IllegalStateException("synthetic database failure")), "exception",
                () -> new PathNetLabImportService(
                        mock(Hl7MessageDao.class),
                        mock(Hl7MshDao.class),
                        mock(Hl7PidDao.class),
                        mock(Hl7OrcDao.class),
                        mock(Hl7ObrDao.class),
                        mock(Hl7ObxDao.class),
                        mock(Hl7LinkDao.class),
                        mock(PatientLabRoutingDao.class),
                        mock(ProviderLabRoutingDao.class),
                        mock(ProviderDao.class),
                        mock(DemographicDao.class),
                        mock(MrpRoutingService.class),
                        mock(io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao.class),
                        mock(org.springframework.transaction.PlatformTransactionManager.class)).receive("999998", upload()));
    }

    private void assertPreserved(Consumer<MockedStatic<FileUploadCheck>> database, String answer, Callable<String> received)
            throws Exception {
        Path existing = Files.writeString(root.resolve("existing.hl7"), "SYNTHETIC EXISTING UPLOAD");
        try (MockedStatic<CarlosProperties> properties = mockStatic(CarlosProperties.class);
                MockedStatic<FileUploadCheck> checks = mockStatic(FileUploadCheck.class);
                MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class);
                MockedStatic<Files> files = mockStatic(Files.class, CALLS_REAL_METHODS)) {
            CarlosProperties config = mock(CarlosProperties.class);
            properties.when(CarlosProperties::getInstance).thenReturn(config);
            when(config.getProperty("DOCUMENT_DIR")).thenReturn(root.toString());
            when(config.getProperty("CML_UPLOAD_KEY")).thenReturn("fixture-key");
            database.accept(checks);
            paths.when(PathValidationUtils::getRequiredDocumentDirectory).thenReturn(root.toFile());
            paths.when(() -> PathValidationUtils.validateStrictFileName(anyString())).thenAnswer(call -> call.getArgument(0));
            paths.when(() -> PathValidationUtils.resolveConfiguredDirectory(anyString(), anyString())).thenReturn(root.toFile());
            paths.when(() -> PathValidationUtils.validateGeneratedFileName(anyString())).thenAnswer(call -> call.getArgument(0));
            paths.when(() -> PathValidationUtils.validateGeneratedChildPath(anyString(), any(File.class))).thenReturn(existing.toFile());
            paths.when(() -> PathValidationUtils.validatePath(anyString(), any(File.class))).thenReturn(existing.toFile());
            files.when(() -> Files.newOutputStream(existing, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE))
                    .thenThrow(new AccessDeniedException("synthetic open failure"));

            assertThat(received.call()).isEqualTo(answer);

            files.verify(() -> Files.newOutputStream(existing, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE));
            files.verify(() -> Files.deleteIfExists(any(Path.class)), never());
        }
        assertThat(Files.readString(existing)).isEqualTo("SYNTHETIC EXISTING UPLOAD");
    }

    private static MockMultipartFile upload() {
        return new MockMultipartFile("importFile", "synthetic.hl7", null, new byte[]{1});
    }
}
