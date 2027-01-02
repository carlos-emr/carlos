/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayRequest;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmDocumentListViewModel;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmDocumentListViewModel.HrmDocumentListRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.AccompanyingObservationRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.AssignedProviderRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.BinaryPreviewKind;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.CategoryChoiceRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.ChartCorrection;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.CommentRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.RelatedReportRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.SubClassRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.VersionHistoryRow;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModelAssembler;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmReportStatusBanner;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.util.List;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Clean-room render tests for {@code /WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp}
 * covering standalone mode, inline multi-card mode, PDF iframe CSP compliance, refusal banner,
 * semantic CARLOS DOM IDs, and preserved Tier A hooks.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 7 displayHRMReport.jsp clean-room render tests")
@ExtendWith(MockInvocationReleaseExtension.class)
class HrmBatch7DisplayAndNavbarCleanRoomUnitTest {

    private static final String DISPLAY_JSP = "/WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp";

    @Test
    void shouldRenderStandaloneReportWithSemanticIdsPdfIframeAndTierAHooks_whenNotInline(@TempDir Path tempDir)
            throws Exception {
        HrmReportDisplayViewModel vm = sampleViewModel(false, true, BinaryPreviewKind.PDF, 1);

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(DISPLAY_JSP)
                .grantRole("doctor", "x")
                .start()) {
            JspRenderServer.RenderedPage page = server.render(DISPLAY_JSP, req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                req.setAttribute("hrmReportViewModel", vm);
            }).assertOk();
            Document html = page.document();

            assertThat(html.selectFirst("html").attr("lang")).isNotBlank();
            assertThat(html.select("form[action*='PrintHRMReport'] input[name='CSRF-TOKEN']")).hasSize(1);
            assertThat(html.select("form form")).isEmpty();

            Element root = html.getElementById("hrmdoc_88");
            assertThat(root).isNotNull();
            assertThat(root.attr("data-inbox-inline")).isEqualTo("false");
            assertThat(root.attr("data-inbox-window")).isEqualTo("true");

            assertThat(html.getElementById("carlos-hrm-action-bar")).isNotNull();
            assertThat(html.getElementById("carlos-hrm-header")).isNotNull();
            assertThat(html.getElementById("carlos-hrm-notice").text()).contains("not the most current version");
            assertThat(html.select("#carlos-hrm-similar-notice88 li").eachText())
                    .containsExactly("2026-10-14 \u2014 Current (this report)", "2026-10-10 \u2014 Prior");
            assertThat(html.getElementById("carlos-hrm-info-panel")).isNotNull();
            assertThat(html.getElementById("carlos-hrm-subclass-status88")).isNotNull();
            assertThat(html.getElementById("carlos-hrm-category-picker_88").attr("style")).contains("display:none");
            assertThat(html.getElementById("carlos-hrm-metadata-panel")).isNotNull();

            // Category status outside both picker and display wrappers
            Element catStatus = html.getElementById("categorystatus88");
            assertThat(catStatus).isNotNull();
            assertThat(html.getElementById("carlos-hrm-category-picker_88").select("#categorystatus88")).isEmpty();
            assertThat(html.getElementById("showCategory_88").select("#categorystatus88")).isEmpty();

            // Description input has data-max-code-points and no size or maxlength
            Element descField = html.getElementById("descriptionField_88_hrm");
            assertThat(descField).isNotNull();
            assertThat(descField.attr("data-max-code-points")).isEqualTo("255");
            assertThat(descField.attr("data-too-long-message")).isNotBlank();
            assertThat(descField.hasAttr("size")).isFalse();
            assertThat(descField.hasAttr("maxlength")).isFalse();

            // Delegated remove action on provider remove link
            assertThat(html.select("#assignedProviders88 a[data-on-click='hrm.removeProvider'][data-mapping-id='301'][data-report-id='88']"))
                    .hasSize(1);

            // PDF renders via same-origin iframe with disposition=inline, zero object/embed
            assertThat(html.select("#hrmReportContent iframe[src*='disposition=inline']")).hasSize(1);
            assertThat(html.select("#hrmReportContent object, #hrmReportContent embed")).isEmpty();

            // Version history table with exact ver.id() link text, Unknown date fallback, and unavailable alert
            var versionLinks = html.select("#duplicatesMessage tbody tr td:first-child a");
            assertThat(versionLinks).hasSize(2);
            assertThat(versionLinks.get(0).wholeText()).isEqualTo("88");
            assertThat(versionLinks.get(1).wholeText()).isEqualTo("87");
            var versionRows = html.select("#duplicatesMessage tbody tr");
            assertThat(versionRows.get(0).select("td").get(1).text()).isEqualTo("2026-10-14");
            assertThat(versionRows.get(1).select("td").get(1).text()).isEqualTo("Unknown date");
            assertThat(html.select("#duplicatesMessage [role=alert]")).isNotEmpty();

            // Singular comment header
            assertThat(html.getElementById("commentBox").text()).contains("Displaying 1 comment");
            assertThat(html.getElementById("commentBox").text()).doesNotContain("Displaying 1 comments");

            // Never defines global popup clobberers
            assertThat(page.body())
                    .doesNotContain("window.popupPatient")
                    .doesNotContain("window.popupPatientTickler")
                    .doesNotContain("window.popupPage");
        }
    }

    @Test
    void shouldRenderInlineImageWithDispositionInline_whenBinaryPreviewIsImage(@TempDir Path tempDir)
            throws Exception {
        HrmReportDisplayViewModel vm = sampleViewModel(false, true, BinaryPreviewKind.IMAGE, 1);

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(DISPLAY_JSP)
                .grantRole("doctor", "x")
                .start()) {
            JspRenderServer.RenderedPage page = server.render(DISPLAY_JSP, req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                req.setAttribute("hrmReportViewModel", vm);
            }).assertOk();
            Document html = page.document();

            assertThat(html.select("#hrmReportContent img[src*='disposition=inline']")).hasSize(1);
        }
    }

    @Test
    void shouldFormatAssignedProviderNamesAsFirstLast_whenAssemblingDisplayViewModel() {
        var hrmDocDao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao.class);
        var toDemoDao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao.class);
        var toProvDao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao.class);
        var commentDao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao.class);
        var catDao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao.class);
        var subClassRepo = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository.class);
        var ruleRepo = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository.class);
        var demoDao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class);
        var provDao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class);
        var verSvc = org.mockito.Mockito.mock(HrmVersionService.class);
        var secMgr = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
        var info = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class);
        org.mockito.Mockito.when(info.getLoggedInProviderNo()).thenReturn("999998");

        var assignment = new io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider();
        assignment.setId(301);
        assignment.setProviderNo("999998");
        assignment.setSignedOff(0);
        org.mockito.Mockito.when(toProvDao.findByHrmDocumentId(88)).thenReturn(List.of(assignment));
        org.mockito.Mockito.when(commentDao.getCommentsForDocument(88)).thenReturn(List.of());
        org.mockito.Mockito.when(subClassRepo.findByDocumentId(88)).thenReturn(List.of());
        org.mockito.Mockito.when(hrmDocDao.findChildrenOfParent(88)).thenReturn(List.of());
        org.mockito.Mockito.when(verSvc.history(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(new HrmVersionService.History(List.of(), false));

        var provider = new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setProviderNo("999998");
        provider.setFirstName("FAKE-Jane");
        provider.setLastName("FAKE-Clinician");
        org.mockito.Mockito.when(provDao.getProvider("999998")).thenReturn(provider);

        var doc = new io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument();
        doc.setId(88);
        var report = org.mockito.Mockito.mock(HRMReport.class);
        org.mockito.Mockito.when(report.isBinary()).thenReturn(false);
        org.mockito.Mockito.when(report.getFirstReportTextContent()).thenReturn("FAKE body");

        var assembler = new io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModelAssembler(
                hrmDocDao, toDemoDao, toProvDao, commentDao, catDao, subClassRepo, ruleRepo,
                demoDao, provDao, verSvc, secMgr);
        var req = new io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayRequest(
                88, null, null, false, true, "999998", "N");

        HrmReportDisplayViewModel vm = assembler.assemble(info, req, doc, report, List.of(), java.util.Locale.ENGLISH);
        assertThat(vm.assignedProviders()).hasSize(1);
        assertThat(vm.assignedProviders().get(0).providerName()).isEqualTo("FAKE-Jane FAKE-Clinician");
    }

    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource({".rtf, {\\rtf1 FAKE}, false", ".xyz, FAKE, false", ".xyz, %PDF-1.4 FAKE, true",
            ".pdf, %PDF-1.4 FAKE, true", "tiff, FAKE, true", ".html, FAKE, true"})
    void shouldTellThePageWhatCanBePrinted_fromTheAttachment(String extension, String content, boolean printable) {
        var report = org.mockito.Mockito.mock(HRMReport.class);
        org.mockito.Mockito.when(report.isBinary()).thenReturn(true);
        org.mockito.Mockito.when(report.getFileExtension()).thenReturn(extension);
        org.mockito.Mockito.when(report.getBinaryContent())
                .thenReturn(content.getBytes(java.nio.charset.StandardCharsets.US_ASCII));

        assertThat(assembleFor(report, false).printable()).isEqualTo(printable);
    }

    private static HrmReportDisplayViewModel assembleFor(HRMReport report, boolean inline) {
        var row = new HRMDocument();
        row.setId(88);
        return assembleFor(row, report, inline, List.of());
    }

    private static HrmReportDisplayViewModel assembleFor(
            HRMDocument row, HRMReport report, boolean inline, List<String> providers) {
        List<HRMDocumentToProvider> routes = providers.stream().map(providerNo -> {
            var route = new HRMDocumentToProvider();
            route.setProviderNo(providerNo);
            return route;
        }).toList();
        var routeDao = org.mockito.Mockito.mock(HRMDocumentToProviderDao.class);
        org.mockito.Mockito.when(routeDao.findByHrmDocumentId(88)).thenReturn(routes);
        var versions = org.mockito.Mockito.mock(HrmVersionService.class);
        org.mockito.Mockito.when(versions.history(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(new HrmVersionService.History(List.of(), false));
        return new HrmReportDisplayViewModelAssembler(org.mockito.Mockito.mock(HRMDocumentDao.class),
                org.mockito.Mockito.mock(HRMDocumentToDemographicDao.class),
                routeDao, null, null, null, null, null, null,
                versions, org.mockito.Mockito.mock(SecurityInfoManager.class))
                .assemble(org.mockito.Mockito.mock(LoggedInInfo.class),
                        new HrmReportDisplayRequest(88, null, null, inline, !inline, "999998", "N"),
                        row, report, List.of(), java.util.Locale.ENGLISH);
    }

    @ParameterizedTest(name = "{0} with the routes {1}")
    @CsvSource(nullValues = "none", value = {
            "D888888 (FAKE-B), -1,          D888888 (FAKE-B), true",
            "D888888 (FAKE-B), 999998 -1,   D888888 (FAKE-B), false",
            "|FAKE-B (D8)|FAKE-C (D7), -1,  FAKE-B (D8); FAKE-C (D7), true",
            "|FAKE-B (D8), 999998,          none, true",
            "none, -1,                      none, true"})
    void shouldNameTheRecipientStillToBeFound_whenTheReportIsUnclaimed(
            String stored, String providers, String named, boolean withoutProvider, @TempDir Path tempDir) throws Exception {
        var row = new HRMDocument();
        row.setId(88);
        row.setUnmatchedProviders(stored);
        HrmReportDisplayViewModel vm = assembleFor(
                row, org.mockito.Mockito.mock(HRMReport.class), false, List.of(providers.split(" ")));

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(DISPLAY_JSP)
                .grantRole("doctor", "x")
                .start()) {
            Element notice = renderReport(server, vm).getElementById("carlos-hrm-unknown-recipient88");

            if (named == null) {
                assertThat(notice).isNull();
                return;
            }
            // An assignment does not always settle the recipient, so the notice must name the button as well.
            assertThat(notice.text()).contains("addressed this report to " + named + ". ")
                    .contains("If this message is still here afterwards, select the button below.");
            assertThat(notice.selectFirst("button").attr("data-on-click"))
                    .isEqualTo("hrm.dismissUnknownRecipient");
            assertThat(notice.selectFirst("button").attr("data-report-id"))
                    .isEqualTo("88");
            assertThat(notice.selectFirst("button").hasAttr("hidden")).isEqualTo(withoutProvider);
        }
    }

    /** The page shows and prints the first report only, so it must say when the file holds more. */
    @ParameterizedTest(name = "{0} reports, in the inbox: {1}")
    @CsvSource({"1, false", "2, false", "3, true"})
    void shouldSayThatTheFileHoldsMoreReports_whenOnlyTheFirstIsShown(int reports, boolean inline, @TempDir Path tempDir)
            throws Exception {
        String first = "<ReportsReceived><Media>Download</Media><Format>Text</Format>"
                + "<FileExtensionAndVersion>.txt</FileExtensionAndVersion>"
                + "<Content><cdsd:TextContent>FAKE first part</cdsd:TextContent></Content>"
                + "<Class>Medical Records Report</Class><ResultStatus>S</ResultStatus></ReportsReceived>";
        var file = HRMReportParser.unmarshal(new java.io.ByteArrayInputStream(("<OmdCds xmlns=\"cds\" xmlns:cdsd=\"cds_dt\">"
                + "<PatientRecord><Demographics><Names><cdsd:LegalName namePurpose=\"L\">"
                + "<cdsd:FirstName><cdsd:Part>FAKE</cdsd:Part><cdsd:PartType>GIV</cdsd:PartType></cdsd:FirstName>"
                + "<cdsd:LastName><cdsd:Part>FAKE-Patient</cdsd:Part><cdsd:PartType>FAMC</cdsd:PartType></cdsd:LastName>"
                + "</cdsd:LegalName></Names><DateOfBirth><cdsd:FullDate>1980-03-04</cdsd:FullDate></DateOfBirth>"
                + "<Gender>M</Gender><UniqueVendorIdSequence>1</UniqueVendorIdSequence>"
                + "<PersonStatusCode>A</PersonStatusCode></Demographics>" + first
                + first.replace("first part", "critical potassium 7.1").repeat(reports - 1)
                + "<TransactionInformation><MessageUniqueID>FAKE-uid-1</MessageUniqueID>"
                + "<DeliverToUserID>D77123</DeliverToUserID><Provider><cdsd:FirstName>FAKE</cdsd:FirstName>"
                + "<cdsd:LastName>FAKE-Doc</cdsd:LastName></Provider></TransactionInformation></PatientRecord></OmdCds>")
                .getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        HrmReportDisplayViewModel vm = assembleFor(new HRMReport(file, null), inline);

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(DISPLAY_JSP)
                .grantRole("doctor", "x")
                .start()) {
            Document html = server.render(DISPLAY_JSP, req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                req.setAttribute("hrmReportViewModel", vm);
            }).assertOk().document();

            assertThat(html.select("#hrmReportContent .hrm-text-body").text()).isEqualTo("FAKE first part");
            assertThat(html.select("#carlos-hrm-notice [role=alert]").eachText()).containsExactlyElementsOf(
                    reports == 1 ? List.of() : List.of("The file from the sending facility holds " + reports
                            + " reports. CARLOS shows and prints only the first one."
                            + " Ask the sending facility for the rest before you sign off."));
        }
    }

    /**
     * Report 81 corrects 80 and gives an earlier event date. Report 83 was sent before 82, about the same
     * event, but arrived after it. The file of 84 cannot be read.
     */
    @ParameterizedTest(name = "report {0} opened")
    @CsvSource({"81, false, 81 80 84", "80, true, 81 80 84", "82, false, 82 83", "83, true, 82 83"})
    void shouldWarnOnlyOnSupersededVersions_byMessageDate(int opened, boolean warned, String newestFirst) {
        var docs = org.mockito.Mockito.mock(HRMDocumentDao.class);
        var links = org.mockito.Mockito.mock(HRMDocumentToDemographicDao.class);
        var security = org.mockito.Mockito.mock(SecurityInfoManager.class);
        var info = org.mockito.Mockito.mock(LoggedInInfo.class);
        org.mockito.Mockito.when(security.hasPrivilege(org.mockito.ArgumentMatchers.eq(info),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.eq("r"),
                org.mockito.ArgumentMatchers.<String>any())).thenReturn(true);
        org.mockito.Mockito.when(security.hasPrivilegeReadOnly(org.mockito.ArgumentMatchers.eq(info),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.eq("r"),
                org.mockito.ArgumentMatchers.<String>any())).thenReturn(true);
        org.mockito.Mockito.when(security.isAllowedAccessToPatientRecord(info, 5)).thenReturn(true);
        java.util.Map<Integer, HRMDocument> stored = java.util.Map.of(
                80, storedVersion(80, null, "2026-12-01"), 81, storedVersion(81, 80, "2026-11-30"),
                82, storedVersion(82, null, "2026-12-05"), 83, storedVersion(83, 82, "2026-12-05"),
                84, storedVersion(84, 80, "2026-12-09"));
        stored.values().forEach(row -> {
            var patient = new HRMDocumentToDemographic();
            patient.setDemographicNo(5);
            org.mockito.Mockito.when(links.findByHrmDocumentId(row.getId())).thenReturn(List.of(patient));
            org.mockito.Mockito.when(docs.find(row.getId().intValue())).thenReturn(row);
        });
        org.mockito.Mockito.when(docs.findChildrenOfParent(80)).thenReturn(List.of(stored.get(81), stored.get(84)));
        org.mockito.Mockito.when(docs.findChildrenOfParent(82)).thenReturn(List.of(stored.get(83)));
        java.util.Map<Integer, HRMReport> files = java.util.Map.of(
                80, message("20261201100000"), 81, message("20261202100000"),
                82, message("20261206100000"), 83, message("20261205100000"));
        var assembler = new HrmReportDisplayViewModelAssembler(docs, links,
                org.mockito.Mockito.mock(HRMDocumentToProviderDao.class), null, null, null, null, null, null,
                new HrmVersionService(docs, links, security), security);
        var request = new HrmReportDisplayRequest(opened, null, null, false, true, "999998", "N");

        try (var parser = org.mockito.Mockito.mockStatic(HRMReportParser.class)) {
            files.forEach((id, file) -> parser.when(() -> HRMReportParser.parseReport(
                    org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(id + ".xml"))).thenReturn(file));

            HrmReportDisplayViewModel vm = assembler.assemble(
                    info, request, stored.get(opened), files.get(opened), List.of(), java.util.Locale.ENGLISH);

            assertThat(vm.notLatestVersion()).isEqualTo(warned);
            assertThat(vm.relatedReports()).extracting(RelatedReportRow::id)
                    .containsExactly(java.util.Arrays.stream(newestFirst.split(" ")).map(Integer::valueOf)
                            .toArray(Integer[]::new));
            assertThat(vm.relatedReports()).filteredOn(RelatedReportRow::currentReport)
                    .extracting(RelatedReportRow::id).containsExactly(opened);
        }
    }

    @ParameterizedTest(name = "the hospital wrote {0}")
    @CsvSource({"2018, 2018", "2018-07, 2018-07", "'', ''"})
    void shouldShowTheDateTheHospitalGave_onTheReportAndInItsVersions(String written, String shown) {
        var docs = org.mockito.Mockito.mock(HRMDocumentDao.class);
        var links = org.mockito.Mockito.mock(HRMDocumentToDemographicDao.class);
        HRMDocument opened = storedVersion(80, null, "2026-12-05");
        HRMDocument other = storedVersion(81, 80, "2026-12-06");
        for (HRMDocument row : List.of(opened, other)) {
            row.setTimeReceived(java.sql.Timestamp.valueOf("2026-12-23 20:46:18"));
            org.mockito.Mockito.when(docs.find(row.getId().intValue())).thenReturn(row);
        }
        org.mockito.Mockito.when(docs.findChildrenOfParent(80)).thenReturn(List.of(other));
        HRMReport file = message("20261201100000");
        org.mockito.Mockito.when(file.getStatedDate()).thenReturn(written.isEmpty() ? null
                : new HRMReport.StatedDate(java.util.Calendar.getInstance(), written));
        var security = org.mockito.Mockito.mock(SecurityInfoManager.class);
        org.mockito.Mockito.when(security.hasPrivilege(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.<String>any())).thenReturn(true);
        org.mockito.Mockito.when(security.hasPrivilegeReadOnly(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.<String>any())).thenReturn(true);
        var assembler = new HrmReportDisplayViewModelAssembler(docs, links,
                org.mockito.Mockito.mock(HRMDocumentToProviderDao.class), null, null, null, null, null, null,
                new HrmVersionService(docs, links, security), security);

        try (var parser = org.mockito.Mockito.mockStatic(HRMReportParser.class)) {
            parser.when(() -> HRMReportParser.parseReport(
                    org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString())).thenReturn(file);

            HrmReportDisplayViewModel vm = assembler.assemble(org.mockito.Mockito.mock(LoggedInInfo.class),
                    new HrmReportDisplayRequest(80, null, null, false, true, "999998", "N"), opened, file, List.of(),
                    java.util.Locale.ENGLISH);

            assertThat(vm.reportDateDisplay()).isEqualTo(shown);
            assertThat(vm.relatedReports()).extracting(RelatedReportRow::reportDateDisplay).containsExactly(shown, shown);
        }
    }

    private static HRMDocument storedVersion(int id, Integer original, String eventDate) {
        var row = new HRMDocument();
        row.setId(id);
        row.setParentReport(original);
        row.setReportFile(id + ".xml");
        row.setReportDate(java.sql.Date.valueOf(eventDate));
        return row;
    }

    private static HRMReport message(String messageDate) {
        var report = org.mockito.Mockito.mock(HRMReport.class);
        org.mockito.Mockito.when(report.getMessageUniqueId()).thenReturn("^^^^^" + messageDate);
        return report;
    }

    @Test
    void shouldOmitHtmlWrapperAndFormAndDisableUnlinkedButtons_whenRenderedInline(@TempDir Path tempDir)
            throws Exception {
        HrmReportDisplayViewModel inlineVm = sampleViewModel(true, false, BinaryPreviewKind.NONE, 2);

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(DISPLAY_JSP)
                .grantRole("doctor", "x")
                .start()) {
            JspRenderServer.RenderedPage page = server.render(DISPLAY_JSP, req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                req.setAttribute("hrmReportViewModel", inlineVm);
            }).assertOk();
            String rawBody = page.body();

            assertThat(rawBody).doesNotContain("<!DOCTYPE");
            assertThat(rawBody).doesNotContain("<html");
            assertThat(rawBody).doesNotContain("<form");
            assertThat(rawBody).contains("data-on-click=\"hrm.print\"").contains("data-report-id=\"88\"");

            Document html = page.document();
            assertThat(html.getElementById("msgBtn_88").hasAttr("disabled")).isTrue();
            assertThat(html.getElementById("mainTickler_88").hasAttr("disabled")).isTrue();
            assertThat(html.getElementById("mainEchart_88").hasAttr("disabled")).isTrue();
            assertThat(html.getElementById("mainMaster_88").hasAttr("disabled")).isTrue();
            assertThat(html.getElementById("mainApptHistory_88").hasAttr("disabled")).isTrue();
            assertThat(html.getElementById("commentBox").text()).contains("Displaying 2 comments");
        }
    }

    @ParameterizedTest(name = "in the inbox: {0}")
    @ValueSource(booleans = {false, true})
    void shouldNotOfferPrint_whenAttachmentTypeCannotBePrinted(boolean inline, @TempDir Path tempDir) throws Exception {
        HrmReportDisplayViewModel vm = sampleViewModel(inline, true, BinaryPreviewKind.DOWNLOAD_ONLY, false, 1);

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(DISPLAY_JSP)
                .grantRole("doctor", "x")
                .start()) {
            Document html = server.render(DISPLAY_JSP, req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                req.setAttribute("hrmReportViewModel", vm);
            }).assertOk().document();

            assertThat(html.select("#carlos-hrm-action-bar [value=Print]")).isEmpty();
            assertThat(html.select("form[action$=/hospitalReportManager/PrintHRMReport]")).isEmpty();
            assertThat(html.select("#hrmReportContent a[href*=HRMDownloadFile]")).hasSize(1);
            assertThat(html.getElementById("hrmReportContent").text()).contains("CARLOS cannot print this attachment");
        }
    }

    @Test
    void shouldRenderInlineRefusalBanner_whenAccessRefused(@TempDir Path tempDir) throws Exception {
        HrmReportDisplayViewModel refused = HrmReportDisplayViewModel.refused(88, true, false);

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(DISPLAY_JSP)
                .grantRole("doctor", "x")
                .start()) {
            Document html = server.render(DISPLAY_JSP, req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                req.setAttribute("hrmReportViewModel", refused);
            }).assertOk().document();

            assertThat(html.select("div.hrm-report-refused[role=alert]")).hasSize(1);
            assertThat(html.getElementById("hrmReportContent")).isNull();
        }
    }

    @ParameterizedTest(name = "too large: {0}")
    @CsvSource({"true, 'This report is larger than 64 MB, so CARLOS cannot display it.'",
            "false, 'This lab report could not be read, so it cannot be displayed.'"})
    void shouldSayWhyTheReportDoesNotOpen_whenItsFileIsTooLargeOrDamaged(
            boolean tooLarge, String expected, @TempDir Path tempDir) throws Exception {
        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(DISPLAY_JSP)
                .grantRole("doctor", "x")
                .start()) {
            Document html = server.render(DISPLAY_JSP, req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                req.setAttribute("hrmReportViewModel", HrmReportDisplayViewModel.unparseable(88, false, true));
                req.setAttribute("hrmReportTooLarge", tooLarge);
            }).assertOk().document();

            assertThat(html.select("#hrmdoc_88 [role=alert]").text()).startsWith(expected).contains("CARLOS administrator");
        }
    }

    @Test
    void shouldExplainReportStatusesInThePatientList_whenCodesAreSent(@TempDir Path tempDir) throws Exception {
        String page = "/WEB-INF/jsp/hospitalReportManager/displayHRMDocList.jsp";
        var rows = List.of("C", "S", "P", "A", "<FAKE>", "").stream()
                .map(code -> new HrmDocumentListRow("88", "FAKE", "", code, "", "", "", "", ""))
                .toList();
        try (JspRenderServer server = JspRenderServer.builder(tempDir).jsp(page).grantRole("doctor", "x").start()) {
            Document html = server.render(page, req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                req.setAttribute("hrmDocListViewModel", new HrmDocumentListViewModel("42", null, false, rows));
            }).assertOk().document();
            assertThat(html.select("#tblHRM tbody td:nth-child(3)").eachText()).containsExactly(
                    "Cancelled", "Signed / final", "Preliminary", "Amended", "Undefined (<FAKE>)", "Not provided");
        }
    }

    @ParameterizedTest(name = "status {0}")
    @CsvSource(delimiter = '|', value = {
            "C | alert-danger | This HRM report has been cancelled by the sending facility.",
            "D | alert-info | The sending facility gave this HRM report the status D. The HRM standard does not define this status. Check with the sending facility before you rely on this report.",
            "S | | "})
    void shouldTellTheReaderWhatTheStatusMeans_whenReportOpens(
            String status, String alertClass, String expected, @TempDir Path tempDir) throws Exception {
        HrmReportDisplayViewModel vm = sampleViewModel(false, true, BinaryPreviewKind.NONE, 1);

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(DISPLAY_JSP)
                .grantRole("doctor", "x")
                .start()) {
            Document html = server.render(DISPLAY_JSP, req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                req.setAttribute("hrmReportViewModel", vm);
                req.setAttribute("hrmStatusBanner", HrmReportStatusBanner.classify(status));
            }).assertOk().document();

            Element banner = html.getElementById("carlos-hrm-status-banner");
            if (expected == null) {
                assertThat(banner).isNull();
            } else {
                assertThat(banner.text()).isEqualTo(expected);
                assertThat(banner.classNames()).contains(alertClass);
            }
        }
    }

    @Test
    void shouldKeepInboxWindowAndPatient_whenFollowingARelatedReport(@TempDir Path tempDir) throws Exception {
        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(DISPLAY_JSP)
                .grantRole("doctor", "x")
                .start()) {
            HrmReportDisplayRequest fromInboxWindow = requestOf(renderReport(
                    server, sampleViewModel(false, true, BinaryPreviewKind.NONE, 1))
                    .selectFirst("#carlos-hrm-similar-notice88 a").attr("href"));

            assertThat(fromInboxWindow.reportId()).isEqualTo(87);
            assertThat(fromInboxWindow.inWindow()).isTrue();
            // The related report opens for the same patient when it is filed to them, else for its own.
            assertThat(HRMReportPatientLink.choose(List.of(patientLink(4141), patientLink(4242)),
                    fromInboxWindow.requestedDemographicNo()).getDemographicNo()).isEqualTo(4242);
            assertThat(HRMReportPatientLink.choose(List.of(patientLink(4141)),
                    fromInboxWindow.requestedDemographicNo()).getDemographicNo()).isEqualTo(4141);

            HrmReportDisplayRequest fromUnfiledCard = requestOf(renderReport(
                    server, sampleViewModel(true, false, BinaryPreviewKind.NONE, 1))
                    .selectFirst("#carlos-hrm-similar-notice88 a").attr("href"));

            assertThat(fromUnfiledCard.reportId()).isEqualTo(87);
            assertThat(fromUnfiledCard.inWindow()).isFalse();
            assertThat(fromUnfiledCard.requestedDemographicNo()).isNull();
        }
    }

    @ParameterizedTest(name = "{0} with checksum {1}")
    @CsvSource({"PDF, hash-88, 2", "PDF, '', 2", "IMAGE, hash-88, 2", "IMAGE, '', 2",
            "DOWNLOAD_ONLY, hash-88, 1", "DOWNLOAD_ONLY, '', 1"})
    void shouldRequestTheAttachmentOfTheOpenReport_withOrWithoutStoredChecksum(
            BinaryPreviewKind kind, String checksum, int links, @TempDir Path tempDir) throws Exception {
        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(DISPLAY_JSP)
                .grantRole("doctor", "x")
                .start()) {
            Document html = renderReport(server, sampleViewModel(false, true, kind, true, 1, checksum));

            List<String> urls = html.select("#hrmReportContent a, #hrmReportContent iframe, #hrmReportContent img")
                    .stream().map(element -> element.hasAttr("href") ? element.attr("href") : element.attr("src"))
                    .toList();
            assertThat(urls).hasSize(links).allSatisfy(url -> {
                assertThat(url).startsWith("/carlos/hospitalReportManager/HRMDownloadFile");
                var query = UriComponentsBuilder.fromUriString(url).build().getQueryParams();
                assertThat(query.get("hrmDocumentId")).containsExactly("88");
                assertThat(query.get("hash")).isEqualTo(checksum.isEmpty() ? null : List.of(checksum));
            });
        }
    }

    private static Document renderReport(JspRenderServer server, HrmReportDisplayViewModel vm) throws Exception {
        return server.render(DISPLAY_JSP, req -> {
            req.getSession().setAttribute("userrole", "doctor");
            req.getSession().setAttribute("user", "999998");
            req.setAttribute("hrmReportViewModel", vm);
        }).assertOk().document();
    }

    /** What the report page reads from a link of the rendered page. */
    private static HrmReportDisplayRequest requestOf(String href) {
        var request = new MockHttpServletRequest("GET", href);
        UriComponentsBuilder.fromUriString(href).build().getQueryParams()
                .forEach((name, values) -> request.addParameter(name, values.toArray(String[]::new)));
        return HrmReportDisplayRequest.from(request);
    }

    private static HRMDocumentToDemographic patientLink(int demographicNo) {
        var link = new HRMDocumentToDemographic();
        link.setDemographicNo(demographicNo);
        return link;
    }

    /** A report can be shown as a version of another by its number alone, without a stored link between the two. */
    @ParameterizedTest(name = "stored link {0}")
    @CsvSource({"true", "false"})
    void shouldOfferToSeparateTheReports_whenOneIsShownAsAVersionOfTheOther(boolean linked, @TempDir Path tempDir)
            throws Exception {
        HrmReportDisplayViewModel vm = sampleViewModel(
                false, true, BinaryPreviewKind.NONE, 1, linked ? RELATED : List.of());

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(DISPLAY_JSP)
                .grantRole("doctor", "x")
                .start()) {
            Document html = server.render(DISPLAY_JSP, req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                req.setAttribute("hrmReportViewModel", vm);
            }).assertOk().document();

            assertThat(html.select("#carlos-hrm-similar-notice88 button").eachAttr("data-on-click"))
                    .containsExactly("hrm.detachReport");
            assertThat(html.select("#carlos-hrm-similar-notice88 button").eachAttr("data-report-id"))
                    .containsExactly("88");
            assertThat(html.select("#carlos-hrm-similar-notice88 li")).hasSize(linked ? 2 : 0);
        }
    }

    /** Staff corrected the chart of an earlier version, and the hospital's next version came to the former chart. */
    @ParameterizedTest(name = "moved {0} to chart {1}")
    @CsvSource(quoteCharacter = '"', value = {
            "false, \"\",   \"\",              A CARLOS user removed another version of this report from this chart.",
            "true,  \"\",   \"\",              from this chart to the chart of another patient.",
            "true,  4343, \"FAKE-O'Right, <b>One\", \"from this chart to the chart of FAKE-O'Right, <b>One.\""})
    void shouldSayThatStaffCorrectedTheChart_whenAnotherVersionWasTakenOutOfIt(
            boolean moved, String chart, String name, String text, @TempDir Path tempDir) throws Exception {
        HrmReportDisplayViewModel vm = sampleViewModel(true, true, BinaryPreviewKind.NONE, true, 1, "hash-88",
                RELATED, new ChartCorrection(moved, chart, name));

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(DISPLAY_JSP)
                .grantRole("doctor", "x")
                .start()) {
            Element notice = renderReport(server, vm).getElementById("carlos-hrm-chart-correction88");

            assertThat(notice.text()).contains(text);
            assertThat(notice.select("button")).hasSize(chart.isEmpty() ? 0 : 1).allSatisfy(button -> {
                assertThat(button.attr("data-on-click")).isEqualTo("hrm.fileWithOtherVersion");
                assertThat(button.attr("data-report-id")).isEqualTo("88");
                assertThat(button.attr("data-demographic-no")).isEqualTo(chart);
                assertThat(button.attr("data-demographic-name")).isEqualTo(name);
            });
        }
    }

    private static final List<RelatedReportRow> RELATED = List.of(
            new RelatedReportRow(88, true, "2026-10-14", "Current"),
            new RelatedReportRow(87, false, "2026-10-10", "Prior"));

    private static HrmReportDisplayViewModel sampleViewModel(
            boolean inline, boolean linked, BinaryPreviewKind kind, int commentCount) {
        return sampleViewModel(inline, linked, kind, true, commentCount);
    }

    private static HrmReportDisplayViewModel sampleViewModel(
            boolean inline, boolean linked, BinaryPreviewKind kind, boolean printable, int commentCount) {
        return sampleViewModel(inline, linked, kind, printable, commentCount, "hash-88");
    }

    private static HrmReportDisplayViewModel sampleViewModel(
            boolean inline, boolean linked, BinaryPreviewKind kind, boolean printable, int commentCount,
            String checksum) {
        return sampleViewModel(inline, linked, kind, printable, commentCount, checksum, RELATED);
    }

    private static HrmReportDisplayViewModel sampleViewModel(boolean inline, boolean linked, BinaryPreviewKind kind,
            int commentCount, List<RelatedReportRow> related) {
        return sampleViewModel(inline, linked, kind, true, commentCount, "hash-88", related);
    }

    private static HrmReportDisplayViewModel sampleViewModel(
            boolean inline, boolean linked, BinaryPreviewKind kind, boolean printable, int commentCount,
            String checksum, List<RelatedReportRow> related) {
        return sampleViewModel(inline, linked, kind, printable, commentCount, checksum, related, null);
    }

    private static HrmReportDisplayViewModel sampleViewModel(
            boolean inline, boolean linked, BinaryPreviewKind kind, boolean printable, int commentCount,
            String checksum, List<RelatedReportRow> related, ChartCorrection correction) {
        List<CommentRow> comments = commentCount == 1
                ? List.of(new CommentRow(701, "999998", "FAKE-Doc", "FAKE note", "2026-10-15 10:00"))
                : List.of(
                        new CommentRow(701, "999998", "FAKE-Doc", "FAKE note 1", "2026-10-15 10:00"),
                        new CommentRow(702, "999998", "FAKE-Doc", "FAKE note 2", "2026-10-15 11:00"));
        return new HrmReportDisplayViewModel(
                false, false, inline, !inline, 88,
                "2026-10-14", "2026-10-15 09:00:00", "Medical Records Report", "Discharge Summary", "Signed",
                "FAKE Hospital", "FAC-88", "FAKE Author, MD", "MSG-88",
                "FAKE-Patient, FAKE-One", "1980-01-01", "F", "1234567890", "AB",
                "123 FAKE St", "555-0100",
                linked, linked ? "4242" : "", linked ? "FAKE-Patient, FAKE-One" : "",
                false, true, 1,
                kind, printable, kind == BinaryPreviewKind.PDF ? "pdf" : "", checksum,
                "FAKE report text line 1\nFAKE report text line 2",
                "FAKE discharge summary", 255, "Too long",
                2, "Cardiology", "", "", correction, "999998", "N", "2026-12-19", true,
                List.of(new AssignedProviderRow(301, "999998", "FAKE-Provider", false, "")),
                List.of(new SubClassRow(401, "Cardiology", "CARD", "Cardiology Consult", "2026-10-14", false)),
                List.of(new AccompanyingObservationRow("ECG", "ECG", "Normal sinus rhythm", "2026-10-14")),
                related,
                comments,
                List.of(new CategoryChoiceRow(2, "Cardiology"), new CategoryChoiceRow(3, "Surgery")),
                List.of(
                        new VersionHistoryRow(88, "2026-10-14", "2026-10-15", "v2"),
                        new VersionHistoryRow(87, "", "2026-10-10", "v1")));
    }
}
