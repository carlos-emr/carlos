/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.List;
import java.util.Locale;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.MeasurementTypes;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
@Isolated
class EctAddMeasurementTypeControllerUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldUseLocaleIndependentCode_forLookupAndStorage(boolean duplicate) throws Exception {
        var dao = mock(MeasurementTypeDao.class);
        var security = mock(SecurityInfoManager.class);
        registerMock(MeasurementTypeDao.class, dao);
        registerMock(SecurityInfoManager.class, security);
        var request = new MockHttpServletRequest("POST", "/AddMeasurementType");
        var login = mock(LoggedInInfo.class);
        when(security.hasPrivilege(login, "_admin", "w", null)).thenReturn(true);
        when(dao.findByType("ID")).thenReturn(duplicate ? List.of(new MeasurementType()) : List.of());
        Locale previous = Locale.getDefault();
        try (var sessions = mockStatic(LoggedInInfo.class);
             var types = mockStatic(MeasurementTypes.class)) {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(login);
            MeasurementTypes measurementTypes = mock(MeasurementTypes.class);
            types.when(MeasurementTypes::getInstance).thenReturn(measurementTypes);
            var action = newController(EctAddMeasurementTypeController.class);
            EctAddMeasurementTypeForm form = new EctAddMeasurementTypeForm();
            form.setType("id");
            form.setTypeDesc("Test");
            form.setTypeDisplayName("Test");
            form.setMeasuringInstrc("Test");
            form.setValidation("1");
            if (duplicate) {
                assertThat(action.execute(request, new MockHttpServletResponse(), form, PageRequests.messages())).isEqualTo("failure");
                verify(dao, never()).persist(any());
            } else {
                assertThat(action.execute(request, new MockHttpServletResponse(), form, PageRequests.messages())).isEqualTo(EctAddMeasurementTypeController.SUCCESS);
                assertThat(request.getAttribute("messages"))
                        .isEqualTo(List.of("Measurement type has been added successfully!"));
                verify(dao).persist(argThat(row -> row instanceof MeasurementType type && "ID".equals(type.getType())));
            }
            verify(dao).findByType("ID");
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    void shouldRejectMeasurementType_whenCodeAndFieldsAreInvalid() throws Exception {
        var dao = mock(MeasurementTypeDao.class);
        var security = mock(SecurityInfoManager.class);
        registerMock(MeasurementTypeDao.class, dao);
        registerMock(SecurityInfoManager.class, security);
        var request = new MockHttpServletRequest("POST", "/AddMeasurementType");
        var login = mock(LoggedInInfo.class);
        when(security.hasPrivilege(login, "_admin", "w", null)).thenReturn(true);
        String codeAtLimit = "a".repeat(50);
        String code = codeAtLimit + "<";
        String codeField = "The type " + code;

        try (var sessions = mockStatic(LoggedInInfo.class)) {
            sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(login);
            var action = newController(EctAddMeasurementTypeController.class);
            EctAddMeasurementTypeForm form = new EctAddMeasurementTypeForm();
            PageMessages messages = PageRequests.messageKeys();
            form.setType(code);
            form.setTypeDesc("Description!");
            form.setTypeDisplayName("Display name!");
            form.setMeasuringInstrc("Instruction!");
            form.setValidation("1");

            assertThat(action.execute(request, new MockHttpServletResponse(), form, messages)).isEqualTo("failure");

            assertThat(messages.errors()).contains(
                    "errors.invalid:" + codeField,
                    "errors.invalid:The type description Description!",
                    "errors.invalid:The display name Display name!",
                    "errors.invalid:The measuring instruction Instruction!",
                    "errors.maxlength:" + codeField + ",50");
            verify(dao, never()).persist(any());
        }
    }
}
