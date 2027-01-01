/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDeletedDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroup;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.MeasurementTypeDeleted;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctValidationsBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.MeasurementTypes;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeLoader;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypePersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The pages of the types of measurements, from the address to the database access.
 *
 * <p>The description, the display name and the measuring instruction have columns of 255 characters, the code of 50 and
 * the rule of 100. Each value is measured itself: one that fills its column is stored whole, and one character more is
 * told on the form, naming that field, before anything is written.</p>
 */
@Tag("unit")
@Tag("measurement")
@Isolated("changes the language of the Java process")
@DisplayName("Types of measurements")
class MeasurementTypeControllerUnitTest extends CarlosUnitTestBase {

    private static final String AREA = "/encounter/oscarMeasurements/";
    private static final String PAGES = "/WEB-INF/jsp/encounter/oscarMeasurements/";
    private static final String LIST = "/carlos/encounter/oscarMeasurements/SetupDisplayMeasurementTypes";
    private static final String CODE = "SYNLEN";
    private static final int COLUMN_WIDTH = 255;
    /** Characters that the form accepts. */
    private static final String PERMITTED = "Synthetic text, v1.0? ok_";

    private final MeasurementTypeDao types = mock(MeasurementTypeDao.class);
    private final MeasurementGroupDao groups = mock(MeasurementGroupDao.class);
    private final MeasurementTypeDeletedDao deleted = mock(MeasurementTypeDeletedDao.class);
    private final ValidationsDao rules = mock(ValidationsDao.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final MeasurementTypes inCharts = mock(MeasurementTypes.class);
    private final Map<String, String> form = new HashMap<>();
    private MockedStatic<MeasurementTypes> catalogue;
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    /** The three texts of a type, each with its name on the page and in the form. */
    private enum TextField {
        DESCRIPTION("Type Description", "typeDesc", MeasurementType::getTypeDescription),
        DISPLAY_NAME("Display Name", "typeDisplayName", MeasurementType::getTypeDisplayName),
        MEASURING_INSTRUCTION("Measuring Instruction", "measuringInstrc", MeasurementType::getMeasuringInstruction);

        private final String label;
        private final String field;
        private final Function<MeasurementType, String> stored;

        TextField(String label, String field, Function<MeasurementType, String> stored) {
            this.label = label;
            this.field = field;
            this.stored = stored;
        }
    }

    @BeforeEach
    void open() {
        grant("_admin", true);
        grant("_admin.measurements", true);
        catalogue = mockStatic(MeasurementTypes.class);
        catalogue.when(MeasurementTypes::getInstance).thenReturn(inCharts);
        when(rules.findAll()).thenReturn(List.of(rule(4, "Numeric"), rule(9, "Blood pressure")));
        pages = PageServletFixture.with(rights, MeasurementTypeController.class, () -> new MeasurementTypeController(
                new MeasurementTypeLoader(types, rules), new MeasurementTypePersister(types, groups, deleted)));
        form.put("type", CODE);
        form.put("typeDesc", "Synthetic description");
        form.put("typeDisplayName", "Synthetic display name");
        form.put("measuringInstrc", "Synthetic instruction");
        form.put("validation", "1");
    }

    @AfterEach
    void close() {
        pages.close();
        catalogue.close();
    }

    private void grant(String object, boolean granted) {
        when(rights.hasPrivilege(any(), eq(object), eq("w"), isNull())).thenReturn(granted);
    }

    private static Validations rule(int id, String name) {
        Validations rule = new Validations();
        rule.setId(id);
        rule.setName(name);
        return rule;
    }

    private static MeasurementType type(int id, String code, String name, String rule) {
        MeasurementType type = new MeasurementType();
        ReflectionTestUtils.setField(type, "id", id);
        type.setType(code);
        type.setTypeDisplayName(name);
        type.setTypeDescription("FAKE description of " + code);
        type.setMeasuringInstruction("FAKE instruction");
        type.setValidation(rule);
        return type;
    }

    private MockHttpServletResponse send(String method, String address, Map<String, String> values) throws Exception {
        request = pages.signedIn(method, AREA + address);
        values.forEach((name, value) -> {
            if (value != null) {
                request.addParameter(name, value);
            }
        });
        return pages.send(request);
    }

    /** Sends the form; the page that comes back always has the form for the next type. */
    private void add() throws Exception {
        assertThat(send("POST", "AddMeasurementType", form).getForwardedUrl()).isEqualTo(PAGES + "AddMeasurementType.jsp");
        assertRulesOffered();
    }

    private void addInstruction() throws Exception {
        assertThat(send("POST", "AddMeasuringInstruction", form).getForwardedUrl())
                .isEqualTo(PAGES + "AddMeasuringInstruction.jsp");
        assertRulesOffered();
    }

    private void assertRulesOffered() {
        assertThat(((MeasurementTypeFormViewModel) request.getAttribute("page")).rules())
                .extracting(EctValidationsBean::getName, EctValidationsBean::getId)
                .containsExactly(tuple("Blood pressure", 9), tuple("Numeric", 4));
    }

    private List<?> errors() {
        return shown("actionErrors");
    }

    private List<?> notes() {
        return shown("actionMessages");
    }

    private List<?> shown(String messages) {
        return request.getAttribute(messages) instanceof List<?> texts ? texts : List.of();
    }

    private MeasurementType stored() {
        ArgumentCaptor<MeasurementType> row = ArgumentCaptor.forClass(MeasurementType.class);
        verify(types).persist(row.capture());
        return row.getValue();
    }

    private void assertNothingWritten() {
        verify(types, never()).persist(any());
        verify(types, never()).remove(any(Object.class));
        verifyNoInteractions(groups, deleted, inCharts);
    }

    // Rights and methods

    @ParameterizedTest
    @ValueSource(strings = {"AddMeasurementType", "AddMeasuringInstruction", "DeleteMeasurementTypes"})
    void shouldAnswerPostOnly_forAWrite(String address) throws Exception {
        form.put("deleteCheckbox", "7");
        for (String method : List.of("GET", "HEAD")) {
            MockHttpServletResponse response = send(method, address, form);
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).contains("POST").doesNotContain("GET");
        }
        verifyNoInteractions(types, groups, deleted, rules, rights, inCharts);
    }

    @ParameterizedTest
    @CsvSource({"GET,SetupDisplayMeasurementTypes", "GET,SetupAddMeasurementType", "GET,SetupAddMeasuringInstruction",
        "POST,AddMeasurementType", "POST,AddMeasuringInstruction", "POST,DeleteMeasurementTypes"})
    void shouldRefuse_withoutARightToWrite(String method, String address) throws Exception {
        grant("_admin", false);
        grant("_admin.measurements", false);
        form.put("deleteCheckbox", "7");

        assertThat(send(method, address, form).getStatus()).isEqualTo(403);
        verifyNoInteractions(types, groups, deleted, rules, inCharts);
    }

    @ParameterizedTest
    @CsvSource({"_admin,GET,SetupDisplayMeasurementTypes,true", "_admin,GET,SetupAddMeasurementType,false",
        "_admin,GET,SetupAddMeasuringInstruction,false", "_admin,POST,AddMeasurementType,true",
        "_admin,POST,AddMeasuringInstruction,true", "_admin,POST,DeleteMeasurementTypes,true",
        "_admin.measurements,GET,SetupDisplayMeasurementTypes,true", "_admin.measurements,GET,SetupAddMeasurementType,true",
        "_admin.measurements,GET,SetupAddMeasuringInstruction,true", "_admin.measurements,POST,AddMeasurementType,true",
        "_admin.measurements,POST,AddMeasuringInstruction,true", "_admin.measurements,POST,DeleteMeasurementTypes,true"})
    void shouldLetIn_withOneOfTheRightsOfThePage(String object, String method, String address, boolean letIn)
            throws Exception {
        grant("_admin", "_admin".equals(object));
        grant("_admin.measurements", "_admin.measurements".equals(object));

        assertThat(send(method, address, form).getStatus() != 403).isEqualTo(letIn);
    }

    // What the pages show

    @Test
    void shouldListTheTypesWithTheNamesOfTheirRules_inTheOrderOfTheClinic() throws Exception {
        when(types.findAllOrderByName()).thenReturn(List.of(type(8, "BP", "FAKE Blood pressure", "9"),
                type(3, "WT", "FAKE Weight", "4"), type(5, "GONE", "FAKE rule deleted", "77"),
                type(6, "NONE", "FAKE without a rule", null), type(7, "EMPTY", "FAKE with an empty rule", "")));

        assertThat(send("GET", "SetupDisplayMeasurementTypes", Map.of()).getForwardedUrl())
                .isEqualTo(PAGES + "DisplayMeasurementTypes.jsp");

        assertThat(((MeasurementTypesViewModel) request.getAttribute("page")).types())
                .extracting(EctMeasurementTypesBean::getId, EctMeasurementTypesBean::getType,
                        EctMeasurementTypesBean::getTypeDisplayName, EctMeasurementTypesBean::getValidation)
                .containsExactly(tuple(8, "BP", "FAKE Blood pressure", "Blood pressure"),
                        tuple(3, "WT", "FAKE Weight", "Numeric"));
    }

    @Test
    void shouldOfferTheRules_forANewType() throws Exception {
        assertThat(send("GET", "SetupAddMeasurementType", Map.of()).getForwardedUrl())
                .isEqualTo(PAGES + "AddMeasurementType.jsp");
        assertRulesOffered();
        assertThat(errors()).isEmpty();
    }

    @Test
    void shouldOfferTheTypesAndTheRules_forANewInstruction() throws Exception {
        when(types.findUniqueTypeDisplayNames()).thenReturn(List.of("FAKE Height", "FAKE Weight"));

        assertThat(send("GET", "SetupAddMeasuringInstruction", Map.of()).getForwardedUrl())
                .isEqualTo(PAGES + "AddMeasuringInstruction.jsp");
        assertRulesOffered();
        assertThat(((MeasurementTypeFormViewModel) request.getAttribute("page")).typeNames())
                .containsExactly("FAKE Height", "FAKE Weight");
    }

    // A new type

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldUseTheSameCapitalLetters_whateverTheLanguageOfTheServer(boolean present) throws Exception {
        when(types.findByType("ID")).thenReturn(present ? List.of(new MeasurementType()) : List.of());
        form.put("type", "id");
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            add();
        } finally {
            Locale.setDefault(previous);
        }

        verify(types).findByType("ID");
        if (present) {
            assertThat(errors()).isEqualTo(List.of("The entered type already exists"));
            assertNothingWritten();
        } else {
            assertThat(stored().getType()).isEqualTo("ID");
        }
    }

    @Test
    void shouldLookOnlyAfterTheOthersAreDone_whenATypeIsAdded() throws Exception {
        add();

        var order = inOrder(types, inCharts);
        order.verify(types).lockForAddition();
        order.verify(types).findByType(CODE);
        order.verify(types).persist(any());
        order.verify(inCharts).reInit();
    }

    @ParameterizedTest
    @CsvSource({
            "en, Measurement type has been added successfully!",
            "es, ¡El tipo de medición se agregó exitosamente!",
            "fr, Le type de mesure a été ajouté avec succès\u00a0!",
            "pl, Rodzaj pomiaru został pomyślnie dodany!",
            "pt-BR, O tipo de medição foi adicionado com sucesso!"
    })
    void shouldShowTheCompleteConfirmation_inTheUsersLanguage(String language, String expected) throws Exception {
        request = pages.signedIn("POST", AREA + "AddMeasurementType");
        request.addHeader("Accept-Language", language);
        form.forEach(request::addParameter);
        pages.send(request);

        assertThat(notes()).isEqualTo(List.of(expected));
        assertThat(errors()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(TextField.class)
    void shouldStoreTheWholeValue_whenATextFieldFillsItsColumn(TextField field) throws Exception {
        String value = permittedText(COLUMN_WIDTH);
        form.put(field.field, value);

        add();

        assertThat(errors()).isEmpty();
        MeasurementType stored = stored();
        assertThat(field.stored.apply(stored)).isEqualTo(value).hasSize(COLUMN_WIDTH);
        assertThat(stored.getType()).isEqualTo(CODE);
        assertThat(stored.getValidation()).isEqualTo("1");
    }

    @ParameterizedTest
    @EnumSource(TextField.class)
    void shouldReportTheFieldWithoutWriting_whenATextFieldExceedsItsColumn(TextField field) throws Exception {
        String value = permittedText(COLUMN_WIDTH + 1);
        form.put(field.field, value);

        add();

        // Only the length: every character is one that the form accepts.
        assertThat(errors()).isEqualTo(List.of(tooLong(field.label, COLUMN_WIDTH)));
        assertThat(errors().toString()).doesNotContain(value);
        assertNothingWritten();
    }

    @Test
    void shouldReportEveryOverlongTextField_whenAllThreeExceedTheirColumns() throws Exception {
        String value = permittedText(COLUMN_WIDTH + 1);
        for (TextField field : TextField.values()) {
            form.put(field.field, value);
        }

        add();

        assertThat(errors()).isEqualTo(List.of(tooLong(TextField.DESCRIPTION.label, COLUMN_WIDTH),
                tooLong(TextField.DISPLAY_NAME.label, COLUMN_WIDTH),
                tooLong(TextField.MEASURING_INSTRUCTION.label, COLUMN_WIDTH)));
        assertNothingWritten();
    }

    @Test
    void shouldNotEchoRawValue_whenATextFieldContainsInvalidCharacters() throws Exception {
        String value = "<b>" + permittedText(COLUMN_WIDTH - 2);
        form.put("typeDesc", value);

        add();

        assertThat(errors()).isEqualTo(List.of("Type Description is invalid"));
        assertThat(errors().toString()).doesNotContain("<b>").doesNotContain(value);
        assertNothingWritten();
    }

    @Test
    void shouldStillReportAnOverlongField_whenMeasuringInstructionIsOmitted() throws Exception {
        String value = permittedText(COLUMN_WIDTH + 1);
        form.put("measuringInstrc", null);
        form.put("typeDisplayName", value);

        add();

        assertThat(errors()).isEqualTo(List.of(tooLong(TextField.DISPLAY_NAME.label, COLUMN_WIDTH)));
        assertNothingWritten();
    }

    @Test
    void shouldReportEveryField_whenTheCodeAndTheTextsAreInvalid() throws Exception {
        String code = "a".repeat(50) + "<";
        form.put("type", code);
        form.put("typeDesc", "Description!");
        form.put("typeDisplayName", "Display name!");
        form.put("measuringInstrc", "Instruction!");

        add();

        assertThat(errors()).isEqualTo(List.of("Type is invalid", "Type Description is invalid",
                "Display Name is invalid", "Measuring Instruction is invalid"));
        assertThat(errors().toString()).doesNotContain(code, "Description!", "Display name!", "Instruction!");
        assertNothingWritten();
    }

    @Test
    void shouldAcceptCode_whenTrimmedCodeFillsItsColumn() throws Exception {
        String code = "a".repeat(50);
        form.put("type", "  " + code + "  ");

        add();

        assertThat(errors()).isEmpty();
        assertThat(stored().getType()).isEqualTo(code.toUpperCase(Locale.ROOT));
    }

    @Test
    void shouldReportCodeWithoutEchoing_whenTrimmedCodeExceedsItsColumn() throws Exception {
        String code = "a".repeat(51);
        form.put("type", "  " + code + "  ");

        add();

        assertThat(errors()).isEqualTo(List.of(tooLong("Type", 50)));
        assertThat(errors().toString()).doesNotContain(code);
        assertNothingWritten();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" \t "})
    void shouldReportRequiredFieldsWithoutWriting_whenDescriptionAndDisplayNameAreBlank(String value) throws Exception {
        form.put("typeDesc", value);
        form.put("typeDisplayName", value);

        add();

        assertThat(errors()).isEqualTo(List.of("Type Description is required", "Display Name is required"));
        assertNothingWritten();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" \t "})
    void shouldReportRequiredFieldsWithoutWriting_whenCodeAndDescriptionAreMissing(String value) throws Exception {
        form.put("type", value);
        form.put("typeDesc", null);

        add();

        assertThat(errors()).isEqualTo(List.of("Type is required", "Type Description is required"));
        verifyNoInteractions(types, inCharts);
    }

    @Test
    void shouldFindTheTypeThatIsThere_whenTheCodeIsTypedWithSpaces() throws Exception {
        when(types.findByType(CODE)).thenReturn(List.of(new MeasurementType()));
        form.put("type", "  syNlEn  ");

        add();

        assertThat(errors()).isEqualTo(List.of("The entered type already exists"));
        assertThat(notes()).isEmpty();
        assertNothingWritten();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" \t "})
    void shouldAskForTheRule_whenItIsBlank(String value) throws Exception {
        form.put("validation", value);

        add();

        assertThat(errors()).isEqualTo(List.of("Validation is required"));
        assertNothingWritten();
    }

    @Test
    void shouldReportTheRule_whenItIsInvalidAndTooLong() throws Exception {
        String value = "1".repeat(100) + "<";
        form.put("validation", value);

        add();

        assertThat(errors()).isEqualTo(List.of("Validation is invalid"));
        assertThat(errors().toString()).doesNotContain(value);
        assertNothingWritten();
    }

    @Test
    void shouldReportTheRuleWithoutEchoing_whenItExceedsItsColumn() throws Exception {
        String value = "1".repeat(101);
        form.put("validation", value);

        add();

        assertThat(errors()).isEqualTo(List.of(tooLong("Validation", 100)));
        assertThat(errors().toString()).doesNotContain(value);
        assertNothingWritten();
    }

    // One more instruction for a type

    /** The confirmation has a place for the sign at its end. */
    @Test
    void shouldStoreTheInstructionAndSaySo_whenTheTypeIsKnown() throws Exception {
        when(types.findByTypeDisplayName("Synthetic display name"))
                .thenReturn(List.of(type(3, "SYNWT", "Synthetic display name", "4")));
        form.put("measuringInstrc", "in kg");
        form.put("validation", "9");

        addInstruction();

        assertThat(stored()).extracting(MeasurementType::getType, MeasurementType::getTypeDisplayName,
                MeasurementType::getTypeDescription, MeasurementType::getMeasuringInstruction, MeasurementType::getValidation)
                .containsExactly("SYNWT", "Synthetic display name", "FAKE description of SYNWT", "in kg", "9");
        assertThat(notes()).isEqualTo(List.of("Measuring Instruction has been added successfully!"));
        assertThat(errors()).isEmpty();
    }

    @Test
    void shouldLetTheChartsUseTheInstructionAtOnce_whenItIsStored() throws Exception {
        when(types.findByTypeDisplayName("Synthetic display name"))
                .thenReturn(List.of(type(3, "SYNWT", "Synthetic display name", "4")));

        addInstruction();

        var order = inOrder(types, inCharts);
        order.verify(types).lockForAddition();
        order.verify(types).persist(any());
        order.verify(inCharts).reInit();
    }

    @Test
    void shouldStoreNothing_whenNoTypeHasTheDisplayName() throws Exception {
        addInstruction();

        assertThat(errors()).isEqualTo(List.of("Display Name is invalid"));
        assertThat(errors().toString()).doesNotContain("Synthetic display name");
        assertNothingWritten();
    }

    @Test
    void shouldStoreNothing_whenTheTypeHasTheInstructionAlready() throws Exception {
        when(types.findByMeasuringInstructionAndTypeDisplayName("Synthetic instruction", "Synthetic display name"))
                .thenReturn(List.of(new MeasurementType()));

        addInstruction();

        assertThat(errors()).isEqualTo(List.of("The entered type already exists"));
        assertNothingWritten();
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldAskForEachMissingField_whenTheNameOrTheInstructionIsMissing(String value) throws Exception {
        Map<String, String> expected = Map.of(
                "typeDisplayName", "Display Name is required",
                "measuringInstrc", "Measuring Instruction is required");
        for (String field : List.of("typeDisplayName", "measuringInstrc")) {
            String typed = form.put(field, value);
            addInstruction();
            assertThat(errors()).isEqualTo(List.of(expected.get(field)));
            form.put(field, typed);
        }
        assertNothingWritten();
    }

    @Test
    void shouldAskForBothFields_whenTheNameAndTheInstructionAreEmpty() throws Exception {
        form.put("typeDisplayName", "");
        form.put("measuringInstrc", "");

        addInstruction();

        assertThat(errors()).isEqualTo(List.of("Display Name is required", "Measuring Instruction is required"));
        assertNothingWritten();
    }

    @Test
    void shouldReportAnInstruction_thatIsInvalidAndTooLong() throws Exception {
        String value = "<" + permittedText(COLUMN_WIDTH);
        form.put("measuringInstrc", value);

        addInstruction();

        assertThat(errors()).isEqualTo(List.of("Measuring Instruction is invalid"));
        assertThat(errors().toString()).doesNotContain(value);
        assertNothingWritten();
    }

    @Test
    void shouldReportInstructionWithoutEchoing_whenItExceedsItsColumn() throws Exception {
        String value = permittedText(COLUMN_WIDTH + 1);
        form.put("measuringInstrc", value);

        addInstruction();

        assertThat(errors()).isEqualTo(List.of(tooLong("Measuring Instruction", COLUMN_WIDTH)));
        assertThat(errors().toString()).doesNotContain(value);
        assertNothingWritten();
    }

    // Deleting

    @Test
    void shouldDeleteTheTickedTypesAndShowTheOthers_whenDeleteIsPosted() throws Exception {
        when(types.find((Object) 3)).thenReturn(type(3, "WT", "FAKE Weight", "4"));
        when(types.find((Object) 8)).thenReturn(type(8, "BP", "FAKE Blood pressure", "9"));
        MeasurementGroup member = new MeasurementGroup();
        member.setId(41);
        when(groups.findByTypeDisplayName("FAKE Weight")).thenReturn(List.of(member));
        request = pages.signedIn("POST", AREA + "DeleteMeasurementTypes");
        request.addParameter("deleteCheckbox", "3", "8", "99");

        assertThat(pages.send(request).getRedirectedUrl()).isEqualTo(LIST);

        verify(types).remove((Object) 3);
        verify(types).remove((Object) 8);
        verify(types, never()).remove((Object) 99);
        verify(groups).remove((Object) 41);
        ArgumentCaptor<MeasurementTypeDeleted> copies = ArgumentCaptor.forClass(MeasurementTypeDeleted.class);
        verify(deleted, times(2)).persist(copies.capture());
        assertThat(copies.getAllValues()).extracting(MeasurementTypeDeleted::getType,
                        MeasurementTypeDeleted::getTypeDisplayName, MeasurementTypeDeleted::getTypeDescription,
                        MeasurementTypeDeleted::getMeasuringInstruction, MeasurementTypeDeleted::getValidation)
                .containsExactly(tuple("WT", "FAKE Weight", "FAKE description of WT", "FAKE instruction", "4"),
                        tuple("BP", "FAKE Blood pressure", "FAKE description of BP", "FAKE instruction", "9"));
        assertThat(copies.getAllValues()).allSatisfy(copy -> assertThat(copy.getDateDeleted()).isNotNull());
        verify(inCharts).reInit();
    }

    /** The upload of a flowsheet with new types uses this to let the charts see them. */
    @Test
    void shouldOnlyReadTheTypesForTheChartsAnew_whenNoneIsTicked() throws Exception {
        assertThat(send("POST", "DeleteMeasurementTypes", Map.of()).getRedirectedUrl()).isEqualTo(LIST);

        verify(inCharts).reInit();
        verifyNoInteractions(types, groups, deleted);
    }

    @Test
    void shouldDeleteNone_whenANumberCannotBeRead() throws Exception {
        request = pages.signedIn("POST", AREA + "DeleteMeasurementTypes");
        request.addParameter("deleteCheckbox", "3", "FAKE");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(types, groups, deleted, inCharts);
    }

    private static String permittedText(int length) {
        return PERMITTED.repeat(length / PERMITTED.length() + 1).substring(0, length);
    }

    private static String tooLong(String field, int longest) {
        return field + " cannot be more than " + longest + " characters";
    }
}
