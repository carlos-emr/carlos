/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.IncomingLabRulesDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.IncomingLabRules;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Clean-room BDD unit tests for Batch 3b internal HRM collaborators.
 *
 * @since 2026-12-18
 */
@Tag("unit")
class HrmParsersAndServicesUnitTest {

    @Test
    void shouldSupportRelocatedOscar19PathLatin1FallbackAndDenySymlinkEscape_whenParsingReport(@TempDir Path tempDir)
            throws Exception {
        Path docDir = tempDir.resolve("docs");
        Path outsideDir = tempDir.resolve("outside");
        Files.createDirectories(docDir);
        Files.createDirectories(outsideDir);

        String latin1Xml = "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?>\n"
                + "<OmdCds xmlns=\"cds\" xmlns:cdsd=\"cds_dt\">\n"
                + "  <PatientRecord>\n"
                + "    <Demographics>\n"
                + "      <Names><cdsd:LegalName namePurpose=\"L\">"
                + "        <cdsd:FirstName><cdsd:Part>René</cdsd:Part><cdsd:PartType>GIV</cdsd:PartType></cdsd:FirstName>"
                + "        <cdsd:LastName><cdsd:Part>Côté</cdsd:Part><cdsd:PartType>FAMC</cdsd:PartType></cdsd:LastName>"
                + "      </cdsd:LegalName></Names>\n"
                + "      <DateOfBirth><cdsd:YearMonth>1980-05</cdsd:YearMonth></DateOfBirth>\n"
                + "      <Gender>M</Gender>\n"
                + "      <UniqueVendorIdSequence>1</UniqueVendorIdSequence>\n"
                + "      <PersonStatusCode>A</PersonStatusCode>\n"
                + "    </Demographics>\n"
                + "    <ReportsReceived>\n"
                + "      <Media>Download</Media><Format>Text</Format><FileExtensionAndVersion>.txt</FileExtensionAndVersion>\n"
                + "      <Content><cdsd:TextContent>Résumé clinique</cdsd:TextContent></Content>\n"
                + "      <Class>Medical Records Report</Class>\n"
                + "      <EventDateTime><cdsd:DateTime>2025-02-10T09:30:00</cdsd:DateTime></EventDateTime>\n"
                + "      <SendingFacility>DEMO</SendingFacility>\n"
                + "      <SendingFacilityReportNumber>R1</SendingFacilityReportNumber>\n"
                + "      <ResultStatus>S</ResultStatus>\n"
                + "    </ReportsReceived>\n"
                + "    <TransactionInformation>\n"
                + "      <MessageUniqueID>uid-latin1</MessageUniqueID>\n"
                + "      <DeliverToUserID>N12345678</DeliverToUserID>\n"
                + "      <Provider><cdsd:FirstName></cdsd:FirstName><cdsd:LastName>SoloDoc</cdsd:LastName></Provider>\n"
                + "    </TransactionInformation>\n"
                + "  </PatientRecord>\n"
                + "</OmdCds>\n";

        Path stored = docDir.resolve("legacy-o19.xml");
        Files.write(stored, latin1Xml.getBytes(StandardCharsets.ISO_8859_1));

        Path outsideFile = outsideDir.resolve("secret.xml");
        Files.write(outsideFile, latin1Xml.getBytes(StandardCharsets.ISO_8859_1));
        Path escapingLink = docDir.resolve("escape-link.xml");
        Files.createSymbolicLink(escapingLink, outsideFile);

        CarlosProperties mockProps = mock(CarlosProperties.class);
        when(mockProps.getProperty("DOCUMENT_DIR")).thenReturn(docDir.toString());

        try (MockedStatic<CarlosProperties> props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(mockProps);

            // Relocated legacy path resolves basename safely inside DOCUMENT_DIR with ISO-8859-1 fallback.
            HRMReport report = HRMReportParser.parseReport(
                    new LoggedInInfo(), "/old/oscar19/OscarDocument/document/legacy-o19.xml");
            assertThat(report).isNotNull();
            assertThat(report.getLegalFirstName()).isEqualTo("René");
            assertThat(report.getDateOfBirthAsString()).isEmpty();
            assertThat(report.getDateOfBirth()).isEmpty();
            assertThat(report.getDeliveryToUserIdFormattedName()).isEqualTo("SoloDoc");

            // Symlink escaping DOCUMENT_DIR must be rejected with SecurityException.
            List<Throwable> errors = new ArrayList<>();
            assertThat(HRMReportParser.parseReport(new LoggedInInfo(), "escape-link.xml", errors)).isNull();
            assertThat(errors).hasSize(1);
            assertThat(errors.get(0)).isInstanceOf(SecurityException.class);
        }
    }

    @Test
    void shouldRouteEightDigitCnoDeleteUnclaimedAndForwardHrmRules_whenRoutingToProviders() {
        HRMDocumentDao docDao = mock(HRMDocumentDao.class);
        HRMDocumentToProviderDao toProvDao = mock(HRMDocumentToProviderDao.class);
        HrmReportSubClassAssignmentRepository subClassRepo = mock(HrmReportSubClassAssignmentRepository.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        IncomingLabRulesDao rulesDao = mock(IncomingLabRulesDao.class);
        DemographicDao demoDao = mock(DemographicDao.class);
        DemographicCustDao demoCustDao = mock(DemographicCustDao.class);
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));

        HRMDocument doc = new HRMDocument();
        doc.setId(50);
        when(docDao.findForUpdate(50)).thenReturn(doc);

        Provider direct = new Provider();
        direct.setProviderNo("101");
        when(providerDao.getProviderByPractitionerNo("12345678")).thenReturn(direct);

        HRMDocumentToProvider mrpRow = new HRMDocumentToProvider();
        mrpRow.setHrmDocumentId(50);
        mrpRow.setProviderNo("101");
        mrpRow.setMrpDemographicNo(888);
        when(toProvDao.findByHrmDocumentIdAndProviderNoList(50, "101")).thenReturn(List.of(mrpRow));

        IncomingLabRules rule = mock(IncomingLabRules.class);
        when(rule.getFrwdProviderNo()).thenReturn("202");
        when(rule.getForwardTypeStrings()).thenReturn(List.of("HRM"));
        when(rulesDao.findCurrentByProviderNo("101")).thenReturn(List.of(rule));
        when(toProvDao.findByHrmDocumentIdAndProviderNoList(50, "202")).thenReturn(List.of());

        HRMReport report = mock(HRMReport.class);
        when(report.getDeliverToUserId()).thenReturn("N12345678");
        when(report.getHCN()).thenReturn("");
        when(report.getDateOfBirthAsString()).thenReturn("");

        HrmReportRoutingService routing = new HrmReportRoutingService(
                docDao, toProvDao, subClassRepo, providerDao, rulesDao, demoDao, demoCustDao, txManager);

        assertThat(routing.routeToProviders(50, report)).isTrue();
        verify(toProvDao).deleteByHrmDocumentIdAndProviderNo(50, "-1");
        assertThat(mrpRow.getMrpDemographicNo()).isNull();
        verify(toProvDao).merge(mrpRow);
        verify(toProvDao).persist(any(HRMDocumentToProvider.class));

        // Empty DOB must skip demographic matching safely.
        assertThat(routing.findMatchingDemographics(report)).isEmpty();
        Demographic d = new Demographic();
        assertThat(d).isNotNull();
    }

    @Test
    void shouldPreferActiveSubClassAndKeepRecencyComparatorStrictlyTransitive_whenResolvingDisplayName() {
        HRMDocumentSubClass inactiveFirst = new HRMDocumentSubClass();
        inactiveFirst.setId(1);
        inactiveFirst.setActive(false);
        inactiveFirst.setSubClassDescription("Inactive Lower ID");

        HRMDocumentSubClass activeSecond = new HRMDocumentSubClass();
        activeSecond.setId(2);
        activeSecond.setActive(true);
        activeSecond.setSubClassDescription("Clinician Selected Active");

        HRMDocument doc = new HRMDocument();
        doc.setId(77);
        doc.setReportType("Diagnostic Imaging Report");
        doc.setReportStatus("C");
        doc.setAccompanyingSubClasses(Set.of(inactiveFirst, activeSecond));

        HRMReport report = mock(HRMReport.class);
        when(report.getFirstReportClass()).thenReturn("Diagnostic Imaging Report");

        HrmDisplayNameResolver resolver = new HrmDisplayNameResolver(() -> null, () -> null);
        String subClass = resolver.resolveDisplaySubClass(doc, report);
        assertThat(subClass).isEqualTo("Clinician Selected Active");
        assertThat(resolver.resolveDisplayName(doc, subClass)).isEqualTo("(Cancelled) Clinician Selected Active");

        // Transitivity check across timestamped, untimestamped, and cancelled candidates.
        var a = new HrmReportDateFormatter.VersionCandidate(10, "a^b^c^d^e^202502101500", "S");
        var b = new HrmReportDateFormatter.VersionCandidate(20, "a^b^c^d^e^202502101500", "C");
        var c = new HrmReportDateFormatter.VersionCandidate(30, "no-ts", "S");
        assertThat(HrmReportDateFormatter.NEWEST_FIRST.compare(a, b)).isNegative();
        assertThat(HrmReportDateFormatter.NEWEST_FIRST.compare(b, c)).isNegative();
        assertThat(HrmReportDateFormatter.NEWEST_FIRST.compare(a, c)).isNegative();
    }
}
