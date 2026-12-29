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
package io.github.carlos_emr.carlos.demographic.cdsimport.service;


import static org.assertj.core.api.Assertions.*;


import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;

import io.github.carlos_emr.carlos.demographic.cdsimport.command.CdsImportCommand;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsImportJobDocumentDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsImportJobDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsImportException;
import static org.mockito.Mockito.*;

import java.io.IOException;
import java.net.URL;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

@Tag("unit")
class CdsRulesetFingerprintMappingUnitTest {
    @Test
    @ResourceLock("java.util.TimeZone")
    @ResourceLock("java.util.Locale")
    void shouldChangeFullFingerprint_whenActualProgramOrAuthorizationMappingBytesChange() {
        assertMappedByteChanges(
                List.of(
                        "commn/model/CdsImportUnit",
                        "commn/model/CdsImportCheckpoint",
                        "PMmodule/model/Program",
                        "commn/model/converter/LegacyCharZeroOneBooleanConverter",
                        "commn/model/converter/AppointmentBookingSourceConverter",
                        "commn/model/converter/NullSafeEnumConverter",
                        "PMmodule/model/ProgramProvider",
                        "commn/model/ProviderDefaultProgram",
                        "model/security/Secrole",
                        "utility/ClinicFacilityFallback",
                        "utility/CdsImportKeys",
                        "utility/CdsJdbcConnectionTimeouts",
                        "utility/MariaDbCompatibilityDriver",
                        "utility/MariaDbJdbcCompatibility",
                        "utility/MariaDbPreferredTlsPlugin",
                        "utility/MariaDbSqlParser",
                        "commn/dto/CdsProgramContextDto",
                        "commn/dto/CdsProgramMembershipDto",
                        "commn/dto/CdsImportControlDto",
                        "commn/dto/CdsImportPatientOutcomeDto",
                        "commn/dto/CdsImportDiagnosticSummaryDto",
                        "commn/dto/CdsImportReviewSummaryDto",
                        "commn/dto/CdsImportReviewOriginDto",
                        "commn/dto/CdsImportReviewProvenanceDto",
                        "commn/dto/CdsImportJobBindingDto",
                        "commn/dto/CdsImportReportEntryDto"));
    }

    @Test
    @ResourceLock("java.util.TimeZone")
    @ResourceLock("java.util.Locale")
    void shouldChangeFullFingerprint_whenParticipatingDaoImplementationBytesChange() {
        assertMappedByteChanges(
                List.of(
                        "commn/dao/DemographicDao",
                        "commn/dao/CdsExportExactNumericReadSupport",
                        "commn/dao/CdsExportPreventionDataReadDao",
                        "prevention/PreventionCatalogue",
                        "prevention/PreventionTypeAliases",
                        "commn/dao/PreventionDao",
                        "commn/dao/PreventionExtDao",
                        "commn/dao/PartialDateDao",
                        "demographic/cds/contract/CdsExactNumeric",
                        "demographic/cds/contract/CdsCareScalarContract",
                        "commn/dao/DemographicDaoImpl",
                        "commn/dao/DemographicExtDao",
                        "commn/dao/DemographicExtDaoImpl",
                        "commn/dao/AdmissionDao",
                        "commn/dao/AdmissionDaoImpl",
                        "commn/dao/OscarAppointmentDao",
                        "commn/dao/OscarAppointmentDaoImpl",
                        "commn/dao/DocumentDao",
                        "commn/dao/DocumentDaoImpl",
                        "commn/dao/CtlDocumentDao",
                        "commn/dao/CtlDocumentDaoImpl",
                        "commn/dao/Hl7TextMessageDao",
                        "commn/dao/Hl7TextMessageDaoImpl",
                        "commn/dao/Hl7TextInfoDao",
                        "commn/dao/Hl7TextInfoDaoImpl",
                        "commn/dao/PatientLabRoutingDao",
                        "commn/dao/PatientLabRoutingDaoImpl",
                        "commn/dao/SecurityDao",
                        "commn/dao/SecurityDaoImpl",
                        "casemgmt/dao/CaseManagementNoteDAO",
                        "casemgmt/dao/CaseManagementNoteDAOImpl",
                        "casemgmt/dao/CaseManagementIssueDAO",
                        "casemgmt/dao/CaseManagementIssueDAOImpl",
                        "casemgmt/dao/IssueDAO",
                        "casemgmt/dao/IssueDAOImpl"));
    }

    @Test
    void shouldRefuseStagedImport_whenConverterManifestHasChanged() {
        var ledger = mock(CdsImportLedgerService.class);
        var configuration = mock(CdsImportConfigurationService.class);
        var document = mock(CdsImportJobDocumentDto.class);
        var job = mock(CdsImportJobDto.class);
        var command = mock(CdsImportCommand.class);
        when(command.sourceProfile()).thenReturn("FAKE");
        when(document.command()).thenReturn(command);
        when(configuration.normalizationPolicyDigest(command)).thenReturn("a".repeat(64));
        when(job.rulesetDigest()).thenReturn("b".repeat(64));
        when(ledger.status("staged")).thenReturn(job);
        var planning = new CdsImportPlanningService(ledger, configuration, null, null, null, null,
                null, null, null, null, null);
        assertThatThrownBy(() -> planning.plan("staged", 1, document, null))
                .isInstanceOf(CdsImportException.class).hasMessageContaining("IMPORT_RULESET_OR_OPTIONS_INCOMPATIBLE");
        verify(ledger).status("staged");
        verifyNoMoreInteractions(ledger);
    }

    private static void assertMappedByteChanges(List<String> mappings) {
        ClassLoader deployed = CdsImportJobService.class.getClassLoader();
        var original = CdsRulesetFingerprint.forClassLoader(deployed, URL::openStream);
        for (String mapping : mappings) {
            String resource = "io/github/carlos_emr/carlos/" + mapping + ".class";
            var reads = new AtomicInteger();
            var changed =
                    CdsRulesetFingerprint.forClassLoader(
                            deployed,
                            url -> {
                                if (!url.toExternalForm().endsWith("/" + resource))
                                    return url.openStream();
                                reads.incrementAndGet();
                                // Alter only the streamed hash input; never edit or define a
                                // modified entity class.
                                return new java.io.FilterInputStream(url.openStream()) {
                                    private boolean first = true;

                                    @Override
                                    public int read() throws IOException {
                                        int value = in.read();
                                        if (value >= 0 && first) {
                                            first = false;
                                            return value ^ 1;
                                        }
                                        return value;
                                    }

                                    @Override
                                    public int read(byte[] bytes, int offset, int length)
                                            throws IOException {
                                        int count = in.read(bytes, offset, length);
                                        if (count > 0 && first) {
                                            first = false;
                                            bytes[offset] ^= 1;
                                        }
                                        return count;
                                    }
                                };
                            });
            assertThat(changed.sha256())
                    .as("deployed mapped dependency %s", mapping)
                    .isNotEqualTo(original.sha256());
            assertThat(reads)
                    .as("actual mapped resource was hashed: %s", mapping)
                    .hasPositiveValue();
        }
        assertThat(CdsRulesetFingerprint.forClassLoader(deployed, URL::openStream))
                .isEqualTo(original);
    }
}
