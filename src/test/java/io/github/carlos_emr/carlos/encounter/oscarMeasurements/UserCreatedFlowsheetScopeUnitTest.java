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
package io.github.carlos_emr.carlos.encounter.oscarMeasurements;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetUserCreatedDao;
import io.github.carlos_emr.carlos.commn.dao.FlowsheetDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.FlowSheetCustomization;
import io.github.carlos_emr.carlos.commn.model.FlowSheetUserCreated;
import io.github.carlos_emr.carlos.commn.model.Flowsheet;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.FlowsheetConfigPersistenceService;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeImportService;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayMeasurementsController;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean;
import io.github.carlos_emr.carlos.encounter.pageUtil.NavBarDisplayDAO;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlFormat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.Vector;
import java.util.function.Function;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Custom flowsheets made in Administration (or carried over from an OSCAR 19 clinic): what is
 * registered for the whole clinic, what opens in one chart, and what each chart lists.
 *
 * <p>The clinic has one built-in flowsheet, "builtin", with weight and blood pressure.</p>
 */
@DisplayName("Custom flowsheets: loading, scope and content")
@Tag("unit")
@Tag("measurement")
class UserCreatedFlowsheetScopeUnitTest extends CarlosUnitTestBase {

    private static final String DIABETES = "icd9:250";
    private static final int PATIENT = 101;
    private static final int OTHER_PATIENT = 202;
    private static final String PROVIDER = "999998";
    private static final String OTHER_PROVIDER = "100001";

    @TempDir
    Path files;

    private final List<FlowSheetUserCreated> rows = new ArrayList<>();
    /** Flowsheets an administrator switched off in Manage Flowsheets. */
    private final Set<String> switchedOff = new HashSet<>();
    /** Flowsheets the user may not read. */
    private final Set<String> forbidden = new HashSet<>();
    private MeasurementTemplateFlowSheetConfig configuration;
    private FlowsheetDao settings;
    private Path builtIn;
    private MeasurementTypeImportService measurementTypeImportService;
    private MockedConstruction<EctMeasurementTypeBeanHandler> measurementTypeLookups;

    @BeforeEach
    void setUpClinic() throws Exception {
        var constructor = MeasurementTemplateFlowSheetConfig.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        configuration = constructor.newInstance();
        builtIn = Files.writeString(files.resolve("builtin.xml"), "<flowsheet name='builtin' display_name='Built-in sheet'"
                + " dxcode_triggers='" + DIABETES + "'><item measurement_type='WT' display_name='Weight'/>"
                + "<item measurement_type='BP' display_name='Blood pressure'/></flowsheet>");
        configuration.setFlowSheets(List.of(builtIn.toFile()));
        settings = mock(FlowsheetDao.class);
        when(settings.findByName(anyString())).thenAnswer(call -> switchedOff.contains(call.<String>getArgument(0))
                ? switchedOff(call.getArgument(0)) : null);
        // Disable and Enable in Manage Flowsheets store a record of their own when there is none yet.
        doAnswer(call -> store(call.getArgument(0))).when(settings).persist(any());
        doAnswer(call -> store(call.getArgument(0))).when(settings).merge(any());
        when(settings.findDisabledNames(any())).thenCallRealMethod();
        FlowSheetUserCreatedDao customRows = storedRows();
        measurementTypeImportService = mock(MeasurementTypeImportService.class);
        when(measurementTypeImportService.importMeasurementsIsolatingFailures(anyList(), any(Boolean.class)))
                .thenReturn(new MeasurementTypeImportService.BatchImportResult(List.of(), false));
        configuration.setFlowsheetDao(settings);
        configuration.setFlowSheetUserCreatedDao(customRows);
        configuration.setMeasurementTypeImportService(measurementTypeImportService);
        configuration.setFlowsheetConfigPersistenceService(
                new FlowsheetConfigPersistenceService(settings, measurementTypeImportService));
        registerMock(FlowsheetDao.class, settings);
        registerMock(FlowSheetUserCreatedDao.class, customRows);
        measurementTypeLookups = mockConstruction(EctMeasurementTypeBeanHandler.class);
    }

    @AfterEach
    void closeConstructionMocks() {
        measurementTypeLookups.close();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = FlowSheetUserCreated.SCOPE_CLINIC)
    void shouldShowStoredMeasurements_forClinicFlowsheetOpenedByItsOwnName(String scope) {
        add("fcln", scope, null, content("Stored title", "A1C"));

        configuration.loadFlowsheets();

        MeasurementFlowSheet sheet = configuration.getFlowSheet("fcln");
        assertThat(sheet.getMeasurementList()).containsExactly("A1C");
        assertThat(sheet.getName()).isEqualTo("fcln");
        assertThat(sheet.getDisplayName()).as("the title an administrator changed later is on the row").isEqualTo("FAKE fcln");
        assertThat(sheet.getWarningColour()).isEqualTo("#E00000");
        assertThat(sheet.getRecommendationColour()).isEqualTo("yellow");
        assertThat(sheet.getIndicatorColour("LOW")).as("indicators of the stored content").isEqualTo("#123456");
        assertThat(configuration.getFlowsheetsFromDxCodes(List.of(DIABETES))).contains("fcln");
        assertThat(configuration.getFlowSheet("fcln", PROVIDER, PATIENT).getMeasurementList()).containsExactly("A1C");
    }

    @Test
    void shouldKeepEmptyFlowsheetRegistered_forRowWithoutContent() {
        // Create New Flowsheet stores no content and no scope; its items are customizations.
        add("U2", null, null, null).setDxcodeTriggers(null);

        configuration.loadFlowsheets();

        assertThat(configuration.getFlowSheet("U2").getMeasurementList()).isEmpty();
        assertThat(configuration.getFlowSheet("U2", PROVIDER, PATIENT).getDisplayName()).isEqualTo("FAKE U2");
        assertThat(configuration.getDisplayName("U2")).isEqualTo("FAKE U2");
        assertThat(configuration.getFlowSheet("U2").getIndicatorColour("HIGH")).isEqualTo("orange");
    }

    @Test
    void shouldLoadTheOtherFlowsheets_whenOneRowCannotBeRead() {
        add("fbad", FlowSheetUserCreated.SCOPE_CLINIC, null, "<flowsheet");
        add("fcln", FlowSheetUserCreated.SCOPE_CLINIC, null, content("Stored title", "A1C"));

        configuration.loadFlowsheets();

        assertThat(configuration.getFlowSheet("fbad").getDisplayName()).isEqualTo("FAKE fbad");
        assertThat(configuration.getFlowSheet("fbad").getMeasurementList()).isEmpty();
        assertThat(configuration.getFlowSheet("fcln").getMeasurementList()).containsExactly("A1C");
    }

    @Test
    void shouldNotRegisterFlowsheetForTheClinic_whenItBelongsToOnePatientOrProvider() {
        forPatient(add("fpat", FlowSheetUserCreated.SCOPE_PATIENT, null, content("Stored title", "A1C")), PATIENT);
        forProvider(add("fprv", FlowSheetUserCreated.SCOPE_PROVIDER, null, content("Stored title", "A1C")), PROVIDER);
        forProvider(add("fold", FlowSheetUserCreated.SCOPE_PROVIDER_RENAMED, null, null), PROVIDER);

        configuration.loadFlowsheets();

        assertThat(configuration.getFlowsheetsFromDxCodes(List.of(DIABETES))).containsExactly("builtin");
        assertThat(configuration.getFlowsheetDisplayNames()).containsOnlyKeys("builtin");
        assertThat(configuration.getFlowSheet("fpat")).isNull();
        assertThat(configuration.getFlowSheet("fprv")).isNull();
        assertThat(configuration.getFlowSheet("fold")).isNull();
    }

    @Test
    void shouldOpenFlowsheet_onlyForThePatientOrProviderItWasMadeFor() {
        forPatient(add("fpat", FlowSheetUserCreated.SCOPE_PATIENT, null, content("Stored title", "A1C")), PATIENT);
        forProvider(add("fprv", FlowSheetUserCreated.SCOPE_PROVIDER, null, null), PROVIDER);

        configuration.loadFlowsheets();

        assertThat(configuration.getFlowSheet("fpat", OTHER_PROVIDER, PATIENT).getMeasurementList()).containsExactly("A1C");
        assertThat(configuration.getFlowSheet("fpat", OTHER_PROVIDER, PATIENT).getDisplayName()).isEqualTo("FAKE fpat");
        assertThat(configuration.getFlowSheet("fpat", OTHER_PROVIDER, OTHER_PATIENT)).isNull();
        assertThat(configuration.getFlowSheet("fprv", PROVIDER, OTHER_PATIENT).getDisplayName())
                .as("a sheet without stored items still opens: its items may be customizations").isEqualTo("FAKE fprv");
        assertThat(configuration.getFlowSheet("fprv", OTHER_PROVIDER, PATIENT)).isNull();
        assertThat(configuration.getFlowSheet("fprv", PROVIDER, null).getDisplayName())
                .as("the editor's page for all of the provider's patients names no patient").isEqualTo("FAKE fprv");
        assertThat(configuration.getFlowSheet("fprv", OTHER_PROVIDER, null)).isNull();
        assertThat(configuration.getFlowSheet("fpat", OTHER_PROVIDER, null)).isNull();
        assertThat(configuration.getFlowSheet("fpat", OTHER_PROVIDER, OTHER_PATIENT, List.of(new FlowSheetCustomization())))
                .as("leftover customizations of a sheet unknown to this patient").isNull();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  ", "<flowsheet"})
    void shouldKeepTheBuiltInFlowsheet_whenItsCustomVersionHasNoContent(String stored) {
        add("fcln", FlowSheetUserCreated.SCOPE_CLINIC, "builtin", stored);
        forPatient(add("fpat", FlowSheetUserCreated.SCOPE_PATIENT, "builtin", stored), PATIENT);

        configuration.loadFlowsheets();

        assertThat(configuration.getFlowSheet("builtin", PROVIDER, PATIENT).getMeasurementList()).containsExactly("WT", "BP");
        assertThat(configuration.getFlowSheet("builtin", PROVIDER, OTHER_PATIENT).getMeasurementList()).containsExactly("WT", "BP");
        assertThat(configuration.getFlowSheetByName("fcln", PROVIDER, PATIENT).getMeasurementList()).isEmpty();
    }

    @Test
    void shouldUseTheNextScope_whenTheNarrowerCustomVersionHasNoContent() {
        forPatient(add("fpat", FlowSheetUserCreated.SCOPE_PATIENT, "builtin", null), PATIENT);
        forProvider(add("fprv", FlowSheetUserCreated.SCOPE_PROVIDER, "builtin", content("Provider version", "A1C")), PROVIDER);
        add("fcln", FlowSheetUserCreated.SCOPE_CLINIC, "builtin", content("Clinic version", "HDL"));

        configuration.loadFlowsheets();

        assertThat(configuration.getFlowSheet("builtin", PROVIDER, PATIENT).getMeasurementList()).containsExactly("A1C");
        assertThat(configuration.getFlowSheet("builtin", OTHER_PROVIDER, PATIENT).getMeasurementList()).containsExactly("HDL");
        assertThat(configuration.getFlowSheet("builtin", OTHER_PROVIDER, null).getMeasurementList()).containsExactly("WT", "BP");
    }

    @Test
    void shouldUseTheNextScope_whenThePatientDefinitionCannotBeReadDuringAChartLookup() {
        forPatient(add("fpat", FlowSheetUserCreated.SCOPE_PATIENT, "builtin", "<flowsheet name='broken'><item"), PATIENT);
        forProvider(add("fprv", FlowSheetUserCreated.SCOPE_PROVIDER, "builtin", content("Provider", "A1C")), PROVIDER);
        configuration.loadFlowsheets();

        assertThat(configuration.getFlowSheet("builtin", PROVIDER, PATIENT).getMeasurementList()).containsExactly("A1C");
        assertThat(configuration.getFlowSheet("builtin", OTHER_PROVIDER, PATIENT).getMeasurementList()).containsExactly("WT", "BP");
        assertThat(configuration.getFlowSheetByName("fpat", PROVIDER, PATIENT).getMeasurementList()).isEmpty();
    }

    @Test
    void shouldUseTheNextScope_whenPatientMeasurementImportTimesOutDuringAChartLookup() {
        forPatient(add("fpat", FlowSheetUserCreated.SCOPE_PATIENT, "builtin",
                contentWithMeasurement("Patient", "WT")), PATIENT);
        forProvider(add("fprv", FlowSheetUserCreated.SCOPE_PROVIDER, "builtin", content("Provider", "A1C")), PROVIDER);
        configuration.loadFlowsheets();

        doAnswer(call -> {
            XmlElement root = call.getArgument(0);
            if ("Patient".equals(root.getAttributeValue("display_name"))) {
                throw new org.springframework.dao.QueryTimeoutException("FAKE patient type lookup timeout");
            }
            return null;
        }).when(measurementTypeImportService).importMeasurements(any(XmlElement.class));

        assertThat(configuration.getFlowSheet("builtin", PROVIDER, PATIENT).getMeasurementList()).containsExactly("A1C");
        assertThat(configuration.getFlowSheet("builtin", OTHER_PROVIDER, PATIENT).getMeasurementList()).containsExactly("WT", "BP");
        assertThat(configuration.getFlowSheetByName("fpat", PROVIDER, PATIENT).getMeasurementList()).isEmpty();
    }

    @Test
    void shouldUseTheNextScope_whenTheNarrowerCustomVersionIsSwitchedOff() {
        forPatient(add("fpat", FlowSheetUserCreated.SCOPE_PATIENT, "builtin", content("Patient version", "FTST")), PATIENT);
        forProvider(add("fprv", FlowSheetUserCreated.SCOPE_PROVIDER, "builtin", content("Provider version", "A1C")), PROVIDER);
        add("fcln", FlowSheetUserCreated.SCOPE_CLINIC, "builtin", content("Clinic version", "HDL"));
        configuration.loadFlowsheets();
        assertThat(configuration.getFlowSheet("builtin", PROVIDER, PATIENT).getMeasurementList()).containsExactly("FTST");

        configuration.disableFlowsheet("fpat");
        assertThat(configuration.getFlowSheet("builtin", PROVIDER, PATIENT).getMeasurementList()).containsExactly("A1C");
        configuration.disableFlowsheet("fprv");
        assertThat(configuration.getFlowSheet("builtin", PROVIDER, PATIENT).getMeasurementList()).containsExactly("HDL");
        configuration.disableFlowsheet("fcln");
        assertThat(configuration.getFlowSheet("builtin", PROVIDER, PATIENT).getMeasurementList())
                .as("no version is left").containsExactly("WT", "BP");

        configuration.enableFlowsheet("fprv");
        assertThat(configuration.getFlowSheet("builtin", PROVIDER, PATIENT).getMeasurementList()).containsExactly("A1C");
    }

    @Test
    void shouldStoreASetting_whenAFlowsheetWithoutOneIsEnabled() {
        configuration.enableFlowsheet("builtin");

        ArgumentCaptor<Flowsheet> stored = ArgumentCaptor.forClass(Flowsheet.class);
        verify(settings).persist(stored.capture());
        assertThat(stored.getValue().getName()).isEqualTo("builtin");
        assertThat(stored.getValue().isEnabled()).isTrue();
        assertThat(stored.getValue().isExternal()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"is_universal='true'", "dxcode_triggers='icd9:250'", "program_triggers='31'"})
    void shouldReplaceTheTemplateAndVisibility_whenAnUploadShadowsABuiltInSheet(String originalTrigger)
            throws Exception {
        Files.writeString(builtIn, "<flowsheet name='builtin' " + originalTrigger
                + "><item measurement_type='BP'/></flowsheet>");
        var other = Files.writeString(files.resolve("other.xml"),
                "<flowsheet name='other' dxcode_triggers='icd9:250'/>");
        configuration.setFlowSheets(List.of(builtIn.toFile(), other.toFile()));
        var upload = new Flowsheet();
        upload.setName("builtin");
        upload.setEnabled(true);
        upload.setContent("<flowsheet name='builtin' dxcode_triggers='icd9:401'>"
                + "<item measurement_type='WT'/></flowsheet>");
        when(settings.findAll()).thenReturn(List.of(upload));

        configuration.loadFlowsheets();

        assertThat(configuration.getFileMap()).containsOnlyKeys("other");
        assertThat(configuration.getFlowSheet("builtin").getMeasurementList()).containsExactly("WT");
        assertThat(configuration.getUniveralFlowsheets()).isEmpty();
        assertThat(configuration.getFlowsheetsFromDxCodes(List.of(DIABETES))).containsExactly("other");
        assertThat(configuration.getFlowsheetsFromDxCodes(List.of("icd9:401"))).containsExactly("builtin");
        assertThat(configuration.getFlowsheetsFromPrograms(List.of("31"))).isEmpty();
        assertThat(configuration.getProgramTrigHash()).isEmpty();
    }

    @Test
    void shouldKeepClinicTriggersAndChartDefinitionTogether_whenUploadHasSameName() {
        add("clinic", FlowSheetUserCreated.SCOPE_CLINIC, null, content("Clinic", "A1C"));
        var upload = new Flowsheet();
        upload.setName("clinic");
        upload.setEnabled(true);
        upload.setContent("<flowsheet name='clinic' dxcode_triggers='icd9:401'>"
                + "<item measurement_type='BP'/></flowsheet>");
        when(settings.findAll()).thenReturn(List.of(upload));

        configuration.loadFlowsheets();

        assertThat(configuration.getFlowSheet("clinic", PROVIDER, PATIENT).getMeasurementList()).containsExactly("A1C");
        assertThat(configuration.getFlowsheetsFromDxCodes(List.of(DIABETES))).contains("clinic");
        assertThat(configuration.getFlowsheetsFromDxCodes(List.of("icd9:401"))).isEmpty();
        assertThat(configuration.getFlowSheet("clinic").getMeasurementList()).containsExactly("A1C");
        assertThat(configuration.getDisplayName("clinic")).isEqualTo("FAKE clinic");
    }

    @Test
    void shouldIndexTheSameClinicRowThatChartsOpen_whenGeneratedNamesCollide() {
        add("abcd", FlowSheetUserCreated.SCOPE_CLINIC, null, content("First", "A1C"));
        add("abcd", FlowSheetUserCreated.SCOPE_CLINIC, null, content("Second", "WT")).setDxcodeTriggers("icd9:401");

        configuration.loadFlowsheets();

        assertThat(configuration.getFlowSheet("abcd", PROVIDER, PATIENT).getMeasurementList()).containsExactly("A1C");
        assertThat(configuration.getFlowSheet("abcd").getMeasurementList()).containsExactly("A1C");
        assertThat(configuration.getFlowsheetsFromDxCodes(List.of(DIABETES))).contains("abcd");
        assertThat(configuration.getFlowsheetsFromDxCodes(List.of("icd9:401"))).isEmpty();
    }

    @Test
    void shouldUseTheDatabaseNameMatch_whenTheInitialSettingsBatchTimesOut() {
        var previous = MeasurementTemplateFlowSheetConfig.INSTANCE.getAndSet(configuration);
        try {
            var disabled = switchedOff("BUILTIN");
            when(settings.findAll()).thenReturn(List.of(disabled));
            when(settings.findSettingIds(any()))
                    .thenThrow(new org.springframework.dao.QueryTimeoutException("FAKE settings timeout"));
            when(settings.findByName("builtin")).thenReturn(disabled);

            var loaded = MeasurementTemplateFlowSheetConfig.getInstance();
            assertThat(loaded.getFlowSheet("builtin").getMeasurementList()).containsExactly("WT", "BP");
            assertThat(loaded.getFlowsheetSettings().get("builtin")).isSameAs(disabled);
        } finally {
            MeasurementTemplateFlowSheetConfig.INSTANCE.set(previous);
        }
    }

    @Test
    void shouldRetryAfterAnAdminWrite_whenTheSettingsReloadFailsOnce() {
        var previous = MeasurementTemplateFlowSheetConfig.INSTANCE.getAndSet(configuration);
        try {
            var before = switchedOff("builtin");
            before.setEnabled(true);
            var after = switchedOff("builtin");
            when(settings.findAll()).thenReturn(List.of(before)).thenReturn(List.of(after));
            when(settings.findSettingIds(any())).thenReturn(Map.of())
                    .thenThrow(new IllegalStateException("FAKE settings query unavailable")).thenReturn(Map.of());
            when(settings.findByName("builtin")).thenReturn(null) // No tracking row until the admin disables it.
                    .thenThrow(new IllegalStateException("FAKE fallback query unavailable"));
            configuration.loadFlowsheets();
            assertThatThrownBy(() -> configuration.disableFlowsheet("builtin"))
                    .isInstanceOf(IllegalStateException.class);
            assertThat(switchedOff).contains("builtin");
            assertThat(configuration.getFlowsheetSettings().get("builtin").isEnabled()).isFalse();
            assertThat(before.isEnabled()).isTrue();

            var recovered = MeasurementTemplateFlowSheetConfig.getInstance();
            assertThat(recovered.getFlowsheetSettings().get("builtin").isEnabled()).isFalse();
        } finally {
            MeasurementTemplateFlowSheetConfig.INSTANCE.set(previous);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"file", "clinic", "upload"})
    void shouldOpenUnrelatedSheetsAndRetry_whenAnImportTimesOutOnFirstAccess(String source) throws Exception {
        var previous = MeasurementTemplateFlowSheetConfig.INSTANCE.getAndSet(configuration);
        try {
            setUpImportSources();
            failOnceFor(source);
            var initial = MeasurementTemplateFlowSheetConfig.getInstance();
            String other = "file".equals(source) ? "upload" : "builtin";
            assertThat(initial.getFlowSheet(other).getMeasurementList()).contains("BP");
            assertThat(initial.getFlowSheet("file".equals(source) ? "builtin" : source)).isNull();

            var recovered = MeasurementTemplateFlowSheetConfig.getInstance();
            assertThat(recovered.getFlowSheet("upload").getMeasurementList()).containsExactly("BP");
            assertThat(recovered.getFlowSheet("clinic").getMeasurementList()).containsExactly("A1C");
            assertThat(recovered.getFlowSheet("builtin").getMeasurementList()).containsExactly("WT", "BP");
        } finally {
            MeasurementTemplateFlowSheetConfig.INSTANCE.set(previous);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"file", "clinic", "upload"})
    void shouldKeepTheWholeRegistryAndRetry_whenAnImportQueryTimesOut(String source) throws Exception {
        var previous = MeasurementTemplateFlowSheetConfig.INSTANCE.getAndSet(configuration);
        try {
            setUpImportSources();
            configuration.loadFlowsheets();
            var original = configuration.getFlowSheet("upload");

            failOnceFor(source);

            assertThatThrownBy(configuration::reloadFlowsheets)
                    .isInstanceOf(org.springframework.dao.QueryTimeoutException.class);
            assertThat(configuration.getFlowSheet("upload")).isSameAs(original);
            var recovered = MeasurementTemplateFlowSheetConfig.getInstance();
            assertThat(recovered.getFlowSheet("upload")).isNotNull().isNotSameAs(original);
            assertThat(recovered.getFlowSheet("clinic").getMeasurementList()).containsExactly("A1C");
            assertThat(recovered.getFlowSheet("builtin").getMeasurementList()).containsExactly("WT", "BP");
        } finally {
            MeasurementTemplateFlowSheetConfig.INSTANCE.set(previous);
        }
    }

    private void setUpImportSources() {
        add("clinic", FlowSheetUserCreated.SCOPE_CLINIC, null, content("Clinic", "A1C"));
        var upload = new Flowsheet();
        upload.setName("upload");
        upload.setEnabled(true);
        upload.setContent("<flowsheet name='upload'><item measurement_type='BP'/></flowsheet>");
        when(settings.findAll()).thenReturn(List.of(upload));
    }

    @Test
    void shouldHideSupersededRulesUntilRetry_whenAnUploadedReplacementTimesOutOnFirstLoad() {
        var previous = MeasurementTemplateFlowSheetConfig.INSTANCE.getAndSet(configuration);
        try {
            add("other", FlowSheetUserCreated.SCOPE_CLINIC, null, content("Other", "A1C"));
            var upload = new Flowsheet();
            upload.setName("builtin");
            upload.setEnabled(true);
            upload.setContent("<flowsheet name='builtin' display_name='Uploaded' dxcode_triggers='icd9:401'>"
                    + "<item measurement_type='A1C'/>" + FAKE_MEASUREMENT + "</flowsheet>");
            when(settings.findAll()).thenReturn(List.of(upload));
            failImportOnce("display_name", "Uploaded");

            var initial = MeasurementTemplateFlowSheetConfig.getInstance();
            assertThat(initial.getFlowSheet("builtin", PROVIDER, PATIENT)).isNull();
            assertThat(initial.getFileMap()).doesNotContainKey("builtin");
            assertThat(initial.getFlowsheetsFromDxCodes(List.of(DIABETES))).containsExactly("other");
            assertThat(initial.getFlowSheet("other")).isNotNull();

            var recovered = MeasurementTemplateFlowSheetConfig.getInstance();
            assertThat(recovered.getFlowSheet("builtin").getMeasurementList()).containsExactly("A1C");
            assertThat(recovered.getFlowsheetsFromDxCodes(List.of("icd9:401"))).containsExactly("builtin");
        } finally {
            MeasurementTemplateFlowSheetConfig.INSTANCE.set(previous);
        }
    }

    @Test
    void shouldNeverReenableSupersededRules_whenAnUnrelatedSheetBlocksRefresh() throws Exception {
        var unrelated = Files.writeString(files.resolve("other.xml"),
                "<flowsheet name='other'>" + FAKE_MEASUREMENT + "</flowsheet>");
        configuration.setFlowSheets(List.of(unrelated.toFile(), builtIn.toFile()));
        var disabled = switchedOff("builtin");
        when(settings.findAll()).thenReturn(List.of(disabled));
        when(settings.findByName("builtin")).thenReturn(disabled);
        configuration.loadFlowsheets();

        String xml = "<flowsheet name='builtin' display_name='Replacement' dxcode_triggers='icd9:401'>"
                + "<item measurement_type='A1C'/></flowsheet>";
        List<Flowsheet> records = new ArrayList<>(List.of(disabled));
        when(settings.findAll()).thenReturn(records);
        doAnswer(call -> records.add(call.getArgument(0))).when(settings).persist(any());
        failImportOnce("name", "other");
        assertThat(configuration.saveUpload(xml)).isEqualTo(MeasurementTemplateFlowSheetConfig.UploadResult.REFRESH_PENDING);
        assertThat(records).hasSize(2);
        assertThat(records.get(1).getContent()).isEqualTo(xml);
        assertThat(configuration.getFlowsheetSettings().get("builtin").isEnabled()).isFalse();

        failImportOnce("name", "other");
        assertThatThrownBy(() -> configuration.enableFlowsheet("builtin"))
                .isInstanceOf(org.springframework.dao.QueryTimeoutException.class);
        assertThat(configuration.getFlowsheetSettings().get("builtin").isEnabled()).isTrue();
        assertThat(configuration.getFlowSheet("builtin", PROVIDER, PATIENT).getMeasurementList()).containsExactly("A1C");
        assertThat(configuration.getFileMap()).containsOnlyKeys("other");
        assertThat(configuration.getFlowsheetsFromDxCodes(List.of(DIABETES))).isEmpty();
        assertThat(configuration.getFlowsheetsFromDxCodes(List.of("icd9:401"))).containsExactly("builtin");
    }

    @Test
    void shouldUseTheNewestCommittedUpload_whenStoredRowsArriveInReverseOrder() {
        var records = new ArrayList<Flowsheet>();
        when(settings.findAll()).thenReturn(records);
        doAnswer(call -> {
            Flowsheet saved = call.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", records.size() + 1);
            records.addFirst(saved);
            return null;
        }).when(settings).persist(any());
        configuration.loadFlowsheets();

        assertThat(configuration.saveUpload("<other/>")).isEqualTo(MeasurementTemplateFlowSheetConfig.UploadResult.INVALID);
        assertThat(records).isEmpty();
        for (String type : List.of("WT", "A1C")) {
            String xml = "<flowsheet name='builtin'><item measurement_type='" + type + "'/></flowsheet>";
            assertThat(configuration.saveUpload(xml)).isEqualTo(MeasurementTemplateFlowSheetConfig.UploadResult.SAVED);
            assertThat(configuration.getFlowSheet("builtin").getMeasurementList()).containsExactly(type);
        }
        assertThat(records).hasSize(2);
        assertThat(configuration.getFileMap()).isEmpty();
    }

    @Test
    void shouldKeepTheClinicOverride_whenAnUploadCannotRefresh() {
        add("builtin", FlowSheetUserCreated.SCOPE_CLINIC, null, content("Clinic", "A1C"));
        configuration.loadFlowsheets();
        when(settings.findAll()).thenThrow(new org.springframework.dao.QueryTimeoutException("FAKE timeout"));
        String xml = "<flowsheet name='builtin'><item measurement_type='WT'/></flowsheet>";

        assertThat(configuration.saveUpload(xml)).isEqualTo(MeasurementTemplateFlowSheetConfig.UploadResult.REFRESH_PENDING);
        assertThat(configuration.getFlowSheet("builtin").getMeasurementList()).containsExactly("A1C");
    }

    @Test
    void shouldReplaceAnUnscopedPlaceholder_whenAnUploadCannotRefresh() {
        var placeholder = add("U2", null, null, null);
        configuration.loadFlowsheets();
        when(settings.findAll()).thenThrow(new org.springframework.dao.QueryTimeoutException("FAKE timeout"));
        String xml = "<flowsheet name='U2' program_triggers='31'><item measurement_type='WT'/></flowsheet>";

        assertThat(configuration.saveUpload(xml)).isEqualTo(MeasurementTemplateFlowSheetConfig.UploadResult.REFRESH_PENDING);
        configuration.evictDeletedCustomFlowsheet(placeholder.getId());
        assertThat(configuration.getFlowSheet("U2", PROVIDER, PATIENT).getMeasurementList()).containsExactly("WT");
        assertThat(configuration.getFlowsheetsFromDxCodes(List.of(DIABETES))).containsExactly("builtin");
        assertThat(configuration.getFlowsheetsFromPrograms(List.of("31"))).containsExactly("U2");
    }

    @Test
    void shouldActivateTheValidatedReplacement_whenRepeatingImportWouldRollBack() {
        configuration.loadFlowsheets();
        var records = new ArrayList<Flowsheet>();
        when(settings.findAll()).thenReturn(records);
        doAnswer(call -> records.add(call.getArgument(0))).when(settings).persist(any());
        var imports = new java.util.concurrent.atomic.AtomicInteger();
        doAnswer(call -> {
            XmlElement root = call.getArgument(0);
            if ("Uploaded".equals(root.getAttributeValue("display_name")) && imports.incrementAndGet() > 1) {
                throw new org.springframework.transaction.UnexpectedRollbackException("FAKE import rollback");
            }
            return null;
        }).when(measurementTypeImportService).importMeasurements(any(XmlElement.class));
        doAnswer(call -> {
            List<XmlElement> roots = call.getArgument(0);
            boolean rethrowTransient = call.getArgument(1);
            for (XmlElement root : roots) {
                if ("Uploaded".equals(root.getAttributeValue("display_name")) && imports.incrementAndGet() > 1) {
                    if (rethrowTransient) {
                        throw new org.springframework.transaction.UnexpectedRollbackException("FAKE import rollback");
                    }
                    return new MeasurementTypeImportService.BatchImportResult(List.of(roots.indexOf(root)), true);
                }
            }
            return new MeasurementTypeImportService.BatchImportResult(List.of(), false);
        }).when(measurementTypeImportService).importMeasurementsIsolatingFailures(anyList(), any(Boolean.class));
        String xml = "<flowsheet name='builtin' display_name='Uploaded' program_triggers='31'>"
                + "<item measurement_type='A1C'/>" + FAKE_MEASUREMENT + "</flowsheet>";

        assertThat(configuration.saveUpload(xml)).isEqualTo(MeasurementTemplateFlowSheetConfig.UploadResult.SAVED);
        assertThat(configuration.getFlowSheet("builtin").getMeasurementList()).containsExactly("A1C");
        assertThat(configuration.getFlowsheetsFromPrograms(List.of("31"))).containsExactly("builtin");
        assertThat(imports.get()).isOne();
        assertThatThrownBy(configuration::reloadFlowsheets)
                .isInstanceOf(org.springframework.transaction.UnexpectedRollbackException.class);
        assertThat(configuration.getFlowSheet("builtin").getMeasurementList()).containsExactly("A1C");
    }

    @Test
    void shouldRejectOversizedUploadsBeforeImport_whenTheUtf8ContentOrNameWouldBeTruncated() {
        var records = new ArrayList<Flowsheet>();
        doAnswer(call -> records.add(call.getArgument(0))).when(settings).persist(any());
        String oversized = "<flowsheet name='builtin'><!--" + "é".repeat(1 << 23) + "--></flowsheet>";
        assertThat(configuration.saveUpload(oversized)).isEqualTo(MeasurementTemplateFlowSheetConfig.UploadResult.INVALID);
        String tooLong = "<flowsheet name='" + "a".repeat(26) + "'/>";
        assertThat(configuration.saveUpload(tooLong)).isEqualTo(MeasurementTemplateFlowSheetConfig.UploadResult.INVALID);
        assertThat(records).isEmpty();
        verifyNoInteractions(measurementTypeImportService);
    }

    @Test
    void shouldKeepTheOriginalRulesAndReportFailure_whenTheCommittedXmlDiffers() {
        configuration.loadFlowsheets();
        var stored = new Flowsheet();
        ReflectionTestUtils.setField(stored, "id", 91);
        stored.setName("builtin");
        stored.setContent("<flowsheet name='builtin'><!--truncated");
        when(settings.findAll()).thenReturn(List.of(stored));
        doAnswer(call -> {
            ReflectionTestUtils.setField((Flowsheet) call.getArgument(0), "id", 91);
            return null;
        }).when(settings).persist(any());

        var result = configuration.saveUpload("<flowsheet name='builtin'><item measurement_type='A1C'/></flowsheet>");
        assertThat(result).isEqualTo(MeasurementTemplateFlowSheetConfig.UploadResult.STORAGE_MISMATCH);
        assertThat(configuration.getFlowSheet("builtin").getMeasurementList()).containsExactly("WT", "BP");
    }

    @Test
    void shouldReportUnverifiedStorage_whenTheReadBackOmitsANewUpload() {
        configuration.loadFlowsheets();
        String xml = "<flowsheet name='newSheet'><item measurement_type='WT'/></flowsheet>";
        when(settings.findAll()).thenReturn(List.of());

        assertThat(configuration.saveUpload(xml)).isEqualTo(MeasurementTemplateFlowSheetConfig.UploadResult.STORAGE_MISMATCH);
        assertThat(configuration.getFlowSheet("builtin")).isNotNull();
    }

    private static final String FAKE_MEASUREMENT = "<measurement type='FAKE' typeDesc='FAKE'"
            + " typeDisplayName='FAKE' measuringInstrc='FAKE'><validationRule name='FAKE'/></measurement>";

    private void failOnceFor(String source) throws Exception {
        String name = switch (source) {
            case "file" -> {
                Files.writeString(builtIn, "<flowsheet name='builtin' display_name='Built-in sheet'"
                        + " dxcode_triggers='" + DIABETES + "'><item measurement_type='WT' display_name='Weight'/>"
                        + "<item measurement_type='BP' display_name='Blood pressure'/>" + FAKE_MEASUREMENT
                        + "</flowsheet>");
                yield "builtin";
            }
            case "clinic" -> {
                rows.stream().filter(r -> "clinic".equals(r.getName()))
                        .forEach(r -> r.setXmlContent(contentWithMeasurement("Clinic", "A1C")));
                yield "stored";
            }
            default -> {
                var upload = new Flowsheet();
                upload.setName("upload");
                upload.setEnabled(true);
                upload.setContent("<flowsheet name='upload'><item measurement_type='BP'/>"
                        + FAKE_MEASUREMENT + "</flowsheet>");
                when(settings.findAll()).thenReturn(List.of(upload));
                yield "upload";
            }
        };
        failImportOnce("name", name);
    }

    private void failImportOnce(String attribute, String value) {
        var failed = new java.util.concurrent.atomic.AtomicBoolean();
        doAnswer(call -> {
            List<XmlElement> roots = call.getArgument(0);
            boolean rethrowTransient = call.getArgument(1);
            for (int i = 0; i < roots.size(); i++) {
                XmlElement root = roots.get(i);
                if (value.equals(root.getAttributeValue(attribute)) && !failed.getAndSet(true)) {
                    if (rethrowTransient) {
                        throw new org.springframework.dao.QueryTimeoutException("FAKE import lookup timeout");
                    }
                    return new MeasurementTypeImportService.BatchImportResult(List.of(i), true);
                }
            }
            return new MeasurementTypeImportService.BatchImportResult(List.of(), false);
        }).when(measurementTypeImportService).importMeasurementsIsolatingFailures(anyList(), any(Boolean.class));
    }

    @Test
    void shouldStillLoadOtherSheets_whenOneDefinitionViolatesAStorageConstraint() throws Exception {
        var invalid = Files.writeString(files.resolve("invalid.xml"), "<flowsheet name='invalid'>"
                + "<measurement type='ARAD' typeDisplayName=''/></flowsheet>");
        configuration.setFlowSheets(List.of(invalid.toFile(), builtIn.toFile()));
        doAnswer(call -> {
            List<XmlElement> roots = call.getArgument(0);
            for (int i = 0; i < roots.size(); i++) {
                if ("invalid".equals(roots.get(i).getAttributeValue("name"))) {
                    return new MeasurementTypeImportService.BatchImportResult(List.of(i), false);
                }
            }
            return new MeasurementTypeImportService.BatchImportResult(List.of(), false);
        }).when(measurementTypeImportService).importMeasurementsIsolatingFailures(anyList(), any(Boolean.class));

        configuration.loadFlowsheets();

        assertThat(configuration.getFlowSheet("invalid")).isNull();
        assertThat(configuration.getFlowSheet("builtin").getMeasurementList()).containsExactly("WT", "BP");
    }

    @Test
    void shouldIsolateSingleBadFlowsheet_inMeasurementTypeImportService() throws Exception {
        var typeDao = mock(io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao.class);
        var validationsDao = mock(io.github.carlos_emr.carlos.commn.dao.ValidationsDao.class);
        var txManager = mock(org.springframework.transaction.PlatformTransactionManager.class);
        var txStatus = new org.springframework.transaction.support.SimpleTransactionStatus();
        when(txManager.getTransaction(any())).thenReturn(txStatus);
        when(typeDao.findByType("BAD")).thenThrow(new org.springframework.dao.DataIntegrityViolationException("FAKE constraint"));
        when(typeDao.findByType("GOOD")).thenReturn(List.of());
        when(validationsDao.findByDefinition(any())).thenReturn(List.of());
        doAnswer(call -> {
            io.github.carlos_emr.carlos.commn.model.Validations v = call.getArgument(0);
            v.setId(7);
            return null;
        }).when(validationsDao).persist(any());

        var service = new MeasurementTypeImportService(typeDao, validationsDao, txManager);
        var parser = new io.github.carlos_emr.carlos.utility.xml.tree.XmlTreeParser();
        XmlElement bad = parser.parse(
                new java.io.ByteArrayInputStream("<flowsheet name='bad'><measurement type='BAD'><validationRule name='n'/></measurement></flowsheet>".getBytes(java.nio.charset.StandardCharsets.UTF_8))).getRootElement();
        XmlElement good = parser.parse(
                new java.io.ByteArrayInputStream("<flowsheet name='good'><measurement type='GOOD' typeDisplayName='Good'><validationRule name='n'/></measurement></flowsheet>".getBytes(java.nio.charset.StandardCharsets.UTF_8))).getRootElement();

        var result = service.importMeasurementsIsolatingFailures(List.of(bad, good), true);
        assertThat(result.failedIndices()).containsExactly(0);
        assertThat(result.transientFailure()).isFalse();
        verify(typeDao).persist(any());
    }

    @Test
    void shouldEvictANewlyRegisteredSheet_whenDeletedBeforeTheFirstSuccessfulRefresh() {
        var previous = MeasurementTemplateFlowSheetConfig.INSTANCE.getAndSet(configuration);
        try {
            configuration.loadFlowsheets();
            var row = add("U2", null, null, null);
            var sheet = new MeasurementFlowSheet();
            sheet.setName(row.getName());
            sheet.setDisplayName(row.getDisplayName());
            sheet.parseDxTriggers(DIABETES);
            configuration.addFlowsheet(sheet, row.getId());
            assertThat(configuration.getFlowsheetsFromDxCodes(List.of(DIABETES))).contains("U2");

            rows.remove(row);
            configuration.evictDeletedCustomFlowsheet(row.getId());
            when(settings.findAll()).thenThrow(new org.springframework.dao.QueryTimeoutException("FAKE timeout"));
            assertThatThrownBy(configuration::reloadFlowsheets)
                    .isInstanceOf(org.springframework.dao.QueryTimeoutException.class);

            var current = MeasurementTemplateFlowSheetConfig.getInstance();
            assertThat(current.getFlowSheet("U2", PROVIDER, PATIENT)).isNull();
            assertThat(current.getFlowsheetDisplayNames()).doesNotContainKey("U2");
            assertThat(current.getFlowsheetsFromDxCodes(List.of(DIABETES))).containsExactly("builtin");
        } finally {
            MeasurementTemplateFlowSheetConfig.INSTANCE.set(previous);
        }
    }

    @Test
    void shouldNeverOfferADeletedClinicSheet_whenBothReloadAttemptsFail() {
        var previous = MeasurementTemplateFlowSheetConfig.INSTANCE.getAndSet(configuration);
        try {
            var deleted = add("clinic", FlowSheetUserCreated.SCOPE_CLINIC, null, content("Clinic", "A1C"));
            configuration.loadFlowsheets();
            var before = configuration.getDxTrigHash();
            assertThat(before.get(DIABETES)).contains("clinic");
            rows.remove(deleted);
            configuration.evictDeletedCustomFlowsheet(deleted.getId());
            when(settings.findAll()).thenThrow(new org.springframework.dao.QueryTimeoutException("FAKE timeout"));

            assertThatThrownBy(configuration::reloadFlowsheets)
                    .isInstanceOf(org.springframework.dao.QueryTimeoutException.class);
            var current = MeasurementTemplateFlowSheetConfig.getInstance();
            assertThat(current.getFlowSheet("clinic", PROVIDER, PATIENT)).isNull();
            assertThat(current.getFlowsheetDisplayNames()).doesNotContainKey("clinic");
            assertThat(current.getFlowsheetsFromDxCodes(List.of(DIABETES))).containsExactly("builtin");
            assertThat(before.get(DIABETES)).contains("clinic");
        } finally {
            MeasurementTemplateFlowSheetConfig.INSTANCE.set(previous);
        }
    }

    @Test
    void shouldServeTheLastSnapshotAndBackOff_whenTheRetryAlsoFails() {
        var previous = MeasurementTemplateFlowSheetConfig.INSTANCE.getAndSet(configuration);
        try {
            configuration.loadFlowsheets();
            var original = configuration.getFlowSheet("builtin");
            when(settings.findAll()).thenThrow(new IllegalStateException("FAKE offline"))
                    .thenThrow(new IllegalStateException("FAKE still offline")).thenReturn(List.of());
            assertThatThrownBy(configuration::reloadFlowsheets).isInstanceOf(IllegalStateException.class);
            assertThat(MeasurementTemplateFlowSheetConfig.getInstance().getFlowSheet("builtin")).isSameAs(original);
            assertThat(MeasurementTemplateFlowSheetConfig.getInstance().getFlowSheet("builtin")).isSameAs(original);

            configuration.reloadFlowsheets();
            assertThat(configuration.getFlowSheet("builtin")).isNotSameAs(original);
        } finally {
            MeasurementTemplateFlowSheetConfig.INSTANCE.set(previous);
        }
    }

    @Test
    void shouldUseUploadedXml_whenAnUnscopedPlaceholderHasTheSameName() {
        add("U2", null, null, null);
        var upload = new Flowsheet();
        upload.setName("U2");
        upload.setEnabled(true);
        upload.setContent("<flowsheet name='U2' display_name='Uploaded' program_triggers='31'>"
                + "<item measurement_type='WT'/></flowsheet>");
        when(settings.findAll()).thenReturn(List.of(upload));

        configuration.loadFlowsheets();

        assertThat(configuration.getFlowSheet("U2", PROVIDER, PATIENT).getMeasurementList()).containsExactly("WT");
        assertThat(configuration.getDisplayName("U2")).isEqualTo("Uploaded");
        assertThat(configuration.getFlowsheetsFromDxCodes(List.of(DIABETES))).doesNotContain("U2");
        assertThat(configuration.getFlowsheetsFromPrograms(List.of("31"))).containsExactly("U2");
    }

    @Test
    void shouldKeepProgramTrigger_whenReimportingExportWithEmptyDiagnoses() throws Exception {
        Files.writeString(builtIn, "<flowsheet name='builtin' display_name='Program' program_triggers='31,32'/>");
        configuration.loadFlowsheets();
        assertThat(configuration.getFlowsheetsFromPrograms(List.of("31"))).containsExactly("builtin");
        var upload = new Flowsheet();
        upload.setName("builtin");
        upload.setEnabled(true);
        upload.setContent(configuration.getExportFlowsheet(configuration.getFlowSheet("builtin")).toXml(XmlFormat.pretty()));
        when(settings.findAll()).thenReturn(List.of(upload));

        configuration.reloadFlowsheets();

        assertThat(configuration.getFlowSheet("builtin").isUploadedDefinition()).isTrue();
        assertThat(configuration.getFlowsheetsFromPrograms(List.of("31"))).containsExactly("builtin");
        assertThat(configuration.getFlowsheetsFromPrograms(List.of("32"))).containsExactly("builtin");
        assertThat(configuration.getFlowsheetsFromPrograms(List.of("3132"))).isEmpty();
        assertThat(configuration.getFlowsheetsFromDxCodes(List.of(""))).isEmpty();
    }

    @Test
    void shouldReplaceRuntimeVisibilityAndLeaveThePriorSnapshotIntact() {
        configuration.loadFlowsheets();
        var oldIndex = configuration.getDxTrigHash();
        String xml = "<flowsheet name='builtin' program_triggers='31, 32'/>";
        var program = configuration.createflowsheet(new java.io.ByteArrayInputStream(
                xml.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        assertThat(program.isTriggeredBy(List.of(DIABETES))).isFalse();
        assertThat(configuration.getFlowsheetForDxCode(DIABETES)).isNull();
        assertThat(oldIndex.get(DIABETES)).containsExactly("builtin");
        assertThat(configuration.getFlowsheetForProgramId("31")).containsExactly("builtin");
        assertThat(configuration.getFlowsheetsFromPrograms(List.of("31", "32"))).containsExactly("builtin");

        var replacement = new MeasurementFlowSheet();
        replacement.setName("builtin");
        replacement.setUniversal(true);
        configuration.addFlowsheet(replacement);
        configuration.addFlowsheet(program, 17);
        configuration.evictDeletedCustomFlowsheet(17);
        assertThat(configuration.getFlowSheet("builtin")).isSameAs(replacement);
        assertThat(configuration.getUniveralFlowsheets()).containsExactly("builtin");
        assertThat(configuration.getFlowsheetForProgramId("31")).isNull();
    }

    @Test
    void shouldKnowTheFileOfEachBuiltInFlowsheet_afterEveryLoad() {
        add("fcln", FlowSheetUserCreated.SCOPE_CLINIC, "builtin", content("Clinic version", "HDL"));

        configuration.loadFlowsheets();
        assertThat(configuration.getFileMap()).containsOnlyKeys("builtin").containsValue(builtIn.toFile());

        configuration.setFlowSheets(List.of());
        configuration.reloadFlowsheets();
        assertThat(configuration.getFileMap()).isEmpty();
    }

    @Test
    void shouldListCustomFlowsheet_onlyInTheChartsItWasMadeFor() {
        forPatient(add("fpat", FlowSheetUserCreated.SCOPE_PATIENT, null, content("Stored title", "A1C")), PATIENT);
        forProvider(add("fprv", FlowSheetUserCreated.SCOPE_PROVIDER, "", null), PROVIDER);
        forPatient(add("fver", FlowSheetUserCreated.SCOPE_PATIENT, "builtin", content("Stored title", "A1C")), PATIENT);
        forPatient(add("fdxx", FlowSheetUserCreated.SCOPE_PATIENT, null, null), PATIENT).setDxcodeTriggers("icd9:401");
        add("fcln", FlowSheetUserCreated.SCOPE_CLINIC, null, null);

        assertThat(flowsheetsListed(PATIENT, PROVIDER))
                .as("the version of the built-in sheet opens under the built-in entry; fdxx needs another diagnosis")
                .containsExactlyInAnyOrder("Built-in sheet", "FAKE fcln", "FAKE fpat", "FAKE fprv");
        assertThat(flowsheetsListed(PATIENT, OTHER_PROVIDER))
                .containsExactlyInAnyOrder("Built-in sheet", "FAKE fcln", "FAKE fpat");
        assertThat(flowsheetsListed(OTHER_PATIENT, PROVIDER))
                .containsExactlyInAnyOrder("Built-in sheet", "FAKE fcln", "FAKE fprv");
        assertThat(flowsheetsListed(OTHER_PATIENT, OTHER_PROVIDER))
                .containsExactlyInAnyOrder("Built-in sheet", "FAKE fcln");
    }

    @Test
    void shouldListCustomVersion_whenTheFlowsheetItReplacesIsNotOffered() {
        forProvider(add("fprv", FlowSheetUserCreated.SCOPE_PROVIDER, "builtin", content("Stored title", "A1C")), PROVIDER);
        forPatient(add("fpat", FlowSheetUserCreated.SCOPE_PATIENT, "builtin", content("Stored title", "HDL")), OTHER_PATIENT);

        switchedOff.add("builtin");
        assertThat(flowsheetsListed(PATIENT, PROVIDER)).as("the built-in sheet is switched off").containsExactly("FAKE fprv");
        assertThat(flowsheetsListed(OTHER_PATIENT, OTHER_PROVIDER)).containsExactly("FAKE fpat");
        assertThat(flowsheetsListed(PATIENT, OTHER_PROVIDER)).isEmpty();

        switchedOff.clear();
        forbidden.add("builtin");
        assertThat(flowsheetsListed(PATIENT, PROVIDER)).as("the user may not read the built-in sheet").containsExactly("FAKE fprv");

        forbidden.clear();
        assertThat(flowsheetsListed(PATIENT, PROVIDER)).as("it opens under the built-in entry").containsExactly("Built-in sheet");
        switchedOff.add("fprv");
        switchedOff.add("builtin");
        assertThat(flowsheetsListed(PATIENT, PROVIDER)).as("switched off itself").isEmpty();
    }

    @Test
    void shouldListCustomVersion_whenTheBuiltInEntryOpensAnotherOne() {
        forProvider(add("fpr1", FlowSheetUserCreated.SCOPE_PROVIDER, "builtin", content("Stored title", "A1C")), PROVIDER);
        forProvider(add("fpr2", FlowSheetUserCreated.SCOPE_PROVIDER_RENAMED, "builtin", content("Stored title", "HDL")), PROVIDER);
        forPatient(add("fbad", FlowSheetUserCreated.SCOPE_PATIENT, "builtin", "<flowsheet"), PATIENT);
        forPatient(add("fpat", FlowSheetUserCreated.SCOPE_PATIENT, "builtin", content("Stored title", "WT")), OTHER_PATIENT);

        assertThat(flowsheetsListed(PATIENT, PROVIDER))
                .containsExactlyInAnyOrder("Built-in sheet", "FAKE fpr2", "FAKE fbad");
        assertThat(configuration.getFlowSheet("builtin", PROVIDER, PATIENT).getMeasurementList()).containsExactly("A1C");
        assertThat(configuration.getFlowSheet("fpr2", PROVIDER, PATIENT).getMeasurementList()).containsExactly("HDL");
        assertThat(flowsheetsListed(OTHER_PATIENT, PROVIDER))
                .as("the patient's version comes before the provider's")
                .containsExactlyInAnyOrder("Built-in sheet", "FAKE fpr1", "FAKE fpr2");
        assertThat(configuration.getFlowSheet("builtin", PROVIDER, OTHER_PATIENT).getMeasurementList()).containsExactly("WT");
    }

    @Test
    void shouldOfferTheBuiltInFlowsheet_whenOnlyItsCustomVersionIsSwitchedOff() {
        forProvider(add("fpr1", FlowSheetUserCreated.SCOPE_PROVIDER, "builtin", content("Stored title", "A1C")), PROVIDER);

        switchedOff.add("fpr1");
        assertThat(flowsheetsListed(PATIENT, PROVIDER)).containsExactly("Built-in sheet");
        assertThat(configuration.getFlowSheet("builtin", PROVIDER, PATIENT).getMeasurementList()).containsExactly("WT", "BP");
        assertThat(configuration.getScopedFlowsheets(PROVIDER, PATIENT, List.of("builtin")))
                .as("a list that does not ask for the switch itself").isEmpty();

        forProvider(add("fpr2", FlowSheetUserCreated.SCOPE_PROVIDER, "builtin", content("Stored title", "HDL")), PROVIDER);
        assertThat(flowsheetsListed(PATIENT, PROVIDER)).as("another version keeps its own link")
                .containsExactlyInAnyOrder("Built-in sheet", "FAKE fpr2");
        assertThat(configuration.getFlowSheet("builtin", PROVIDER, PATIENT).getMeasurementList()).containsExactly("WT", "BP");
    }

    /** The flowsheets the eChart's Measurements box lists for a patient with diabetes. */
    private List<String> flowsheetsListed(int patient, String provider) {
        configuration.reloadFlowsheets();
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn(provider);
        when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenAnswer(call ->
                !forbidden.contains(call.<String>getArgument(1).replace("_flowsheet.", "")));
        registerMock(MeasurementGroupStyleDao.class, mock(MeasurementGroupStyleDao.class));
        registerMock(MeasurementDao.class, mock(MeasurementDao.class));
        registerMock(AdmissionDao.class, mock(AdmissionDao.class));
        SecObjPrivilegeDao ownRights = mock(SecObjPrivilegeDao.class);
        when(ownRights.findByObjectNames(any())).thenAnswer(call -> forbidden.stream()
                .filter(name -> call.<Collection<String>>getArgument(0).contains("_flowsheet." + name))
                .map(UserCreatedFlowsheetScopeUnitTest::denied).toList());
        registerMock(SecObjPrivilegeDao.class, ownRights);
        var request = new MockHttpServletRequest();
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", provider);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        EctSessionBean chart = mock(EctSessionBean.class);
        chart.demographicNo = String.valueOf(patient);
        when(chart.getDemographicNo()).thenReturn(String.valueOf(patient));
        chart.appointmentNo = "0";
        var panel = new NavBarDisplayDAO();
        try (var config = mockStatic(MeasurementTemplateFlowSheetConfig.class);
                var _ = mockConstruction(dxResearchBeanHandler.class, (problems, context) ->
                        when(problems.getActiveCodeListWithCodingSystem()).thenReturn(new Vector<>(List.of(DIABETES))));
                var _ = mockConstruction(EctMeasurementsDataBeanHandler.class, (readings, context) ->
                        when(readings.getMeasurementsDataVector()).thenReturn(new Vector<>()))) {
            config.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(configuration);
            var action = newController(EctDisplayMeasurementsController.class, security, settings);
            assertThat(action.getInfo(chart, request, PageRequests.messages(), panel)).isTrue();
        }
        List<String> titles = new ArrayList<>();
        for (int i = 0; i < panel.numItems(); i++) {
            titles.add(panel.getItem(i).getLinkTitle());
        }
        titles.remove("Health Tracker");
        return titles;
    }

    private Object store(Flowsheet setting) {
        return setting.isEnabled() ? switchedOff.remove(setting.getName()) : switchedOff.add(setting.getName());
    }

    private static Flowsheet switchedOff(String name) {
        Flowsheet setting = new Flowsheet();
        setting.setName(name);
        setting.setExternal(true);
        setting.setEnabled(false);
        return setting;
    }

    private static SecObjPrivilege denied(String flowsheet) {
        SecObjPrivilege right = new SecObjPrivilege();
        right.setId(new SecObjPrivilegePrimaryKey("doctor", "_flowsheet." + flowsheet));
        right.setPrivilege("o");
        right.setPriority(0);
        return right;
    }

    private FlowSheetUserCreated add(String name, String scope, String template, String xmlContent) {
        FlowSheetUserCreated row = new FlowSheetUserCreated();
        ReflectionTestUtils.setField(row, "id", rows.size() + 1);
        row.setName(name);
        row.setDisplayName("FAKE " + name);
        row.setDxcodeTriggers(DIABETES);
        row.setWarningColour("#E00000");
        row.setRecommendationColour("yellow");
        row.setScope(scope);
        row.setTemplate(template);
        row.setXmlContent(xmlContent);
        rows.add(row);
        return row;
    }

    private static FlowSheetUserCreated forPatient(FlowSheetUserCreated row, int demographicNo) {
        row.setScopeDemographicNo(demographicNo);
        return row;
    }

    private static FlowSheetUserCreated forProvider(FlowSheetUserCreated row, String providerNo) {
        row.setScopeProviderNo(providerNo);
        return row;
    }

    /** The content the flowsheet manager stores: the exported form, in its own namespace. */
    private static String content(String title, String... types) {
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<flowsheet xmlns=\"flowsheets.oscarehr.org\" name=\"stored\" display_name=\"" + title + "\">"
                + "<indicator key=\"LOW\" colour=\"#123456\"/><header display_name=\"General\">");
        for (String type : types) {
            xml.append("<item measurement_type=\"").append(type).append("\" display_name=\"").append(type).append("\"/>");
        }
        return xml.append("</header></flowsheet>").toString();
    }

    private static String contentWithMeasurement(String title, String... types) {
        return content(title, types).replace("</flowsheet>", FAKE_MEASUREMENT + "</flowsheet>");
    }

    /** Answers each lookup from {@link #rows}, as the queries of the real DAO do. */
    private FlowSheetUserCreatedDao storedRows() {
        FlowSheetUserCreatedDao dao = mock(FlowSheetUserCreatedDao.class);
        when(dao.getAllUserCreatedFlowSheets()).thenAnswer(call -> List.copyOf(rows));
        when(dao.findByPatientScope(anyString(), anyInt())).thenAnswer(call -> first(FlowSheetUserCreated.SCOPE_PATIENT,
                row -> row.getScopeDemographicNo(), call.getArgument(1), FlowSheetUserCreated::getTemplate, call.getArgument(0)));
        when(dao.findByProviderScope(anyString(), anyString())).thenAnswer(call -> first(FlowSheetUserCreated.SCOPE_PROVIDER,
                row -> row.getScopeProviderNo(), call.getArgument(1), FlowSheetUserCreated::getTemplate, call.getArgument(0)));
        when(dao.findByClinicScope(anyString())).thenAnswer(call -> first(FlowSheetUserCreated.SCOPE_CLINIC,
                row -> null, null, FlowSheetUserCreated::getTemplate, call.getArgument(0)));
        when(dao.findByPatientScopeName(anyString(), anyInt())).thenAnswer(call -> first(FlowSheetUserCreated.SCOPE_PATIENT,
                row -> row.getScopeDemographicNo(), call.getArgument(1), FlowSheetUserCreated::getName, call.getArgument(0)));
        when(dao.findByProviderScopeName(anyString(), anyString())).thenAnswer(call -> first(FlowSheetUserCreated.SCOPE_PROVIDER,
                row -> row.getScopeProviderNo(), call.getArgument(1), FlowSheetUserCreated::getName, call.getArgument(0)));
        when(dao.findByClinicScopeName(anyString())).thenAnswer(call -> first(FlowSheetUserCreated.SCOPE_CLINIC,
                row -> null, null, FlowSheetUserCreated::getName, call.getArgument(0)));
        return dao;
    }

    private FlowSheetUserCreated first(String scope, Function<FlowSheetUserCreated, Object> owner, Object wanted,
            Function<FlowSheetUserCreated, String> column, String value) {
        return rows.stream()
                .filter(row -> scope.equals(row.getScope())
                        || FlowSheetUserCreated.isProviderScope(scope) && FlowSheetUserCreated.isProviderScope(row.getScope()))
                .filter(row -> Objects.equals(owner.apply(row), wanted) && value.equals(column.apply(row)))
                .findFirst().orElse(null);
    }

    @Test
    void shouldLoadAgainOnFirstChart_whenTheStartupAttemptThrows() {
        var config = spy(configuration);
        doThrow(new IllegalStateException("synthetic preload failure")).doCallRealMethod().when(config).loadFlowsheets();
        var previous = MeasurementTemplateFlowSheetConfig.INSTANCE.getAndSet(config);
        try {
            assertThatThrownBy(MeasurementTemplateFlowSheetConfig::getInstance).isInstanceOf(IllegalStateException.class);
            assertThat(MeasurementTemplateFlowSheetConfig.getInstance().getFlowSheet("builtin").getMeasurementList())
                    .containsExactly("WT", "BP");
        } finally {
            MeasurementTemplateFlowSheetConfig.INSTANCE.set(previous);
        }
    }
}
