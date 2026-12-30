/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.MeasurementTypes;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Field-length tests for the Add Measurement Type form (issue #6342).
 *
 * <p>The description, display name and measuring instruction are stored in the VARCHAR(255)
 * {@code typeDescription}, {@code typeDisplayName} and {@code measuringInstruction} columns of
 * {@code measurementType} (V1 baseline schema). Each submitted value must be measured itself: a
 * value that fills its column is stored whole, and one character more is reported on the form,
 * naming that field, before anything is written. The measurement code keeps its own 50-character
 * check, so a short code no longer lets a longer text field through.</p>
 *
 * <p>{@code getText} echoes the message key and its arguments, so the assertions read exactly what
 * the form's {@code actionErrors} list is asked to show.</p>
 *
 * @since 2026-11-25
 */
@Tag("unit")
class EctAddMeasurementTypeControllerFieldLengthUnitTest extends CarlosUnitTestBase {

    /** Already upper case, so the duplicate lookup sees the code unchanged. */
    private static final String CODE = "SYNLEN";
    private static final int COLUMN_WIDTH = 255;
    /** Characters that the form's own pattern ({@code ^[\w\s,.?]*$}) accepts. */
    private static final String PERMITTED = "Synthetic text, v1.0? ok_";

    private MeasurementTypeDao dao;
    private SecurityInfoManager security;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<LoggedInInfo> loginContext;
    private MockedStatic<MeasurementTypes> catalog;
    private EctAddMeasurementTypeController action;
    private final Map<String, Object> form = new HashMap<>();
    private final PageMessages messages = PageRequests.messageKeys();

    /** The three free-text columns, each named on the form by the label the action gives it. */
    private enum TextField {
        DESCRIPTION("The type description ",
                "typeDesc", MeasurementType::getTypeDescription),
        DISPLAY_NAME("The display name ",
                "typeDisplayName", MeasurementType::getTypeDisplayName),
        MEASURING_INSTRUCTION("The measuring instruction ",
                "measuringInstrc", MeasurementType::getMeasuringInstruction);

        private final String label;
        /** The name of the field in the form. */
        private final String field;
        private final Function<MeasurementType, String> stored;

        TextField(String label, String field, Function<MeasurementType, String> stored) {
            this.label = label;
            this.field = field;
            this.stored = stored;
        }
    }

    @BeforeEach
    void setUp() {
        dao = mock(MeasurementTypeDao.class);
        security = mock(SecurityInfoManager.class);
        LoggedInInfo login = mock(LoggedInInfo.class);
        registerMock(MeasurementTypeDao.class, dao);
        registerMock(SecurityInfoManager.class, security);
        request = new MockHttpServletRequest("POST", "/encounter/oscarMeasurements/AddMeasurementType");
        response = new MockHttpServletResponse();
        loginContext = mockStatic(LoggedInInfo.class);
        loginContext.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(login);
        catalog = mockStatic(MeasurementTypes.class);
        MeasurementTypes mockCatalog = mock(MeasurementTypes.class);
        catalog.when(MeasurementTypes::getInstance).thenReturn(mockCatalog);
        when(security.hasPrivilege(login, "_admin", "w", null)).thenReturn(true);

        action = newController(EctAddMeasurementTypeController.class);
        form.put("type", CODE);
        form.put("typeDesc", "Synthetic description");
        form.put("typeDisplayName", "Synthetic display name");
        form.put("measuringInstrc", "Synthetic instruction");
        form.put("validation", "1");
    }

    @AfterEach
    void tearDown() {
        catalog.close();
        loginContext.close();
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
        var texts = PageRequests.messages(Locale.forLanguageTag(language));
        assertThat(action.execute(request, Forms.of(EctAddMeasurementTypeForm.class, form), texts))
                .isEqualTo(EctAddMeasurementTypeController.SUCCESS);
        assertThat(request.getAttribute("messages")).isEqualTo(List.of(expected));
    }

    @ParameterizedTest
    @EnumSource(TextField.class)
    void shouldStoreTheWholeValue_whenATextFieldFillsItsColumn(TextField field) throws Exception {
        String value = permittedText(COLUMN_WIDTH);
        form.put(field.field, value);

        assertThat(action.execute(request, Forms.of(EctAddMeasurementTypeForm.class, form), messages)).isEqualTo(EctAddMeasurementTypeController.SUCCESS);

        assertThat(messages.errors()).isEmpty();
        assertThat(request.getAttribute("messages"))
                .isEqualTo(List.of("encounter.oscarMeasurements.AddMeasurementType.successful"));
        ArgumentCaptor<MeasurementType> saved = ArgumentCaptor.forClass(MeasurementType.class);
        verify(dao).persist(saved.capture());
        assertThat(field.stored.apply(saved.getValue())).isEqualTo(value).hasSize(COLUMN_WIDTH);
        assertThat(saved.getValue().getType()).isEqualTo(CODE);
    }

    @ParameterizedTest
    @EnumSource(TextField.class)
    void shouldReportTheFieldWithoutWriting_whenATextFieldExceedsItsColumn(TextField field) throws Exception {
        String value = permittedText(COLUMN_WIDTH + 1);
        form.put(field.field, value);

        assertThat(action.execute(request, Forms.of(EctAddMeasurementTypeForm.class, form), messages)).isEqualTo("failure");

        // Only the length error: every character is one the form accepts.
        assertThat(messages.errors()).isEqualTo(List.of(lengthError(field.label + value)));
        verifyNoWrite();
    }

    @Test
    void shouldReportEveryOverlongTextField_whenAllThreeExceedTheirColumns() throws Exception {
        String value = permittedText(COLUMN_WIDTH + 1);
        for (TextField field : TextField.values()) {
            form.put(field.field, value);
        }

        assertThat(action.execute(request, Forms.of(EctAddMeasurementTypeForm.class, form), messages)).isEqualTo("failure");

        assertThat(messages.errors()).isEqualTo(List.of(
                lengthError(TextField.DESCRIPTION.label + value),
                lengthError(TextField.DISPLAY_NAME.label + value),
                lengthError(TextField.MEASURING_INSTRUCTION.label + value)));
        verifyNoWrite();
    }

    @Test
    void shouldKeepTheSubmittedTextAsTyped_whenReportingAnOverlongField() throws Exception {
        String tail = permittedText(COLUMN_WIDTH - 2);
        form.put("typeDesc", "<b>" + tail);

        assertThat(action.execute(request, Forms.of(EctAddMeasurementTypeForm.class, form), messages)).isEqualTo("failure");

        // The form encodes each action error, so the submitted text must not arrive encoded already.
        assertThat(messages.errors()).isEqualTo(List.of(
                rendered("errors.invalid", new String[]{TextField.DESCRIPTION.label + "<b>" + tail}),
                lengthError(TextField.DESCRIPTION.label + "<b>" + tail)));
        verifyNoWrite();
    }

    @Test
    void shouldStillReportAnOverlongField_whenMeasuringInstructionIsOmitted() throws Exception {
        String value = permittedText(COLUMN_WIDTH + 1);
        form.put("measuringInstrc", null);
        form.put("typeDisplayName", value);

        assertThat(action.execute(request, Forms.of(EctAddMeasurementTypeForm.class, form), messages)).isEqualTo("failure");

        assertThat(messages.errors())
                .isEqualTo(List.of(lengthError(TextField.DISPLAY_NAME.label + value)));
        verifyNoWrite();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" \t "})
    void shouldReportRequiredFieldsWithoutWriting_whenDescriptionAndDisplayNameAreBlank(String value) throws Exception {
        form.put("typeDesc", value);
        form.put("typeDisplayName", value);

        assertThat(action.execute(request, Forms.of(EctAddMeasurementTypeForm.class, form), messages)).isEqualTo("failure");

        assertThat(messages.errors()).isEqualTo(List.of(
                rendered("errors.required", new String[]{"The type description"}),
                rendered("errors.required", new String[]{"The display name"})));
        verifyNoWrite();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" \t "})
    void shouldRejectBlankTypeWithoutQueryingOrWriting_whenTypeIsMissingOrWhitespace(String value) throws Exception {
        form.put("type", value);

        assertThat(action.execute(request, Forms.of(EctAddMeasurementTypeForm.class, form), messages)).isEqualTo("failure");

        assertThat(messages.errors()).isEqualTo(List.of(
                rendered("errors.invalid", new String[]{"Measurement type is required"})));
        verifyNoInteractions(dao);
    }

    @Test
    void shouldDetectDuplicateType_whenSubmittedCodeHasSurroundingWhitespace() throws Exception {
        when(dao.findByType(CODE)).thenReturn(List.of(new MeasurementType()));
        form.put("type", "  syNlEn  ");

        assertThat(action.execute(request, Forms.of(EctAddMeasurementTypeForm.class, form), messages)).isEqualTo("failure");

        assertThat(messages.errors())
                .isEqualTo(List.of("error.encounter.Measurements.duplicateTypeName"));
        verifyNoWrite();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" \t "})
    void shouldReportRequiredValidationWithoutWriting_whenValidationIsBlank(String value) throws Exception {
        form.put("validation", value);

        assertThat(action.execute(request, Forms.of(EctAddMeasurementTypeForm.class, form), messages)).isEqualTo("failure");

        assertThat(messages.errors()).isEqualTo(List.of(
                rendered("errors.required", new String[]{"The validation"})));
        verifyNoWrite();
    }

    @Test
    void shouldReportInvalidAndOverlongValidationWithoutWriting_whenValidationExceedsColumnWidth() throws Exception {
        String overlong = "1".repeat(100) + "<";
        form.put("validation", overlong);

        assertThat(action.execute(request, Forms.of(EctAddMeasurementTypeForm.class, form), messages)).isEqualTo("failure");

        String field = "The validation " + overlong;
        assertThat(messages.errors()).isEqualTo(List.of(
                rendered("errors.invalid", new String[]{field}),
                rendered("errors.maxlength", new String[]{field, "100"})));
        verifyNoWrite();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRefuseAnOverlongSubmission_whenNotPosted(String method) throws Exception {
        request.setMethod(method);
        form.put("typeDesc", permittedText(COLUMN_WIDTH + 1));

        DeclaredMethods.refuse(action, "execute", request, response);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(dao, security);
    }

    /** A rejection may only have looked the code up for duplicates: no persist, merge or remove. */
    private void verifyNoWrite() {
        verify(dao).findByType(CODE);
        verifyNoMoreInteractions(dao);
    }

    private static String permittedText(int length) {
        return PERMITTED.repeat(length / PERMITTED.length() + 1).substring(0, length);
    }

    private static String lengthError(String errorField) {
        return rendered("errors.maxlength", new String[]{errorField, String.valueOf(COLUMN_WIDTH)});
    }

    private static String rendered(String key, String[] args) {
        return key + ":" + String.join(",", args);
    }
}
