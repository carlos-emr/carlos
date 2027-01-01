/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 * <p>
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

package io.github.carlos_emr.carlos.encounter.pageUtil;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.commn.dao.CVCMappingDao;
import io.github.carlos_emr.carlos.commn.model.CVCMapping;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.Prevention;
import io.github.carlos_emr.carlos.prevention.PreventionDS;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Covers the eChart Preventions box row links: each row opens its prevention directly for providers
 * with {@code _prevention w}, and falls back to the full list for read-only providers.
 */
@Tag("unit")
@Tag("prevention")
@DisplayName("eChart Preventions box row links")
class EctDisplayPrevention2ActionUnitTest {

    private static final String LIST_HANDLER =
            "popupPage(700, 960,'prevention42','/carlos/prevention/ViewPreventionIndex?demographic_no=42');return false;";

    @Test
    void shouldSelectNewestClinicalDate_whenMergedHistoriesAreAppendedOutOfOrder() {
        Map<String, Object> recent = history("10", new java.util.Date(2000));
        Map<String, Object> older = history("99", new java.util.Date(1000));
        assertThat(EctDisplayPrevention2Action.newestPrevention(List.of(recent, older))).isSameAs(recent);
        assertThat(EctDisplayPrevention2Action.newestPrevention(List.of(older, recent))).isSameAs(recent);
    }

    @Test
    void shouldBreakEqualDateTiesByNumericId_withLegacyCalendarDates() {
        java.util.Calendar calendar = new java.util.GregorianCalendar();
        calendar.setTimeInMillis(1000);
        Map<String, Object> newerId = history("100", calendar);
        assertThat(EctDisplayPrevention2Action.newestPrevention(
                List.of(newerId, history("99", new java.util.Date(1000))))).isSameAs(newerId);
    }

    @Test
    void shouldPreferKnownDates_whenOtherRecordsHaveNoDate() {
        Map<String, Object> dated = history("1", new java.util.Date(1000));
        assertThat(EctDisplayPrevention2Action.newestPrevention(List.of(dated, history("999", null))))
                .isSameAs(dated);
        assertThat(EctDisplayPrevention2Action.preventionDate(history("999", null))).isNull();
    }

    @Test
    void shouldResolveNewestPrevention_whenRecordsAreUndatedOrHistoryIsEmpty() {
        Map<String, Object> newestId = history("100", null);
        assertThat(EctDisplayPrevention2Action.newestPrevention(List.of(newestId, history("99", null))))
                .isSameAs(newestId);
        assertThat(EctDisplayPrevention2Action.newestPrevention(List.of())).isNull();
    }

    private static Map<String, Object> history(String id, Object date) {
        Map<String, Object> record = new HashMap<>();
        record.put("id", id);
        record.put("prevention_date_asDate", date);
        return record;
    }

    @Test
    void shouldKeepNativeLatestRecordAndLink_whenPartialMetadataHasNoImportMarker() {
        Map<String, Object> nativeRecord = history("41", java.sql.Date.valueOf("2019-01-01"));
        nativeRecord.put("prevention_date_info", io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO
                .from(java.sql.Date.valueOf("2019-01-01"), "YYYY"));
        assertThat(EctDisplayPrevention2Action.hasUncertainTiming(List.of(nativeRecord))).isFalse();
        assertThat(EctDisplayPrevention2Action.newestPrevention(List.of(nativeRecord))).isSameAs(nativeRecord);
        assertThat(EctDisplayPrevention2Action.buildPreventionItemUrl("/carlos", "42", "Td", "Tetanus", null, "41", true))
                .contains("id=41", "demographic_no=42");
    }

    @Test
    void shouldRequireReview_whenLatestOrderingIncludesAPartialInterval() {
        Map<String, Object> partial = history("41", null);
        partial.put("cds_imported", true);
        partial.put("prevention_date_info", io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO
                .from(java.sql.Date.valueOf("2019-01-01"), "YYYY"));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> EctDisplayPrevention2Action.newestPrevention(
                List.of(partial, history("42", java.sql.Date.valueOf("2019-05-01")))))
                .isInstanceOf(io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException.class);
    }

    @Test
    @DisplayName("should collect aliased and direct prevention records without extra database reads")
    void shouldCollectBatchedRecords_forDirectAndAliasedTypes() {
        assertThat(EctDisplayPrevention2Action.recordsForType(null, Map.of("Flu", List.of(history("1", null))))).isEmpty();
        assertThat(EctDisplayPrevention2Action.recordsForType("Flu", Map.of())).isEmpty();

        Map<String, Object> fluRow = history("10", new java.util.Date(1_000L));
        Map<String, Object> infRow = history("20", new java.util.Date(2_000L));
        Map<String, Object> papRow = history("30", new java.util.Date(3_000L));

        Map<String, List<Map<String, Object>>> byType = new HashMap<>();
        byType.put("Flu", List.of(fluRow));
        byType.put("Inf", List.of(infRow));
        byType.put("PAP", List.of(papRow));
        byType.put("Empty", List.of());

        assertThat(EctDisplayPrevention2Action.recordsForType("PAP", byType)).containsExactly(papRow);
        assertThat(EctDisplayPrevention2Action.recordsForType("Flu", byType)).containsExactlyInAnyOrder(fluRow, infRow);
        assertThat(EctDisplayPrevention2Action.recordsForType("Flu", Map.of("Flu", List.of(), "Inf", List.of()))).isEmpty();
    }

    @Test
    @DisplayName("should parse comma-separated hidden prevention names matching PreventionManager split rules")
    void shouldParseHiddenPreventionNames_handlingWhitespaceAndEmptyEntries() {
        assertThat(EctDisplayPrevention2Action.parseHiddenPreventionNames(null)).isEmpty();
        assertThat(EctDisplayPrevention2Action.parseHiddenPreventionNames("")).isEmpty();
        assertThat(EctDisplayPrevention2Action.parseHiddenPreventionNames(
                "Flu , \tPAP\n, \u000B\fHepB\r , , Td")).containsExactlyInAnyOrder("Flu", "PAP", "HepB", "Td");
    }

    @Nested
    @DisplayName("form URL")
    class FormUrl {

        @Test
        @DisplayName("should edit the newest record by id when the patient has one")
        void shouldBuildEditUrl_whenRecordExists() {
            String url = EctDisplayPrevention2Action.buildPreventionItemUrl(
                    "/carlos", "42", "Flu", "Flu shot", "46233009", "917", true);

            assertThat(url).isEqualTo("/carlos/prevention/ViewAddPreventionData?id=917&demographic_no=42");
        }

        @Test
        @DisplayName("should open a blank immunization form preset to the prevention when there is no record")
        void shouldBuildAddUrl_whenNoRecordExists() {
            String url = EctDisplayPrevention2Action.buildPreventionItemUrl(
                    "/carlos", "42", "Td", "Tetanus", "871729003", null, false);

            assertThat(url).isEqualTo("/carlos/prevention/ViewAddPreventionData?snomedId=871729003"
                    + "&prevention=Td&demographic_no=42&prevResultDesc=Tetanus");
        }

        @Test
        @DisplayName("should omit the SNOMED id and send an empty result description for a screening")
        void shouldOmitSnomedId_forScreeningWithoutCode() {
            String url = EctDisplayPrevention2Action.buildPreventionItemUrl(
                    "/carlos", "42", "PAP", null, null, null, false);

            assertThat(url).isEqualTo("/carlos/prevention/ViewAddPreventionData?prevention=PAP&demographic_no=42&prevResultDesc=");
        }

        @Test
        @DisplayName("should route through disambiguation when the prevention maps to several CVC vaccines")
        void shouldUseDisambiguationRoute_whenSeveralCvcMappings() {
            String url = EctDisplayPrevention2Action.buildPreventionItemUrl(
                    "/carlos", "42", "HepAB", "", "SCT1", null, true);

            assertThat(url).startsWith("/carlos/prevention/ViewAddPreventionDataDisambiguate?snomedId=SCT1&prevention=HepAB&");
        }

        @Test
        @DisplayName("should URI-encode query values containing quotes and ampersands")
        void shouldEncodePreventionName_forUriComponent() {
            String url = EctDisplayPrevention2Action.buildPreventionItemUrl(
                    "/carlos", "42", "O'Brien & \"Co\"", "a&b=c", null, null, false);

            assertThat(url).isEqualTo("/carlos/prevention/ViewAddPreventionData?prevention=O%27Brien%20%26%20%22Co%22"
                    + "&demographic_no=42&prevResultDesc=a%26b%3Dc");
        }
    }

    @Nested
    @DisplayName("popup handler")
    class PopupHandler {

        @Test
        @DisplayName("should keep quotes out of the onclick attribute and the window name first")
        void shouldEncodePreventionName_forJavaScriptAndUri() {
            String url = EctDisplayPrevention2Action.buildPreventionItemUrl(
                    "/carlos", "42", "O'Brien & \"Co\"", "x'y", null, null, false);

            String handler = EctDisplayPrevention2Action.buildPopupHandler("addPreventionData42", url);

            // The navbar writes the handler raw into onclick="..."; no quote may terminate
            // the attribute or the single-quoted JavaScript strings.
            assertThat(handler).doesNotContain("\"");
            assertThat(handler.chars().filter(c -> c == '\'').count()).isEqualTo(4);
            assertThat(handler).startsWith("popupPage(600,900,'addPreventionData42','").endsWith("');return false;");
            // LeftNavBarDisplay.jsp registers the first quoted token for the box refresh.
            Matcher window = Pattern.compile("'([^']*)'").matcher(handler);
            assertThat(window.find()).isTrue();
            assertThat(window.group(1)).isEqualTo("addPreventionData42");
        }
    }

    @Nested
    @DisplayName("navbar rows")
    class NavbarRows {

        @Test
        @DisplayName("should link each row to its own prevention when the provider can write preventions")
        void shouldLinkRowsToTheirPrevention_whenProviderCanWrite() throws Exception {
            CVCMappingDao cvcMappingDao = mock(CVCMappingDao.class);
            when(cvcMappingDao.findMultipleByOscarName("HepAB")).thenReturn(List.of(new CVCMapping(), new CVCMapping()));
            when(cvcMappingDao.findMultipleByOscarName("PAP")).thenReturn(List.of());

            NavBarDisplayDAO panel = render(true, cvcMappingDao);

            assertThat(panel.numItems()).isEqualTo(3);
            Map<String, String> handlers = handlersByTitle(panel);
            assertThat(handlers.get("Flu")).isEqualTo("popupPage(600,900,'addPreventionData42','"
                    + "\\/carlos\\/prevention\\/ViewAddPreventionData?id=917\\x26demographic_no=42');return false;");
            assertThat(handlers.get("PAP")).contains("ViewAddPreventionData?prevention=PAP").doesNotContain("vaccineLabel");
            assertThat(handlers.get("HepAB")).contains("ViewAddPreventionDataDisambiguate?snomedId=SCT1");
            // An existing record is edited by id, so it never needs the CVC lookup.
            verify(cvcMappingDao, never()).findMultipleByOscarName("Flu");
        }

        @Test
        @DisplayName("should keep the full-list link on every row when the provider is read-only")
        void shouldKeepListLink_whenProviderIsReadOnly() throws Exception {
            CVCMappingDao cvcMappingDao = mock(CVCMappingDao.class);

            NavBarDisplayDAO panel = render(false, cvcMappingDao);

            assertThat(panel.numItems()).isEqualTo(3);
            handlersByTitle(panel).values().forEach(handler -> assertThat(handler).isEqualTo(LIST_HANDLER));
            verify(cvcMappingDao, never()).findMultipleByOscarName(anyString());
        }

        @Test
        @DisplayName("should keep the heading and right-hand link on the full prevention list")
        void shouldKeepHeadingOnList_whenProviderCanWrite() throws Exception {
            NavBarDisplayDAO panel = render(true, mock(CVCMappingDao.class));

            assertThat(panel.isTrackHeadingPopups()).isTrue();
            assertThat(panel.getLeftPopup().url()).isEqualTo("/carlos/prevention/ViewPreventionIndex?demographic_no=42");
            assertThat(panel.getRightPopup().url()).isEqualTo("/carlos/prevention/ViewPreventionIndex?demographic_no=42");
        }

        @Test
        void shouldRenderNewestMergedRecordStatusAndDate_withoutLeakingDateToUndatedRows() throws Exception {
            Map<String, Object> newest = history("917", new java.util.Date(2000));
            newest.put("refused", "1");
            Map<String, Object> older = history("999", new java.util.Date(1000));
            older.put("refused", "0");
            NavBarDisplayDAO panel = render(true, mock(CVCMappingDao.class), List.of(newest, older), true);
            NavBarDisplayDAO.Item flu = null;
            NavBarDisplayDAO.Item pap = null;
            for (int i = 0; i < panel.numItems(); i++) {
                NavBarDisplayDAO.Item item = panel.getItem(i);
                if (item.getTitle().endsWith("Flu")) flu = item;
                if (item.getTitle().endsWith("PAP")) pap = item;
            }
            assertThat(flu).isNotNull();
            assertThat(flu.getDate()).isEqualTo(new java.util.Date(2000));
            assertThat(flu.getTitle()).startsWith("✗ ");
            assertThat(flu.getURL()).contains("id=917");
            assertThat(pap).isNotNull();
            assertThat(pap.getDate()).isNull();
            assertThat(pap.getURL()).contains("id=918");
        }

        @Test
        void shouldShowOneWarningRow_whenAPreventionReadFails() throws Exception {
            unavailablePap = true;

            NavBarDisplayDAO panel = render(true, mock(CVCMappingDao.class));

            // Never the rows that happened to be read before the failure, as if they were all.
            assertThat(panel.numItems()).isEqualTo(1);
            assertThat(panel.getItem(0).getTitle()).startsWith("⚠ ").endsWith("Preventions");
            assertThat(panel.getItem(0).getURL()).isEqualTo(LIST_HANDLER);
        }

        @Test
        void shouldPropagateAnyOtherIllegalState_whenOnlyItsMessageNamesAnUnavailableSource() {
            // The handler recognises the exception type. A different failure that happens to
            // carry the same text is not a prevention read failure and must not be swallowed.
            papFailure = new IllegalStateException(
                    io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException.MESSAGE);

            org.assertj.core.api.Assertions.assertThatThrownBy(() -> render(true, mock(CVCMappingDao.class)))
                    .isSameAs(papFailure);
        }

        @Test
        void shouldPropagateTheDateReviewRefusal_whenAPreventionReadReportsIt() {
            papFailure = new io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException();

            org.assertj.core.api.Assertions.assertThatThrownBy(() -> render(true, mock(CVCMappingDao.class)))
                    .isSameAs(papFailure);
        }

        @Test
        void shouldAddUnderTheConfiguredType_whenTheRowShowsAPreferredVaccine() throws Exception {
            preferredFlu = true;
            var mappings = mock(CVCMappingDao.class);
            var panel = render(true, mappings, List.of(), false);
            var row = panel.getItem(0);
            assertThat(row.getTitle()).endsWith("Generic flu");
            assertThat(row.getURL()).contains("ViewAddPreventionData?snomedId=46233009\\x26prevention=Inf\\x26")
                    .contains("\\x26vaccineLabel=Generic%20flu");
            verify(mappings).findMultipleByOscarName("Inf");
        }

        private boolean preferredFlu;
        private boolean uncertainFlu;
        private boolean dueFlu;
        private boolean hideFlu;
        private String fluResult;
        /** Makes the PAP read fail as an unavailable prevention source. */
        private boolean unavailablePap;
        private final PreventionDS rules = mock(PreventionDS.class);

        @Test
        void shouldShowAWarning_whenDecisionSupportThrows() throws Exception {
            when(rules.getMessages(any())).thenThrow(new Exception("Test rule failure"));
            var panel = render(true, mock(CVCMappingDao.class));
            assertThat(panel.numItems()).isOne();
            assertThat(panel.getItem(0).getTitle()).startsWith("⚠ ");
            assertThat(panel.getItem(0).getURL()).isEqualTo(LIST_HANDLER);
        }

        @Test
        void shouldOmitOnlyTheHiddenItem_whenTheDisplayRuleDoesNotApply() throws Exception {
            hideFlu = true;
            var panel = render(true, mock(CVCMappingDao.class));
            assertThat(panel.numItems()).isEqualTo(2);
            assertThat(panel.getItem(0).getTitle()).doesNotEndWith("Flu");
            assertThat(panel.getItem(1).getTitle()).doesNotEndWith("Flu");
        }

        private NavBarDisplayDAO.Item fluItem(NavBarDisplayDAO panel) {
            for (int i = 0; i < panel.numItems(); i++) {
                if (panel.getItem(i).getTitle().endsWith("Flu")) return panel.getItem(i);
            }
            throw new AssertionError("Flu is missing from the prevention list");
        }

        @Test
        void shouldWarnAndKeepTheEditLink_whenTheNewestStatusIsUnknown() throws Exception {
            var dose = history("917", new java.util.Date(2000));
            dose.put("refused", "-1");
            var item = fluItem(render(true, mock(CVCMappingDao.class), List.of(dose), false));
            assertThat(item.getTitle()).isEqualTo("⚠ Flu");
            assertThat(item.getLinkTitle()).contains("Status not known");
            assertThat(item.getURL()).contains("id=917");
        }

        @Test
        void shouldShowIneligible_whenTheRecordHasRefusalCodeTwo() throws Exception {
            var dose = history("917", new java.util.Date(2000));
            dose.put("refused", "2");
            var panel = render(true, mock(CVCMappingDao.class), List.of(dose), false);
            var item = fluItem(panel);
            assertThat(item.getTitle()).isEqualTo("– Flu");
            assertThat(item.getURL()).contains("id=917");
        }

        @Test
        void shouldShowPendingOnlyForAPendingResult_whenTheDoseWasNotRefused() throws Exception {
            fluResult = "PENDING";
            assertThat(fluItem(render(true, mock(CVCMappingDao.class))).getTitle()).isEqualTo("⏳ Flu");
            fluResult = "normal";
            assertThat(fluItem(render(true, mock(CVCMappingDao.class))).getTitle()).isEqualTo("✓ Flu");
        }

        @Test
        void shouldKeepDecisionSupportWarnings_whenTheCatalogueMatchIsCertain() throws Exception {
            dueFlu = true;
            var panel = render(true, mock(CVCMappingDao.class));
            assertThat(panel.getItem(0).getTitle()).isEqualTo("⚠ Flu");
            assertThat(panel.getItem(0).getLinkTitle()).isEqualTo("Flu description");
        }

        @Test
        void shouldFlagTheDatedRecordWithoutOfferingANewDose_whenTheNameIsUncertain() throws Exception {
            uncertainFlu = true;
            var dose = history("917", new java.util.Date(2000));
            var panel = render(true, mock(CVCMappingDao.class), List.of(dose), false);
            var item = panel.getItem(0);
            assertThat(item.getTitle()).isEqualTo("⚠ Flu");
            assertThat(item.getDate()).isEqualTo(new java.util.Date(2000));
            assertThat(item.getLinkTitle()).contains("Check the original record");
            assertThat(item.getURL()).contains("id=917").doesNotContain("snomedId=");
        }

        @Test
        void shouldPrioritizeTimingReview_whenTheRecordedDateIsPartial() throws Exception {
            var dose = history("917", null);
            dose.put("cds_imported", true);
            dose.put("prevention_date_info", io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO
                    .from(java.sql.Date.valueOf("2019-01-01"), "YYYY"));
            var panel = render(true, mock(CVCMappingDao.class), List.of(dose), false);
            assertThat(panel.getItem(0).getLinkTitle()).contains("Timing requires review");
        }

        @Test
        @DisplayName("should pass preloaded demographic and hidden prevention predicate to PreventionDisplayConfig")
        void shouldUseBatchedDemographicAndHiddenPredicate_whenManagersReturnPatientAndConfig() throws Exception {
            preloadedDemographic = new io.github.carlos_emr.carlos.commn.model.Demographic();
            preloadedDemographic.setDemographicNo(42);
            customHiddenItems = "PAP, HepAB";
            var panel = render(true, mock(CVCMappingDao.class));
            assertThat(panel.numItems()).isEqualTo(1);
            assertThat(panel.getItem(0).getTitle()).endsWith("Flu");
        }

        @Test
        @DisplayName("should tolerate null prevention list and records with non-string types")
        void shouldTolerateNullOrNonStringPreventionTypes_whenBatchLoadingPreventions() throws Exception {
            returnNullPreventions = true;
            assertThat(render(true, mock(CVCMappingDao.class), List.of(), false).numItems()).isEqualTo(3);

            returnNullPreventions = false;
            Map<String, Object> nonStringType = history("999", null);
            nonStringType.put("type", Integer.valueOf(123));
            assertThat(render(true, mock(CVCMappingDao.class), List.of(nonStringType), false).numItems()).isEqualTo(3);
        }

        private io.github.carlos_emr.carlos.commn.model.Demographic preloadedDemographic;
        private String customHiddenItems;
        private boolean returnNullPreventions;

        /** Makes the PAP read fail with this exception instead. */
        private RuntimeException papFailure;

        private NavBarDisplayDAO render(boolean canWrite, CVCMappingDao cvcMappingDao) throws Exception {
            Map<String, Object> record = history("917", null);
            record.put("refused", "0");
            return render(canWrite, cvcMappingDao, List.of(record), false);
        }

        private NavBarDisplayDAO render(boolean canWrite, CVCMappingDao cvcMappingDao,
                List<Map<String, Object>> fluHistory, boolean undatedPap) throws Exception {
            SecurityInfoManager security = mock(SecurityInfoManager.class);
            LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
            when(security.hasPrivilege(loggedInInfo, "_prevention", "r", null)).thenReturn(true);
            when(security.hasPrivilege(loggedInInfo, "_prevention", "w", null)).thenReturn(canWrite);
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.getSession().setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", loggedInInfo);
            request.setContextPath("/carlos");
            EctSessionBean session = new EctSessionBean();
            session.demographicNo = "42";

            // SpringUtils is mocked first: PreventionData and PreventionDisplayConfig resolve beans in
            // their static initializers, and a failed class initialization poisons the whole fork.
            try (MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class);
                 MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class);
                 MockedStatic<PreventionData> data = mockStatic(PreventionData.class);
                 MockedStatic<PreventionDisplayConfig> display = mockStatic(PreventionDisplayConfig.class)) {
                Prevention prevention = mock(Prevention.class);
                when(prevention.getWarningMsgs()).thenReturn(dueFlu ? Map.of("Flu", "Due") : Map.of());
                PreventionDisplayConfig config = mock(PreventionDisplayConfig.class);
                var flu = configured("Flu", uncertainFlu ? null : "46233009");
                if (preferredFlu) {
                    flu.put("name", "Generic flu");
                    flu.put("addType", "Inf");
                }
                if (uncertainFlu) {
                    flu.put("catalogueUncertain", "true");
                    flu.put("desc", PreventionDisplayConfig.CATALOGUE_WARNING);
                }
                when(config.getPreventions()).thenReturn(new ArrayList<>(List.of(
                        flu, configured("PAP", null), configured("HepAB", "SCT1"))));
                when(config.display(any(), any(), eq("42"), anyInt()))
                        .thenAnswer(call -> !hideFlu || call.getArgument(1) != flu);
                when(config.display(any(), eq(preloadedDemographic), anyInt(), any()))
                        .thenAnswer(call -> {
                            @SuppressWarnings("unchecked")
                            Map<String, String> itemMap = call.getArgument(0);
                            @SuppressWarnings("unchecked")
                            java.util.function.Predicate<String> hidden = call.getArgument(3);
                            return !hidden.test(itemMap.get("name"));
                        });

                spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
                spring.when(() -> SpringUtils.getBean(PreventionDS.class)).thenReturn(rules);
                if (preloadedDemographic != null) {
                    var demoManager = mock(io.github.carlos_emr.carlos.managers.DemographicManager.class);
                    when(demoManager.getDemographic(loggedInInfo, "42")).thenReturn(preloadedDemographic);
                    spring.when(() -> SpringUtils.getBean(io.github.carlos_emr.carlos.managers.DemographicManager.class))
                            .thenReturn(demoManager);
                }
                if (customHiddenItems != null) {
                    var prevManager = mock(io.github.carlos_emr.carlos.managers.PreventionManager.class);
                    when(prevManager.getCustomPreventionItems()).thenReturn(customHiddenItems);
                    spring.when(() -> SpringUtils.getBean(io.github.carlos_emr.carlos.managers.PreventionManager.class))
                            .thenReturn(prevManager);
                }
                servlet.when(ServletActionContext::getRequest).thenReturn(request);
                display.when(PreventionDisplayConfig::getInstance).thenReturn(config);
                data.when(() -> PreventionData.getPrevention(loggedInInfo, 42)).thenReturn(prevention);
                ArrayList<Map<String, Object>> combined = new ArrayList<>();
                for (Map<String, Object> row : fluHistory) {
                    Map<String, Object> copy = new HashMap<>(row);
                    copy.putIfAbsent("type", "Flu");
                    combined.add(copy);
                }
                if (undatedPap) {
                    Map<String, Object> pap = history("918", null);
                    pap.put("type", "PAP");
                    pap.put("refused", "0");
                    combined.add(pap);
                    data.when(() -> PreventionData.getPreventionKeyValues("918")).thenReturn(new HashMap<>());
                }
                var extensions = new HashMap<String, String>();
                if (fluResult != null) extensions.put("result", fluResult);
                data.when(() -> PreventionData.getPreventionKeyValues("917")).thenReturn(extensions);
                if (unavailablePap) {
                    data.when(() -> PreventionData.getPreventionData(loggedInInfo, null, 42))
                            .thenThrow(new io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException(
                                    new java.io.IOException("synthetic source failure")));
                } else if (papFailure != null) {
                    data.when(() -> PreventionData.getPreventionData(loggedInInfo, null, 42)).thenThrow(papFailure);
                } else if (returnNullPreventions) {
                    data.when(() -> PreventionData.getPreventionData(loggedInInfo, null, 42)).thenReturn(null);
                } else {
                    data.when(() -> PreventionData.getPreventionData(loggedInInfo, null, 42)).thenReturn(combined);
                }

                EctDisplayPrevention2Action action = spy(new EctDisplayPrevention2Action(cvcMappingDao));
                doReturn("Preventions").when(action).getText(anyString());
                doReturn("Status not known").when(action).getText("prevention.statusUnknown");
                org.mockito.Mockito.doAnswer(call -> {
                    String[] args = call.getArgument(1);
                    return args[0] + " — " + args[1];
                }).when(action).getText(eq("prevention.statusDescription"), any(String[].class));
                NavBarDisplayDAO panel = new NavBarDisplayDAO();

                assertThat(action.getInfo(session, request, panel)).isTrue();
                return panel;
            }
        }

        private HashMap<String, String> configured(String name, String snomedConceptCode) {
            HashMap<String, String> prevention = new HashMap<>();
            prevention.put("name", name);
            prevention.put("desc", name + " description");
            if (snomedConceptCode != null) {
                prevention.put("snomedConceptCode", snomedConceptCode);
            }
            return prevention;
        }

        private Map<String, String> handlersByTitle(NavBarDisplayDAO panel) {
            Map<String, String> handlers = new HashMap<>();
            for (int i = 0; i < panel.numItems(); i++) {
                NavBarDisplayDAO.Item item = panel.getItem(i);
                // Titles carry a one-character status prefix and a space.
                handlers.put(item.getTitle().substring(2), item.getURL());
            }
            return handlers;
        }
    }
}
