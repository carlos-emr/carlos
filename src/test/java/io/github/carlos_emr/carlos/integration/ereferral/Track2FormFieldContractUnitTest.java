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
package io.github.carlos_emr.carlos.integration.ereferral;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.form.FormBinder;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EConsultController;
import io.github.carlos_emr.carlos.integration.ereferral.web.ConvertEConsultToReferralController;
import io.github.carlos_emr.carlos.integration.ereferral.web.EReferralPdfDownloadController;
import io.github.carlos_emr.carlos.integration.ereferral.web.PrintEReferralPacketController;
import io.github.carlos_emr.carlos.integration.ereferral.web.ReconcileEReferralCorrectionController;
import io.github.carlos_emr.carlos.integration.ereferral.web.RequeueEReferralMessageController;
import io.github.carlos_emr.carlos.integration.ereferral.web.RevokeEReferralRequestController;
import io.github.carlos_emr.carlos.integration.ereferral.web.SaveEReferralSettingsController;
import io.github.carlos_emr.carlos.integration.ereferral.web.SendEReferralMessageController;
import io.github.carlos_emr.carlos.integration.ereferral.web.ViewEReferralDetailController;
import io.github.carlos_emr.carlos.integration.ereferral.web.ViewEReferralWorkqueueController;
import io.github.carlos_emr.carlos.integration.smart.service.SmartEhrLaunchService;
import io.github.carlos_emr.carlos.integration.smart.web.RevokeSmartGrantsController;
import io.github.carlos_emr.carlos.integration.smart.web.RotateSmartSigningKeyController;
import io.github.carlos_emr.carlos.integration.smart.web.CreateSmartLaunchController;
import io.github.carlos_emr.carlos.integration.smart.web.SaveSmartConfigController;
import io.github.carlos_emr.carlos.integration.smart.web.SaveSmartClientController;
import io.github.carlos_emr.carlos.integration.smart.web.SetSmartClientEnabledController;
import io.github.carlos_emr.carlos.integration.smart.web.WithdrawSmartSigningKeyController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.beans.Introspector;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * Every value of a form is marked on its controller as a {@link FormField}: a value without the mark would be
 * ignored, and a mark on a collaborator would let a request replace it. Checked for all Track 2 SMART-on-FHIR,
 * Contextual Launch, and Ontario eReferral/eConsult actions.
 *
 * @since 2026-12-21
 */
@Tag("unit")
class Track2FormFieldContractUnitTest extends CarlosUnitTestBase {

    private static final List<Class<?>> TRACK2_ACTIONS = List.of(
            SaveEReferralSettingsController.class,
            RevokeSmartGrantsController.class,
            CreateSmartLaunchController.class,
            SaveSmartConfigController.class,
            SaveSmartClientController.class,
            RotateSmartSigningKeyController.class,
            WithdrawSmartSigningKeyController.class,
            SetSmartClientEnabledController.class,
            ViewEReferralWorkqueueController.class,
            ViewEReferralDetailController.class,
            PrintEReferralPacketController.class,
            EReferralPdfDownloadController.class,
            SendEReferralMessageController.class,
            RevokeEReferralRequestController.class,
            ReconcileEReferralCorrectionController.class,
            ConvertEConsultToReferralController.class,
            RequeueEReferralMessageController.class,
            EConsultController.class);

    /** What a posted value is read as, with an example. */
    private static final Map<Class<?>, Object> EXAMPLES = Map.of(
            String.class, "FAKE value",
            boolean.class, true,
            Boolean.class, true,
            int.class, 73,
            Integer.class, 73,
            long.class, 73L,
            Long.class, 73L);

    @ParameterizedTest
    @FieldSource("TRACK2_ACTIONS")
    void shouldTakeEveryValueOfTheForm_andNothingElse(Class<?> actionClass) throws Exception {
        Map<String, Object> expected = new TreeMap<>();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/");
        for (Method setter : setters(actionClass)) {
            String property = Introspector.decapitalize(setter.getName().substring("set".length()));
            Object example = EXAMPLES.get(setter.getParameterTypes()[0]);
            if (example != null) {
                expected.put(property, example);
            }
            // A collaborator can be set by a test; a request that names it must change nothing.
            request.setParameter(property, String.valueOf(example == null ? "FAKE" : example));
        }
        assertThat(expected).isNotEmpty();
        Object action = mock(actionClass, CALLS_REAL_METHODS);

        assertThat(FormBinder.bind(action, request, Locale.CANADA)).isEmpty();

        Map<String, Object> set = new TreeMap<>();
        for (Field field : actionClass.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers())) {
                field.setAccessible(true);
                Object value = field.get(action);
                if (!Objects.equals(value, defaultValue(field.getType()))) {
                    set.put(field.getName(), value);
                }
            }
        }
        assertThat(set).isEqualTo(expected);
    }

    private static Object defaultValue(Class<?> type) {
        return Array.get(Array.newInstance(type, 1), 0);
    }

    private static List<Method> setters(Class<?> actionClass) {
        return Arrays.stream(actionClass.getDeclaredMethods()).filter(method -> Modifier.isPublic(method.getModifiers())
                && method.getName().startsWith("set") && method.getParameterCount() == 1).toList();
    }

    @Test
    void shouldFindTheFormValues_ofAllTrack2Actions() {
        assertThat(TRACK2_ACTIONS.stream().flatMap(action -> setters(action).stream())
                .filter(setter -> EXAMPLES.containsKey(setter.getParameterTypes()[0]))).hasSizeGreaterThanOrEqualTo(32);
    }

    /** Without the refusal the launch would run for patient 0, or for the patient of an earlier value. */
    @Test
    void shouldReturnBadRequest_whenTheLaunchNamesNoPatientNumber() throws Exception {
        SecurityInfoManager security = authorizeEndpoint("r", "_demographic");
        SmartEhrLaunchService launches = createAndRegisterMock(SmartEhrLaunchService.class);
        try (PageServletFixture pages = PageServletFixture.with(CreateSmartLaunchController.class,
                () -> new CreateSmartLaunchController(security, providerOf(launches)))) {
            MockHttpServletRequest request = pages.signedIn("POST", "/smart/launch");
            request.setParameter("demographicNo", "abc");

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getForwardedUrl()).isNull();
            verifyNoInteractions(security, launches);

            // The same request with a number reaches the launch, which asks for the right first.
            request.setParameter("demographicNo", "7");
            pages.send(request);
            verify(security).hasPrivilege(any(), eq("_demographic"), eq("r"), (String) isNull());
        }
    }
}
