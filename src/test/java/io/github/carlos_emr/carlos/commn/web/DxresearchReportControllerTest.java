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
package io.github.carlos_emr.carlos.commn.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;
import io.github.carlos_emr.carlos.commn.model.DxRegistedPTInfo;
import io.github.carlos_emr.carlos.commn.model.Icd9;
import io.github.carlos_emr.carlos.commn.model.QuickList;
import io.github.carlos_emr.carlos.dxresearch.bean.dxCodeSearchBean;
import io.github.carlos_emr.carlos.dxresearch.bean.dxQuickListBean;
import io.github.carlos_emr.carlos.dxresearch.bean.dxQuickListBeanHandler;
import io.github.carlos_emr.carlos.dxresearch.service.DiseaseRegistryReportService.Status;
import io.github.carlos_emr.carlos.managers.CodingSystemManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.export.DxResearchExcel;
import io.github.carlos_emr.carlos.report.export.ScopedExportDrafts;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * The report on the disease registry: the chosen codes, the search, the file and the description of a code.
 *
 * @since 2026-04-08
 */
@DisplayName("DxresearchReportController")
@Tag("unit")
@Tag("web")
@Tag("dxresearch")
class DxresearchReportControllerTest extends CarlosUnitTestBase {

    /** The user that {@link PageServletFixture} signs in. */
    private static final String USER = "999998";
    private static final String OPEN = "/report/DxresearchReport";
    private static final String SEARCH = "/report/DxresearchReportSearch";
    private static final String DOWNLOAD = "/report/DxresearchReportDownload";
    private static final String ADD = "/report/DxresearchReportAddCode";
    private static final String CLEAR = "/report/DxresearchReportClearCodes";
    private static final String DESCRIBE = "/report/DxresearchReportEditDescription";
    private static final Map<String, String> DESCRIPTION = Map.of("editingCodeType", "icd9", "editingCodeCode", "250",
            "editingCodeDesc", "FAKE description");

    private SecurityInfoManager rights;
    private DxresearchDAO registry;
    private MyGroupDao groups;
    private CodingSystemManager codingSystems;
    private QuickListDao quickLists;
    private PageServletFixture pages;
    private final MockHttpSession session = new MockHttpSession();
    private MockHttpServletRequest request;

    @BeforeEach
    void prepare() {
        rights = createAndRegisterMock(SecurityInfoManager.class);
        registry = createAndRegisterMock(DxresearchDAO.class);
        createAndRegisterMock(ProviderDao.class);
        groups = createAndRegisterMock(MyGroupDao.class);
        codingSystems = createAndRegisterMock(CodingSystemManager.class);
        quickLists = createAndRegisterMock(QuickListDao.class);
        allow("_report", "r", true);
        allow("_admin", "w", true);
        PageServletFixture.signIn(session);
        pages = PageServletFixture.withRegisteredMocks(DxresearchReportController.class);
    }

    @AfterEach
    void release() {
        pages.close();
    }

    private void allow(String object, String level, boolean allowed) {
        when(rights.hasPrivilege(any(), eq(object), eq(level), any())).thenReturn(allowed);
    }

    private MockHttpServletResponse send(String verb, String address, Map<String, String> values) throws Exception {
        request = pages.request(verb, address);
        request.setSession(session);
        values.forEach(request::setParameter);
        return pages.send(request);
    }

    private MockHttpServletResponse search(Status status, String provider) throws Exception {
        return send("GET", SEARCH, Map.of("SearchBy", status.name(), "provider_no", provider));
    }

    private void assertPage(MockHttpServletResponse response) {
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/oscarReport/oscarReportDxReg.jsp");
    }

    private void assertReportOpened(MockHttpServletResponse response) {
        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/report/DxresearchReport");
    }

    private static DxRegistedPTInfo patient(String firstName) {
        return new DxRegistedPTInfo(firstName, "FAKE-Last", "X", "2000-01-01", "555-0100", "FAKE-HIN",
                "icd9", "250", "2026-01-01", "2026-08-06", "A");
    }

    private static dxCodeSearchBean code(String system, String value) {
        dxCodeSearchBean code = new dxCodeSearchBean("Description " + value, value);
        code.setType(system);
        return code;
    }

    private List<Tuple> chosenCodes() {
        return ((List<?>) session.getAttribute("codeSearch")).stream().map(dxCodeSearchBean.class::cast)
                .map(code -> tuple(code.getType(), code.getDxSearchCode())).toList();
    }

    @Test
    void shouldOpenWithoutPatients_untilTheUserSearches() throws Exception {
        assertPage(send("GET", OPEN, Map.of()));

        assertThat((List<?>) request.getAttribute("listview")).isEmpty();
        assertThat(request.getAttribute("radiostatus")).isEqualTo(Status.ALL);
        assertThat(session.getAttribute("listview")).isNull();
        verifyNoInteractions(registry);
    }

    @Nested
    @DisplayName("Search")
    class Search {

        /** Each status asks its own query, for the chosen codes. */
        @ParameterizedTest
        @EnumSource(Status.class)
        void shouldListThePatients_ofEachStatus(Status status) throws Exception {
            List<dxCodeSearchBean> codes = List.of(code("icd9", "250"));
            session.setAttribute("codeSearch", codes);
            List<String> doctors = List.of("999998");
            when(registry.patientRegistedDistincted(codes, doctors)).thenReturn(List.of(patient("DISTINCT")));
            when(registry.patientRegistedAll(codes, doctors)).thenReturn(List.of(patient("ALL")));
            when(registry.patientRegistedActive(codes, doctors)).thenReturn(List.of(patient("ACTIVE")));
            when(registry.patientRegistedDeleted(codes, doctors)).thenReturn(List.of(patient("DELETED")));
            when(registry.patientRegistedResolve(codes, doctors)).thenReturn(List.of(patient("RESOLVED")));

            assertPage(search(status, "999998"));

            assertThat((List<?>) request.getAttribute("listview")).extracting("strFirstName").isEqualTo(List.of(status.name()));
            assertThat(request.getAttribute("radiostatus")).isEqualTo(status);
            assertThat(session.getAttribute("listview")).isNull();

            assertPage(send("GET", OPEN, Map.of()));
            assertThat(request.getAttribute("radiostatus")).as("the choice stays for the next visit").isEqualTo(status);
        }

        @Test
        void shouldAskForEveryProvider_whenTheUserChoosesAll() throws Exception {
            assertPage(search(Status.ALL, "*"));

            verify(registry).patientRegistedAll(List.of(), List.of("*"));
        }

        @Test
        void shouldShowAnEmptyList_whenTheRegistryHasNobody() throws Exception {
            when(registry.patientRegistedAll(any(), any())).thenReturn(null);

            assertPage(search(Status.ALL, "999998"));

            assertThat((List<?>) request.getAttribute("listview")).isEmpty();
            assertThat(request.getAttribute("dxExportToken")).isNull();
            assertThat(request.getAttribute("dxReportUnknownGroup")).isEqualTo(false);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "<script>alert(1)</script>", "1' OR '1'='1", "1234567", "abc-xyz!", "DROP TABLE;", "a b c",
                "${jndi:ldap://evil}", "../etc/passwd"})
        void shouldRefuse_anInvalidProvider(String provider) throws Exception {
            for (Status status : Status.values()) {
                assertThat(search(status, provider).getStatus()).as(status.name()).isEqualTo(400);
            }
            verifyNoInteractions(registry);
        }

        @Test
        void shouldRefuse_withoutProviderOrStatus() throws Exception {
            assertThat(send("GET", SEARCH, Map.of("SearchBy", "ALL")).getStatus()).isEqualTo(400);
            assertThat(send("GET", SEARCH, Map.of("provider_no", "999998")).getStatus()).isEqualTo(400);
            assertThat(send("GET", SEARCH, Map.of("provider_no", "999998", "SearchBy", "FAKE")).getStatus()).isEqualTo(400);
            verifyNoInteractions(registry);
        }

        /** The administration page accepts any name, and the list of this page offers every stored group. */
        @ParameterizedTest
        @CsvSource({"ALL, IT Support", "ALL, Dr-Smith", "ALL, Team A.", "ALL, Équipe 1", "DISTINCT, IT Support",
                "DELETED, IT Support", "ACTIVE, IT Support", "RESOLVED, IT Support"})
        void shouldAskForTheMembers_ofAGroupWithAnyName(Status status, String group) throws Exception {
            when(groups.getGroupDoctors(group)).thenReturn(List.of("doc1", "doc2"));

            assertPage(search(status, "_grp_" + group));

            List<String> members = List.of("doc1", "doc2");
            switch (status) {
                case DISTINCT -> verify(registry).patientRegistedDistincted(List.of(), members);
                case ALL -> verify(registry).patientRegistedAll(List.of(), members);
                case ACTIVE -> verify(registry).patientRegistedActive(List.of(), members);
                case DELETED -> verify(registry).patientRegistedDeleted(List.of(), members);
                case RESOLVED -> verify(registry).patientRegistedResolve(List.of(), members);
            }
            assertThat(request.getAttribute("dxReportUnknownGroup")).isEqualTo(false);
        }

        /** The lookup answers {@code null} for a group without members, and a deleted group leaves nothing else behind. */
        @ParameterizedTest
        @ValueSource(strings = {"_grp_FAKE gone", "_grp_", "_grp_<script>x</script>"})
        void shouldSayThatTheGroupWasNotFound_whenItHasNoProviders(String group) throws Exception {
            when(groups.getGroupDoctors(anyString())).thenReturn(null);
            for (Status status : Status.values()) {
                assertPage(search(status, group));

                assertThat(request.getAttribute("dxReportUnknownGroup")).as(status.name()).isEqualTo(true);
                assertThat((List<?>) request.getAttribute("listview")).as(status.name()).isEmpty();
                assertThat(request.getAttribute("radiostatus")).isEqualTo(status);
            }
            verifyNoInteractions(registry);
        }
    }

    @Nested
    @DisplayName("Download")
    class Download {

        private String token(String user, DxRegistedPTInfo patient) {
            return ScopedExportDrafts.putDxRegistry(session, user, List.of(patient)).orElseThrow();
        }

        @Test
        void shouldSendTheWorkbook_ofTheListOnThePage() throws Exception {
            MockHttpServletResponse file = send("POST", DOWNLOAD, Map.of("exportToken", token(USER, patient("FAKE-First"))));

            assertThat(file.getStatus()).isEqualTo(200);
            assertThat(file.getContentType()).startsWith("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            assertThat(file.getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"dxResearchReport.xlsx\"");
            assertThat(file.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(file.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(file.getContentAsByteArray()).startsWith((byte) 0x50, (byte) 0x4B, (byte) 0x03, (byte) 0x04);
            assertThat(file.getContentLengthLong()).isEqualTo(file.getContentAsByteArray().length);
            verifyNoInteractions(quickLists);
        }

        @Test
        void shouldSendTheListOfItsOwnWindow_whenASecondOneHasSearched() throws Exception {
            when(registry.patientRegistedAll(any(), any())).thenReturn(List.of(patient("CohortAlpha")));
            when(registry.patientRegistedActive(any(), any())).thenReturn(List.of(patient("CohortBeta")));
            search(Status.ALL, USER);
            String first = (String) request.getAttribute("dxExportToken");
            search(Status.ACTIVE, USER);
            String second = (String) request.getAttribute("dxExportToken");
            assertThat(second).isNotBlank().isNotEqualTo(first);

            MockHttpServletResponse file = send("POST", DOWNLOAD, Map.of("exportToken", first));

            assertThat(file.getStatus()).isEqualTo(200);
            assertThat(text(file.getContentAsByteArray())).contains("CohortAlpha").doesNotContain("CohortBeta");
        }

        private static String text(byte[] workbook) throws IOException {
            StringBuilder xml = new StringBuilder();
            try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(workbook))) {
                for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                    if (entry.getName().endsWith(".xml")) {
                        xml.append(new String(zip.readAllBytes(), StandardCharsets.UTF_8));
                    }
                }
            }
            return xml.toString();
        }

        @Test
        void shouldRefuse_aMissingOrUnreadableToken() throws Exception {
            assertThat(send("POST", DOWNLOAD, Map.of()).getStatus()).isEqualTo(400);
            MockHttpServletResponse unreadable = send("POST", DOWNLOAD, Map.of("exportToken", "../etc/passwd"));
            assertThat(unreadable.getStatus()).isEqualTo(400);
            assertThat(unreadable.getHeader("Content-Disposition")).isNull();
        }

        @Test
        void shouldAnswerGone_forAnUnknownListOrTheListOfAnotherUser() throws Exception {
            for (String token : List.of("0".repeat(64), token("101", patient("FAKE-First")))) {
                MockHttpServletResponse gone = send("POST", DOWNLOAD, Map.of("exportToken", token));

                assertThat(gone.getStatus()).isEqualTo(410);
                assertThat(gone.getHeader("Content-Disposition")).isNull();
                assertThat(gone.getContentAsByteArray()).isEmpty();
            }
        }

        @Test
        void shouldAnswerAnErrorWithoutAFile_whenTheWorkbookCannotBeWritten() throws Exception {
            String token = token(USER, patient("FAKE-First"));
            try (MockedStatic<DxResearchExcel> excel = mockStatic(DxResearchExcel.class)) {
                excel.when(() -> DxResearchExcel.write(any(), any())).thenThrow(new IOException("FAKE disk full"));

                MockHttpServletResponse failed = send("POST", DOWNLOAD, Map.of("exportToken", token));

                assertThat(failed.getStatus()).isEqualTo(500);
                assertThat(failed.getHeader("Content-Disposition")).isNull();
            }
        }
    }

    @Nested
    @DisplayName("The chosen codes")
    class Codes {

        @ParameterizedTest
        @ValueSource(strings = {"<script>alert(1)</script>", "12345678901"})
        void shouldRefuse_whatCannotBeACode(String typed) throws Exception {
            assertThat(send("POST", ADD, Map.of("codesearch", typed, "codesystem", "icd9")).getStatus()).isEqualTo(400);

            assertThat(session.getAttribute("codeSearch")).isNull();
            verifyNoInteractions(codingSystems);
        }

        @Test
        void shouldAddNothing_forAnUnknownCodeOrCodingSystem() throws Exception {
            assertReportOpened(send("POST", ADD, Map.of("codesearch", "250", "codesystem", "icd9")));
            assertReportOpened(send("POST", ADD, Map.of("codesearch", "250", "codesystem", "FAKE")));

            assertThat(chosenCodes()).isEmpty();
            verify(codingSystems, never()).getCodeDescription(eq("fake"), any());
        }

        @Test
        void shouldForgetTheCodes_whenTheUserClearsThem() throws Exception {
            session.setAttribute("codeSearch", new ArrayList<>(List.of(code("icd9", "401"))));

            assertReportOpened(send("POST", CLEAR, Map.of()));
            assertReportOpened(send("POST", CLEAR, Map.of()));
            assertPage(send("GET", OPEN, Map.of()));

            assertThat((List<?>) request.getAttribute("codeSearch")).isEmpty();
        }

        @Test
        void shouldAddEveryNamedListCodeOnce_acrossRepeatedApplications() throws Exception {
            List<dxCodeSearchBean> stored = List.of(code("icd9", "250"), code("icd9", "401"), code("icd9", "250"));
            when(registry.getQuickListItems("Clinic \"A\"&")).thenReturn(stored);
            session.setAttribute("codeSearch", List.of(code("icd9", "401")));

            assertReportOpened(send("POST", ADD, Map.of("quickListName", "Clinic \"A\"&")));
            assertReportOpened(send("POST", ADD, Map.of("quickListName", "Clinic \"A\"&")));

            assertThat(chosenCodes()).containsExactly(tuple("icd9", "250"), tuple("icd9", "401"));
            assertThat(stored).hasSize(3);
            verify(registry, times(2)).getQuickListItems("Clinic \"A\"&");
        }

        @ParameterizedTest
        @ValueSource(strings = {"icd9", " ICD9 "})
        void shouldPreserveSameNumberInDifferentCodingSystems_whenMergingManualAndListCodes(String system) throws Exception {
            when(registry.getQuickListItems("Diabetes")).thenReturn(List.of(code("icd9", "250")));
            when(codingSystems.getCodeDescription("icd9", "250")).thenReturn("Diabetes mellitus");
            session.setAttribute("codeSearch", List.of(code("icd10", "250")));

            assertReportOpened(send("POST", ADD, Map.of("codesystem", system, "codesearch", "250", "quickListName", "Diabetes")));

            assertThat(chosenCodes()).containsExactly(tuple("icd9", "250"), tuple("icd10", "250"));
        }

        @Test
        void shouldAddTheCode_whenTheClinicUsesSnomed() throws Exception {
            when(codingSystems.getCodeDescription("SnomedCore", "73211009")).thenReturn("Diabetes mellitus");

            assertReportOpened(send("POST", ADD, Map.of("codesystem", "SnomedCore", "codesearch", "73211009")));

            assertThat(chosenCodes()).containsExactly(tuple("SnomedCore", "73211009"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"abc", "AbC", "ABC"})
        void shouldMergeAlphabeticCodeIgnoringCase_withoutMergingCodingSystems(String typed) throws Exception {
            when(registry.getQuickListItems("Alphabetic")).thenReturn(List.of(code("ichppccode", "ABC")));
            when(codingSystems.getCodeDescription("ichppccode", typed)).thenReturn("Alphabetic code");
            session.setAttribute("codeSearch", List.of(code("ichppccode", "abc"), code("icd10", "ABC")));
            Map<String, String> form = Map.of("codesystem", "ichppccode", "codesearch", typed, "quickListName", "Alphabetic");

            assertReportOpened(send("POST", ADD, form));
            assertReportOpened(send("POST", ADD, form));

            assertThat(chosenCodes()).containsExactly(tuple("ichppccode", "ABC"), tuple("icd10", "ABC"));
        }

        @Test
        void shouldRetainExistingCriteria_whenSelectedListHasNoItems() throws Exception {
            session.setAttribute("codeSearch", List.of(code("icd9", "401")));

            assertReportOpened(send("POST", ADD, Map.of("quickListName", "retired")));

            assertThat(chosenCodes()).containsExactly(tuple("icd9", "401"));
        }
    }

    /**
     * Issue #4547: the registry of a patient keeps lists in the session with a default one marked as chosen. The page of the
     * report showed that one, and the next Add of a single code added the whole list.
     */
    @Nested
    @DisplayName("The quick lists of the page")
    class QuickLists {

        @BeforeEach
        void prepareLists() {
            when(quickLists.findDistinct()).thenReturn(List.of("Diabetes", "Hypertension"));
            when(quickLists.findByCodingSystem(null)).thenReturn(List.of(
                    quickList("Diabetes", "250"), quickList("Hypertension", "401")));
        }

        @Test
        void shouldChooseNone_whenTheReportOpens() throws Exception {
            assertPage(send("GET", OPEN, Map.of()));

            assertThat(offered()).containsExactly(tuple("Diabetes", ""), tuple("Hypertension", ""));
            assertThat(session.getAttribute(DxresearchReportController.REPORT_QUICK_LISTS)).isNull();
        }

        @Test
        void shouldOfferANewList_afterTheReportWasOpened() throws Exception {
            assertPage(send("GET", OPEN, Map.of()));
            when(quickLists.findDistinct()).thenReturn(List.of("Diabetes", "Hypertension", "Asthma"));

            assertPage(search(Status.ALL, "999998"));

            assertThat(offered()).containsExactly(tuple("Diabetes", ""), tuple("Hypertension", ""), tuple("Asthma", ""));
        }

        @Test
        void shouldLeaveTheListsOfThePatientRegistryAlone_whenTheReportOpens() throws Exception {
            dxQuickListBeanHandler registryLists = new dxQuickListBeanHandler(quickLists, USER);
            session.setAttribute("allQuickLists", registryLists);

            assertPage(send("GET", OPEN, Map.of()));

            assertThat(session.getAttribute("allQuickLists")).isSameAs(registryLists);
            assertThat(request.getAttribute(DxresearchReportController.REPORT_QUICK_LISTS)).isNotSameAs(registryLists);
        }

        @Test
        void shouldAddOnlyTheTypedCode_whenNoListIsPosted() throws Exception {
            dxQuickListBeanHandler registryLists = new dxQuickListBeanHandler(quickLists, USER);
            assertThat(registryLists.getDxQuickListBeanVector()).as("the registry marks a default list")
                    .extracting("lastUsed").contains("Selected");
            session.setAttribute("allQuickLists", registryLists);
            when(codingSystems.getCodeDescription("icd9", "401")).thenReturn("Essential hypertension");

            assertReportOpened(send("POST", ADD, Map.of("codesystem", "icd9", "codesearch", "401")));

            assertThat(chosenCodes()).containsExactly(tuple("icd9", "401"));
            verify(registry, never()).getQuickListItems(argThat(name -> name != null && !name.isEmpty()));
        }

        private List<Tuple> offered() {
            dxQuickListBeanHandler lists = (dxQuickListBeanHandler) request.getAttribute(DxresearchReportController.REPORT_QUICK_LISTS);
            return ((List<?>) lists.getDxQuickListBeanVector()).stream().map(dxQuickListBean.class::cast)
                    .map(list -> tuple(list.getQuickListName(), list.getLastUsed())).toList();
        }

        private QuickList quickList(String name, String code) {
            QuickList row = new QuickList();
            row.setQuickListName(name);
            row.setCreatedByProvider(USER);
            row.setDxResearchCode(code);
            row.setCodingSystem("icd9");
            return row;
        }
    }

    /** The description is shown for the code in every chart and report. */
    @Nested
    @DisplayName("The description of a code")
    class Description {

        private final Icd9 stored = new Icd9();
        private Icd9Dao table;

        @BeforeEach
        void storeCode() {
            table = createAndRegisterMock(Icd9Dao.class);
            stored.setIcd9("250");
            stored.setDescription("Diabetes mellitus");
            when(table.findByCode("250")).thenReturn(stored);
        }

        @Test
        void shouldBeWritten_whenAnAdministratorPostsIt() throws Exception {
            assertReportOpened(send("POST", DESCRIBE, DESCRIPTION));

            assertThat(stored.getDescription()).isEqualTo("FAKE description");
            verify(table).merge(stored);
            assertThat(session.getAttribute("editingCodeDesc")).isEqualTo("FAKE description");
        }

        @ParameterizedTest
        @CsvSource({"icd9, 999", "FAKE, 250", "'', 250"})
        void shouldAnswerNotFound_forAnUnknownCodeOrCodingSystem(String system, String code) throws Exception {
            assertThat(send("POST", DESCRIBE, Map.of("editingCodeType", system, "editingCodeCode", code,
                    "editingCodeDesc", "FAKE")).getStatus()).isEqualTo(404);

            verify(table, never()).merge(any());
            assertThat(session.getAttribute("editingCodeDesc")).isNull();
        }

        @Test
        void shouldBeRefused_withoutTheRightToAdminister() throws Exception {
            allow("_admin", "w", false);

            assertThat(send("POST", DESCRIBE, DESCRIPTION).getStatus()).isEqualTo(403);

            verifyNoInteractions(table);
        }

        @ParameterizedTest
        @ValueSource(strings = {"GET", "HEAD"})
        void shouldBeRefused_forALink(String verb) throws Exception {
            MockHttpServletResponse refused = send(verb, DESCRIBE, DESCRIPTION);

            assertThat(refused.getStatus()).isEqualTo(405);
            assertThat(refused.getHeader("Allow")).isEqualTo("POST");
            verifyNoInteractions(table);
        }
    }

    @ParameterizedTest
    @CsvSource({"GET," + OPEN, "GET," + SEARCH, "POST," + DOWNLOAD, "POST," + ADD, "POST," + CLEAR, "POST," + DESCRIBE})
    void shouldRefuse_withoutTheRightToReports(String verb, String address) throws Exception {
        allow("_report", "r", false);
        session.setAttribute("codeSearch", List.of(code("icd9", "401")));

        assertThat(send(verb, address, Map.of("SearchBy", "ALL", "provider_no", "*")).getStatus()).isEqualTo(403);

        verifyNoInteractions(registry, codingSystems);
        assertThat(chosenCodes()).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {DOWNLOAD, ADD, CLEAR})
    void shouldRefuseALink_whereTheUserPressesAButton(String address) throws Exception {
        assertThat(send("GET", address, Map.of()).getStatus()).isEqualTo(405);
    }
}
