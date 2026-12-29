/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.olis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.LabRoutingLookupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.documentManager.data.LabAttachmentReference;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisInboxIngestionService;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisIngestionResult;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientResolver;
import io.github.carlos_emr.carlos.integration.olis.ingest.OpenInboxes;
import io.github.carlos_emr.carlos.integration.olis.ingest.RecordedMeasurementFiling;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirBundleParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirToHl7Converter;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.pdf.OlisLabPdfComposer;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.DefaultGenericHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.OlisHl7DisplayHandler;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Regression test guaranteeing full backward compatibility with historical OSCAR 19
 * {@code OLIS_HL7} records: {@link Factory#getHandler} resolves {@link OlisHl7DisplayHandler},
 * routing preserves {@code lab_type='HL7'}, {@code #857} consultation attachments resolve as
 * {@code HL7:<id>}, {@code olis_status} measurement extensions survive for CDS export, and
 * {@link OlisLabPdfComposer} prints cleanly.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("olis")
@DisplayName("Track 2 Batch 10c — OSCAR 19 Historical OLIS_HL7 Compatibility")
class OlisOscar19HistoricalCompatibilityUnitTest {

    @Test
    void shouldDisplayRouteAttachAndPrintHistoricalOscar19OlisHl7Record_withOlisStatusExtension() throws Exception {
        String historicalHl7;
        try (InputStream in = getClass().getResourceAsStream("/olis/conformance/oscar19-historical-olis.hl7")) {
            assertThat(in).isNotNull();
            historicalHl7 = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }

        // 1. Factory dispatches OLIS_HL7 to OlisHl7DisplayHandler (never DefaultGenericHandler)
        MessageHandler handler = Factory.getHandler("OLIS_HL7", historicalHl7);
        assertThat(handler)
                .isInstanceOf(OlisHl7DisplayHandler.class)
                .isNotInstanceOf(DefaultGenericHandler.class);
        assertThat(handler.getLastName()).isEqualTo("FAKE-HISTORICAL");
        assertThat(handler.getHealthNum()).isEqualTo("9999999919");
        assertThat(handler.getAccessionNum()).isEqualTo("FAKE-O19-PGN-001");
        assertThat(handler.getOBXResult(0, 0)).isEqualTo("7.85");
        assertThat(handler.isOBXAbnormal(0, 0)).isTrue();

        // 2. Ingestion preserves hl7TextMessage.type='OLIS_HL7', lab_type='HL7', #857 ref, olis_status
        Hl7TextMessageDao msgDao = mock(Hl7TextMessageDao.class);
        Hl7TextInfoDao infoDao = mock(Hl7TextInfoDao.class);
        ProviderLabRoutingDao provDao = mock(ProviderLabRoutingDao.class);
        PatientLabRoutingDao patDao = mock(PatientLabRoutingDao.class);
        LabRoutingLookupDao lookupDao = mock(LabRoutingLookupDao.class);
        MeasurementMapDao mapDao = mock(MeasurementMapDao.class);

        AtomicInteger labSeq = new AtomicInteger(9000);
        List<Hl7TextMessage> savedMsgs = new ArrayList<>();
        List<ProviderLabRoutingModel> savedProv = new ArrayList<>();
        List<PatientLabRouting> savedPat = new ArrayList<>();
        List<MeasurementsExt> savedExt = new ArrayList<>();

        doAnswer(inv -> {
            Hl7TextMessage m = inv.getArgument(0);
            Field idField = Hl7TextMessage.class.getDeclaredField("id");
            idField.setAccessible(true);
            idField.set(m, labSeq.incrementAndGet());
            savedMsgs.add(m);
            return null;
        }).when(msgDao).persist(any(Hl7TextMessage.class));
        when(infoDao.searchByAccessionNumber(anyString())).thenReturn(List.of());
        when(infoDao.findByFillerOrderNumber(anyString())).thenReturn(List.of());
        when(infoDao.findLabelHistory(anyString(), anyString(), any(), any())).thenReturn(List.of());
        doAnswer(inv -> {
            savedProv.add(inv.getArgument(0));
            return null;
        }).when(provDao).persist(any(ProviderLabRoutingModel.class));
        doAnswer(inv -> {
            savedPat.add(inv.getArgument(0));
            return null;
        }).when(patDao).persist(any(PatientLabRouting.class));
        when(mapDao.getMapsByIdent(anyString())).thenReturn(List.of());

        OlisHl7v251ResponseParser hl7Parser = new OlisHl7v251ResponseParser();
        OlisNormalizedReport report = hl7Parser.parseSingleReport(historicalHl7);

        OlisInboxIngestionService ingestion = new OlisInboxIngestionService(
                hl7Parser,
                new OlisFhirBundleParser(),
                new OlisFhirToHl7Converter(),
                msgDao, infoDao, provDao, patDao, lookupDao, new OlisPatientResolver(lookupDao, mock(DemographicDao.class),
                        new DemographicMergeResolver(mock(DemographicMergedDao.class))), OpenInboxes.ofEveryone(), mapDao,
                RecordedMeasurementFiling.into(new ArrayList<>(), savedExt),
                mock(OscarLogDao.class),
                Clock.fixed(Instant.parse("2026-12-20T18:00:00Z"), ZoneOffset.UTC),
                mock(PlatformTransactionManager.class));

        OlisIngestionResult result = ingestion.ingestNormalizedReport(report, 3019, "999998", "999998");
        assertThat(result.status()).isEqualTo(OlisIngestionResult.Status.INGESTED);
        assertThat(savedMsgs.getFirst().getType()).isEqualTo("OLIS_HL7");
        assertThat(savedProv).isNotEmpty().allMatch(r -> "HL7".equals(r.getLabType()));
        assertThat(savedPat).isNotEmpty().allMatch(r -> "HL7".equals(r.getLabType()));
        assertThat(result.labAttachmentReference())
                .isEqualTo(LabAttachmentReference.stored("HL7", result.labNumber()));
        assertThat(savedExt)
                .anySatisfy(ext -> {
                    assertThat(ext.getKeyVal()).isEqualTo("olis_status");
                    assertThat(ext.getVal()).isEqualTo("F");
                });

        // 3. OlisLabPdfComposer prints historical OLIS_HL7 report cleanly
        byte[] pdf = new OlisLabPdfComposer().composeFromHandler(
                (OlisHl7DisplayHandler) handler, Instant.parse("2026-12-20T18:00:00Z"));
        assertThat(pdf).startsWith("%PDF-".getBytes(StandardCharsets.US_ASCII));
        try (PdfReader reader = new PdfReader(pdf)) {
            assertThat(reader.getNumberOfPages()).isEqualTo(1);
        }
    }
}
