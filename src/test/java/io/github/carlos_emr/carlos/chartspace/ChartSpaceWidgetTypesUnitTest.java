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
package io.github.carlos_emr.carlos.chartspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Unit tests for the ChartSpace data widgets (#4349): "Latest result", "Findings" and "Links", the
 * measurement reads behind them, and the widget resolver. Every setting is checked against the
 * clinic's own measurement types and active eForms.
 *
 * @since 2026-12-03
 */
@Tag("unit")
@DisplayName("ChartSpace widgets")
class ChartSpaceWidgetTypesUnitTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private LoggedInInfo info;
    private SecurityInfoManager security;
    private MeasurementTypeDao types;
    private Map<String, List<EctMeasurementsDataBean>> readings;
    private MeasurementReadingLoader measurements;

    @BeforeEach
    void setUp() {
        info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(info, "_measurement", "r", "2")).thenReturn(true);
        when(security.hasPrivilege(info, "_eform", "r", "2")).thenReturn(true);
        types = mock(MeasurementTypeDao.class);
        for (String[] t : new String[][]{{"ECG", "Electrocardiogram"}, {"HOLT", "Holter monitor"}, {"CAC", "Calcium score"}}) {
            when(types.findByType(t[0])).thenReturn(List.of(type(t[0], t[1])));
        }
        when(types.findByType("BOGUS")).thenReturn(List.of());
        readings = new HashMap<>();
        // Readings are filed per patient ("2:ECG"), so a widget that read another patient's would show it.
        measurements = new MeasurementReadingLoader(types, (patient, code) -> readings.getOrDefault(patient + ":" + code, List.of()));
    }

    private static MeasurementType type(String code, String name) {
        MeasurementType type = new MeasurementType();
        type.setType(code);
        type.setTypeDisplayName(name);
        return type;
    }

    private static EctMeasurementsDataBean reading(String name, String value, String comments, Date observed) {
        EctMeasurementsDataBean bean = new EctMeasurementsDataBean();
        bean.setTypeDisplayName(name);
        bean.setDataField(value);
        bean.setComments(comments);
        bean.setDateObservedAsDate(observed);
        return bean;
    }

    private static JsonNode json(String text) throws Exception {
        return JSON.readTree(text);
    }

    private ChartSpaceBlockContext context() {
        return new ChartSpaceBlockContext(info, 2);
    }

    @Nested
    @DisplayName("Latest result")
    class LatestResult {

        private LatestResultWidgetType widget;

        @BeforeEach
        void setUp() {
            widget = new LatestResultWidgetType(security, measurements);
        }

        @Test
        @DisplayName("should keep a measurement type the clinic has, and refuse anything else")
        void shouldKeepType_onlyWhenKnown() throws Exception {
            assertThat(widget.cleanSettings(json("{\"mtype\":\"ECG\",\"x\":1}"))).contains(Map.of("mtype", "ECG"));
            for (String bad : new String[]{"{\"mtype\":\"BOGUS\"}", "{\"mtype\":7}", "{}", "[]", "null",
                    "{\"mtype\":\"" + "A".repeat(LatestResultWidgetType.MAX_CODE_LENGTH + 1) + "\"}"}) {
                assertThat(widget.cleanSettings(json(bad))).as(bad).isEmpty();
            }
            assertThat(widget.cleanSettings(null)).isEmpty();
            assertThat(widget.defaultTitle(Map.of("mtype", "ECG"))).isEqualTo("Electrocardiogram");
        }

        @Test
        @DisplayName("should show the newest reading one finding per row, dated once, comments last, each opening the history")
        void shouldShowNewestReading_oneFindingPerRow() {
            readings.put("2:ECG", List.of(reading("ECG", "Sinus rhythm, rate 88\r\n\nLVH by voltage", "Compare with 2024", new Date(1_700_000_000_000L)),
                    reading("ECG", "Old reading", "", new Date(1_600_000_000_000L))));
            readings.put("3:ECG", List.of(reading("ECG", "FAKE other patient's ECG", "", new Date(1_800_000_000_000L))));

            RowBlockDto dto = widget.load(context(), Map.of("mtype", "ECG"));

            assertThat(dto.items()).extracting(RowBlockDto.Row::title)
                    .containsExactly("Sinus rhythm, rate 88", "LVH by voltage", "Compare with 2024");
            assertThat(dto.items().get(0).date()).matches("\\d{4}-\\d{2}-\\d{2}");
            assertThat(dto.items().get(1).date()).isEmpty();
            assertThat(dto.items()).allSatisfy(row -> assertThat(row.path())
                    .isEqualTo("/encounter/oscarMeasurements/SetupDisplayHistory?type=ECG&demographicNo=2"));
        }

        @Test
        @DisplayName("should be empty without a reading, and no access without _measurement")
        void shouldBeEmpty_orNoAccess() {
            assertThat(widget.load(context(), Map.of("mtype", "ECG")).status()).isEqualTo(BlockStatus.EMPTY);

            when(security.hasPrivilege(info, "_measurement", "r", "2")).thenReturn(false);
            assertThat(widget.load(context(), Map.of("mtype", "ECG")).status()).isEqualTo(BlockStatus.NO_ACCESS);
        }
    }

    @Nested
    @DisplayName("Findings")
    class Findings {

        private FindingsWidgetType widget;

        @BeforeEach
        void setUp() {
            widget = new FindingsWidgetType(security, measurements);
        }

        @Test
        @DisplayName("should keep the clinic's types once each, up to the limit")
        void shouldKeepTypes_onceWhenKnown() throws Exception {
            assertThat(widget.cleanSettings(json("{\"mtypes\":[\"CAC\",\"BOGUS\",\"CAC\",7,\"HOLT\"]}")))
                    .contains(Map.of("mtypes", List.of("CAC", "HOLT")));
            assertThat(widget.cleanSettings(json("{\"mtypes\":[\"BOGUS\"]}"))).isEmpty();
            assertThat(widget.cleanSettings(json("{\"mtypes\":\"CAC\"}"))).isEmpty();
            String many = "[" + "\"CAC\",".repeat(30) + "\"HOLT\"]";
            assertThat(widget.cleanSettings(json("{\"mtypes\":" + many + "}")).orElseThrow().get("mtypes"))
                    .isEqualTo(List.of("CAC", "HOLT"));
        }

        @Test
        @DisplayName("should stop looking types up after its limit, however many unknown codes were saved")
        void shouldBoundTypeLookups_forManyUnknownCodes() throws Exception {
            StringBuilder unknown = new StringBuilder("[");
            for (int i = 0; i < FindingsWidgetType.MAX_LOOKUPS + 10; i++) {
                unknown.append("\"U").append(i).append("\",");
            }
            unknown.append("\"HOLT\"]");

            assertThat(widget.cleanSettings(json("{\"mtypes\":" + unknown + "}"))).isEmpty();
            org.mockito.Mockito.verify(types, org.mockito.Mockito.times(FindingsWidgetType.MAX_LOOKUPS))
                    .findByType(org.mockito.ArgumentMatchers.anyString());
        }

        @Test
        @DisplayName("should show one row per type with a reading, newest first, the whole reading as the tooltip")
        void shouldShowOneRowPerType_newestFirst() {
            readings.put("2:CAC", List.of(reading("Calcium score", "112\n68th percentile", "", new Date(1_600_000_000_000L))));
            readings.put("2:HOLT", List.of(reading("Holter monitor", "Frequent PACs", "48 h", new Date(1_700_000_000_000L))));
            readings.put("3:ECG", List.of(reading("Electrocardiogram", "FAKE other patient's ECG", "", new Date(1_800_000_000_000L))));

            RowBlockDto dto = widget.load(context(), Map.of("mtypes", List.of("CAC", "ECG", "HOLT")));

            assertThat(dto.items()).extracting(RowBlockDto.Row::title)
                    .containsExactly("Holter monitor: Frequent PACs", "Calcium score: 112");
            assertThat(dto.items().get(0).hint()).isEqualTo("Frequent PACs\n48 h");
        }
    }

    @Nested
    @DisplayName("Links")
    class Links {

        private EFormDao eForms;
        private ChartSpaceRoleChecks roles;
        private LinksWidgetType widget;
        private final OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);

        @BeforeEach
        void setUp() {
            eForms = mock(EFormDao.class);
            roles = mock(ChartSpaceRoleChecks.class);
            // form() stubs a mock of its own, so each is built before it is handed to when().
            EForm echo = form(3, "Echo Requisition", true, null);
            EForm retired = form(4, "Retired form", false, null);
            EForm adminOnly = form(5, "Admin only", true, "admin");
            when(eForms.findById(3)).thenReturn(echo);
            when(eForms.findById(4)).thenReturn(retired);
            when(eForms.findById(5)).thenReturn(adminOnly);
            widget = new LinksWidgetType(security, eForms, appointments, roles);
        }

        private EForm form(int id, String name, boolean current, String roleType) {
            EForm form = mock(EForm.class);
            when(form.getId()).thenReturn(id);
            when(form.getFormName()).thenReturn(name);
            when(form.isCurrent()).thenReturn(current);
            when(form.getRoleType()).thenReturn(roleType);
            return form;
        }

        @ParameterizedTest
        @ValueSource(strings = {"{\"eforms\":[\"3\"]}", "{\"eforms\":[4]}", "{\"eforms\":[99]}", "{\"eforms\":[-3]}", "{\"eforms\":3}"})
        @DisplayName("should refuse anything but active eForms of the clinic")
        void shouldRefuseEForms_whenInactiveOrUnknown(String settings) throws Exception {
            assertThat(widget.cleanSettings(json(settings))).isEmpty();
        }

        @Test
        @DisplayName("should look each eForm up once, and stop after its limit")
        void shouldBoundEFormLookups_forRepeatsAndUnknownForms() throws Exception {
            StringBuilder ids = new StringBuilder("[3,3,3,");
            for (int i = 0; i < LinksWidgetType.MAX_LOOKUPS + 10; i++) {
                ids.append(1000 + i).append(',');
            }
            ids.append("5]");

            assertThat(widget.cleanSettings(json("{\"eforms\":" + ids + "}"))).contains(Map.of("eforms", List.of(3)));
            org.mockito.Mockito.verify(eForms, org.mockito.Mockito.times(1)).findById(3);
            org.mockito.Mockito.verify(eForms, org.mockito.Mockito.never()).findById(5);
        }

        @Test
        @DisplayName("should link each chosen eForm to a new form for the patient, leaving out a form the role may not use")
        void shouldLinkChosenForms_respectingRoles() throws Exception {
            assertThat(widget.recordBlockId()).contains(EFormBlockLoader.BLOCK_ID);
            assertThat(widget.cleanSettings(json("{\"eforms\":[3,4,3,5]}"))).contains(Map.of("eforms", List.of(3, 5)));
            when(roles.canSeeEFormRole(info, "admin")).thenReturn(false);

            RowBlockDto dto = widget.load(context(), Map.of("eforms", List.of(3, 5)));

            assertThat(dto.items()).extracting(RowBlockDto.Row::title).containsExactly("Echo Requisition");
            assertThat(dto.items().get(0).path()).isEqualTo("/eform/efmformadd_data?fid=3&demographic_no=2");
        }

        @Test
        void shouldIncludeOnlyThePatientsOwnVisit_whenLaunchingLinkedForms() {
            var visit = new io.github.carlos_emr.carlos.commn.model.Appointment();
            visit.setDemographicNo(2);
            when(appointments.find(17)).thenReturn(visit);
            var chart = new ChartSpaceBlockContext(info, 2, null, 17);
            assertThat(widget.load(chart, Map.of("eforms", List.of(3))).items().getFirst().path())
                    .endsWith("&demographic_no=2&appointment=17");
            visit.setStatus("D");
            assertThat(widget.load(chart, Map.of("eforms", List.of(3))).items().getFirst().path())
                    .endsWith("&demographic_no=2");
            visit.setStatus("t");
            visit.setDemographicNo(3);
            assertThat(widget.load(chart, Map.of("eforms", List.of(3))).items().getFirst().path())
                    .endsWith("&demographic_no=2");
        }

        @Test
        @DisplayName("should answer no access without _eform for the patient")
        void shouldAnswerNoAccess_withoutEform() {
            when(security.hasPrivilege(info, "_eform", "r", "2")).thenReturn(false);

            assertThat(widget.load(context(), Map.of("eforms", List.of(3))).status()).isEqualTo(BlockStatus.NO_ACCESS);
        }
    }

    @Nested
    @DisplayName("measurement types and the widget resolver")
    class Resolution {

        @Test
        @DisplayName("should offer each measurement code once, by display name")
        void shouldOfferEachCode_once() {
            when(types.findAllOrderByName()).thenReturn(List.of(type("HOLT", "Holter monitor"), type("HOLT", "Holter (24 h)"),
                    type("ECG", ""), type(" ", "Blank code")));

            assertThat(measurements.types()).containsExactly(new MeasurementReadingLoader.TypeOption("HOLT", "Holter monitor"),
                    new MeasurementReadingLoader.TypeOption("ECG", "ECG"));
        }

        @Test
        @DisplayName("should find a widget of the provider's own layout only by the key of its definition")
        void shouldFindWidget_onlyByTheKeyOfItsDefinition() {
            ChartSpaceLayoutService layouts = mock(ChartSpaceLayoutService.class);
            ChartSpaceWidget ecg = new ChartSpaceWidget(LatestResultWidgetType.TYPE_ID, "ECG", Map.of("mtype", "ECG"));
            ChartSpaceWidget holter = new ChartSpaceWidget(LatestResultWidgetType.TYPE_ID, "Holter", Map.of("mtype", "HOLT"));
            ChartSpaceLayout layout = new ChartSpaceLayout(ChartSpaceLayout.CURRENT_VERSION, "familyPractice", List.of(),
                    List.of(), List.of("w1"), Map.of(), Map.of("w1", ecg));
            when(layouts.resolve("999998")).thenReturn(new ChartSpaceLayoutService.Resolved(layout,
                    ChartSpaceLayoutService.Source.PROVIDER, true));
            LatestResultWidgetType type = new LatestResultWidgetType(security, measurements);
            var finder = new ChartSpaceWidgetResolver(layouts,
                    new ChartSpaceLayoutValidator(ChartSpaceTestBlocks.resolver(), List.of(type))).finder("999998", null);

            assertThat(finder.apply("w1", ChartSpaceWidgetKey.of(ecg))).contains(new ChartSpaceWidgetResolver.Found(ecg, type));
            assertThat(finder.apply("w1", ChartSpaceWidgetKey.of(holter))).as("w1 is the ECG: never answered as Holter").isEmpty();
            assertThat(finder.apply("w1", null)).as("the id alone names nothing").isEmpty();
            assertThat(finder.apply("labs", ChartSpaceWidgetKey.of(ecg))).isEmpty();
            assertThat(finder.apply(null, ChartSpaceWidgetKey.of(ecg))).isEmpty();
        }

        @Test
        @DisplayName("should resolve the layout once for every widget a finder looks up, and not for a malformed id or key")
        void shouldResolveLayoutOnce_forEveryWidgetOfAFinder() {
            ChartSpaceLayoutService layouts = mock(ChartSpaceLayoutService.class);
            ChartSpaceWidget ecg = new ChartSpaceWidget(LatestResultWidgetType.TYPE_ID, "ECG", Map.of("mtype", "ECG"));
            ChartSpaceLayout layout = new ChartSpaceLayout(ChartSpaceLayout.CURRENT_VERSION, "familyPractice", List.of(),
                    List.of(), List.of("w1"), Map.of(), Map.of("w1", ecg));
            when(layouts.resolve("999998")).thenReturn(new ChartSpaceLayoutService.Resolved(layout,
                    ChartSpaceLayoutService.Source.PROVIDER, true));
            LatestResultWidgetType type = new LatestResultWidgetType(security, measurements);
            var finder = new ChartSpaceWidgetResolver(layouts,
                    new ChartSpaceLayoutValidator(ChartSpaceTestBlocks.resolver(), List.of(type))).finder("999998", null);
            String key = ChartSpaceWidgetKey.of(ecg);

            assertThat(finder.apply("labs", key)).isEmpty();
            assertThat(finder.apply("w1", "not-a-key")).isEmpty();
            org.mockito.Mockito.verifyNoInteractions(layouts);
            assertThat(finder.apply("w1", key)).isPresent();
            assertThat(finder.apply("w2", "f".repeat(64))).isEmpty();
            assertThat(finder.apply("w1", key)).isPresent();
            org.mockito.Mockito.verify(layouts, org.mockito.Mockito.times(1)).resolve("999998");
        }

        @Test
        @DisplayName("should read back a widget issued to the session through the real types, to the same key")
        void shouldReadAnIssuedWidgetBack_throughTheRealTypes() {
            ChartSpaceLayoutService layouts = mock(ChartSpaceLayoutService.class);
            ChartSpaceLayoutValidator validator = new ChartSpaceLayoutValidator(ChartSpaceTestBlocks.resolver(),
                    List.of(new LatestResultWidgetType(security, measurements), new FindingsWidgetType(security, measurements)));
            ChartSpaceLayout checked = validator.parse("{\"version\":2,\"right\":[\"w1\",\"w2\"],\"widgets\":{"
                    + "\"w1\":{\"type\":\"latestResult\",\"title\":\"Weight\",\"settings\":{\"mtype\":\"HOLT\"}},"
                    + "\"w2\":{\"type\":\"findings\",\"title\":\"Cardiac\",\"settings\":{\"mtypes\":[\"CAC\",\"ECG\"]}}}}")
                    .orElseThrow();
            org.springframework.mock.web.MockHttpSession session = new org.springframework.mock.web.MockHttpSession();
            Map<String, String> keys = ChartSpaceIssuedWidgets.issue(session, checked);
            var finder = new ChartSpaceWidgetResolver(layouts, validator)
                    .finder("999998", ChartSpaceIssuedWidgets.of(session).orElseThrow());

            checked.widgets().forEach((id, widget) -> assertThat(finder.apply(id, keys.get(id))).as(id).get()
                    .extracting(found -> found.widget().settings()).isEqualTo(widget.settings()));
            org.mockito.Mockito.verifyNoInteractions(layouts);
        }

        @Test
        @DisplayName("should name the box whose records each widget shows, so that box's legacy gate applies")
        void shouldNameRecordBox_forEachWidgetType() {
            assertThat(new LatestResultWidgetType(security, measurements).recordBlockId())
                    .contains(MeasurementBlockLoader.BLOCK_ID);
            assertThat(new FindingsWidgetType(security, measurements).recordBlockId())
                    .contains(MeasurementBlockLoader.BLOCK_ID);
            assertThat(LegacyNavbarCommands.gateObject(MeasurementBlockLoader.BLOCK_ID)).contains("_measurements");
            assertThat(LegacyNavbarCommands.gateObject(EFormBlockLoader.BLOCK_ID)).contains("_eforms");
            assertThat(LegacyNavbarCommands.gateObject(DocumentBlockLoader.BLOCK_ID)).contains("_docs");
        }

        @Test
        @DisplayName("should read back a stored widget through the real types")
        void shouldRoundTrip_forStoredWidget() {
            ChartSpaceLayoutValidator validator = new ChartSpaceLayoutValidator(ChartSpaceTestBlocks.resolver(),
                    List.of(new LatestResultWidgetType(security, measurements), new FindingsWidgetType(security, measurements)));

            Optional<ChartSpaceLayout> layout = validator.parse("{\"version\":2,\"right\":[\"w1\",\"w2\"],\"widgets\":{"
                    + "\"w1\":{\"type\":\"latestResult\",\"title\":\"\",\"settings\":{\"mtype\":\"HOLT\"}},"
                    + "\"w2\":{\"type\":\"findings\",\"title\":\"Cardiac\",\"settings\":{\"mtypes\":[\"CAC\",\"BOGUS\"]}}}}");

            assertThat(layout.orElseThrow().widgets().get("w1").title()).isEqualTo("Holter monitor");
            assertThat(layout.orElseThrow().widgets().get("w2").settings()).isEqualTo(Map.of("mtypes", List.of("CAC")));
            assertThat(validator.parse(ChartSpaceLayoutValidator.toJson(layout.orElseThrow()))).isEqualTo(layout);
        }
    }

    /** The Ocean widget: a box the toolbar draws itself into, so it has nothing to choose or load. */
    @Nested
    @DisplayName("Ocean")
    class Ocean {

        @Test
        @DisplayName("should store no settings, whatever was submitted")
        void shouldStoreNoSettings_whateverWasSubmitted() throws Exception {
            OceanWidgetType type = new OceanWidgetType();

            assertThat(type.cleanSettings(JSON.readTree("{\"host\":\"https://example.invalid\"}"))).contains(Map.of());
            assertThat(type.cleanSettings(null)).contains(Map.of());
            assertThat(type.defaultTitle(Map.of())).isEqualTo("Ocean");
        }

        @Test
        @DisplayName("should keep one Ocean widget per layout")
        void shouldKeepOneOceanWidget_perLayout() {
            ChartSpaceLayoutValidator validator = new ChartSpaceLayoutValidator(ChartSpaceTestBlocks.resolver(),
                    List.of(new OceanWidgetType()));

            ChartSpaceLayout layout = validator.parse("{\"version\":2,\"right\":[\"w1\",\"w2\"],\"widgets\":{"
                    + "\"w1\":{\"type\":\"ocean\",\"title\":\"\",\"settings\":{}},"
                    + "\"w2\":{\"type\":\"ocean\",\"title\":\"Again\",\"settings\":{}}}}").orElseThrow();

            assertThat(layout.widgets()).containsOnlyKeys("w1");
            assertThat(layout.widgets().get("w1").title()).isEqualTo("Ocean");
            assertThat(layout.right()).contains("w1").doesNotContain("w2");
        }

        @Test
        @DisplayName("should answer empty, since the page draws the box itself")
        void shouldAnswerEmpty_whenLoaded() {
            ChartSpaceBlockData data = new OceanWidgetType().load(
                    new ChartSpaceBlockContext(info, 2), Map.of());

            assertThat(data.status()).isEqualTo(BlockStatus.EMPTY);
        }
    }

    /** The Cardiology preset's own widgets, checked against the clinic's measurement types. */
    @Nested
    @DisplayName("Cardiology preset")
    class Cardiology {

        @Test
        @DisplayName("should keep the tests the clinic defines, under the clinic's names, and drop the rest")
        void shouldKeepDefinedTests_underTheClinicsNames() {
            ChartSpaceLayoutValidator validator = new ChartSpaceLayoutValidator(ChartSpaceTestBlocks.resolver(),
                    List.of(new LatestResultWidgetType(security, measurements), new FindingsWidgetType(security, measurements)));

            ChartSpaceLayout layout = validator.normalise(ChartSpacePreset.CARDIOLOGY.layout());

            // The clinic in this test defines ECG, HOLT and CAC only.
            assertThat(layout.widgets()).containsOnlyKeys("w1", "w5", "w7");
            assertThat(layout.widgets().get("w1").title()).isEqualTo("Electrocardiogram");
            assertThat(layout.widgets().get("w5").title()).isEqualTo("Holter monitor");
            assertThat(layout.widgets().get("w7").title()).isEqualTo("Other Cardiac Findings");
            assertThat(layout.widgets().get("w7").settings()).isEqualTo(Map.of("mtypes", List.of("CAC")));
            assertThat(layout.right()).startsWith("w1", "w5", "w7", "diseaseRegistry");
            assertThat(validator.normalise(layout)).as("already valid").isEqualTo(layout);
        }
    }

    @Nested
    @DisplayName("Photo")
    class Photo {

        @Test
        @DisplayName("should keep one Photo widget per layout, with no settings")
        void shouldKeepOnePhotoWidget_perLayout() {
            ChartSpaceLayoutValidator validator = new ChartSpaceLayoutValidator(ChartSpaceTestBlocks.resolver(),
                    List.of(new PhotoWidgetType(security)));

            ChartSpaceLayout layout = validator.parse("{\"version\":2,\"right\":[\"w1\",\"w2\"],\"widgets\":{"
                    + "\"w1\":{\"type\":\"photos\",\"title\":\"\",\"settings\":{\"x\":1}},"
                    + "\"w2\":{\"type\":\"photos\",\"title\":\"Again\",\"settings\":{}}}}").orElseThrow();

            assertThat(layout.widgets()).containsOnlyKeys("w1");
            assertThat(layout.widgets().get("w1").title()).isEqualTo("Photo");
            assertThat(layout.widgets().get("w1").settings()).isEmpty();
        }

        @Test
        @DisplayName("should give a widget still titled with the former default name the new one, and keep a title of the provider's own")
        void shouldRenameFormerDefaultTitle_toPhoto() {
            ChartSpaceLayoutValidator validator = new ChartSpaceLayoutValidator(ChartSpaceTestBlocks.resolver(),
                    List.of(new PhotoWidgetType(security)));

            for (String former : List.of("Photos", "Fotos", "Zdj\u0119cia")) {
                assertThat(validator.parse("{\"version\":2,\"right\":[\"w1\"],\"widgets\":{\"w1\":{\"type\":\"photos\","
                        + "\"title\":\"" + former + "\",\"settings\":{}}}}").orElseThrow().widgets().get("w1").title())
                        .isEqualTo("Photo");
            }
            assertThat(validator.parse("{\"version\":2,\"right\":[\"w1\"],\"widgets\":{\"w1\":{\"type\":\"photos\","
                    + "\"title\":\"Wound\",\"settings\":{}}}}").orElseThrow().widgets().get("w1").title()).isEqualTo("Wound");
        }

        private EDoc photo(String id, String type, String contentType) {
            return photo(id, type, contentType, "ChartSpace");
        }

        private EDoc photo(String id, String type, String contentType, String source) {
            EDoc document = new EDoc();
            document.setSource(source);
            document.setDocId(id);
            document.setDescription("FAKE photo " + id);
            document.setType(type);
            document.setObservationDate("2026-12-0" + id.charAt(id.length() - 1));
            document.setContentType(contentType);
            return document;
        }

        @Test
        @DisplayName("should show only the newest photo image the widget filed, drawn by the document display")
        void shouldShowNewestPhoto_filedByWidget() {
            when(security.hasPrivilege(info, "_edoc", "r", "2")).thenReturn(true);
            List<EDoc> stored = List.of(photo("3", "photo", "image/jpeg"), photo("7", "photo", "image/PNG"),
                    photo("9", "photo", "image/jpeg", "scanner"), photo("8", "photo", "application/pdf"),
                    photo("6", "lab", "image/jpeg"), photo("4", "photo", "image/webp"));
            PhotoWidgetType type = new PhotoWidgetType(security, (login, patient) -> stored);

            RowBlockDto block = type.load(new ChartSpaceBlockContext(info, 2), Map.of());

            assertThat(block.status()).isEqualTo(BlockStatus.OK);
            assertThat(block.items()).extracting(RowBlockDto.Row::title).containsExactly("FAKE photo 7");
            assertThat(block.items().get(0).path())
                    .isEqualTo("/documentManager/ManageDocument?method=display&doc_no=7&providerNo=999998");
            assertThat(block.items().get(0).date()).isEqualTo("2026-12-07");
        }

        @Test
        @DisplayName("should show nothing when the widget has filed no photo, even with other photo documents")
        void shouldShowNothing_whenWidgetFiledNone() {
            when(security.hasPrivilege(info, "_edoc", "r", "2")).thenReturn(true);
            PhotoWidgetType type = new PhotoWidgetType(security,
                    (login, patient) -> List.of(photo("5", "photo", "image/jpeg", "")));

            assertThat(type.load(new ChartSpaceBlockContext(info, 2), Map.of()).items()).isEmpty();
        }

        @Test
        @DisplayName("should answer no access, without listing documents, to a provider who may not read the patient's documents")
        void shouldRefuse_whenDocumentReadMissing() {
            PhotoWidgetType type = new PhotoWidgetType(security, (login, patient) -> {
                throw new AssertionError("documents listed without _edoc r");
            });

            assertThat(type.load(new ChartSpaceBlockContext(info, 2), Map.of()).status())
                    .isEqualTo(BlockStatus.NO_ACCESS);
        }

        @Test
        @DisplayName("should answer empty when the patient has no photos")
        void shouldAnswerEmpty_whenNoPhotos() {
            when(security.hasPrivilege(info, "_edoc", "r", "2")).thenReturn(true);
            PhotoWidgetType type = new PhotoWidgetType(security, (login, patient) -> List.of(photo("1", "lab", "image/jpeg")));

            assertThat(type.load(new ChartSpaceBlockContext(info, 2), Map.of()).status())
                    .isEqualTo(BlockStatus.EMPTY);
        }
    }
}
