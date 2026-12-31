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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.form.FormFields;
import io.github.carlos_emr.carlos.app.mvc.form.FormShape;
import io.github.carlos_emr.carlos.commn.model.Security;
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
import io.github.carlos_emr.carlos.mobile.MobileBrowser;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.time.Instant;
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
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * Every value a form posts arrives at the handler that takes it, as a single value or in its form, and no request
 * reaches the controller with its collaborators. Checked for all Track 2 SMART-on-FHIR,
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
        Map<String, Class<?>> values = FormFields.of(actionClass);
        assertThat(values).isNotEmpty();
        assertThat(FormShape.of(actionClass).names()).isEmpty();
        Map<String, Object> expected = new TreeMap<>();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/");
        values.forEach((name, type) -> {
            Object example = EXAMPLES.get(type);
            assertThat(example).as(name).isNotNull();
            expected.put(name, example);
            request.setParameter(name, String.valueOf(example));
        });

        assertThat(handlers(actionClass)).isNotEmpty().allSatisfy(handler ->
                assertThat(received(handler, request)).as(handler.getName()).isEqualTo(expected));
    }

    private static List<Method> handlers(Class<?> controller) {
        return Arrays.stream(controller.getMethods())
                .filter(method -> AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class)).toList();
    }

    private static Map<String, Object> received(Method handler, MockHttpServletRequest request) throws Exception {
        Map<String, Object> received = new TreeMap<>();
        for (int i = 0; i < handler.getParameterCount(); i++) {
            Parameter taken = handler.getParameters()[i];
            if (taken.isAnnotationPresent(RequestParam.class)) {
                received.put(taken.getName(), PageRequests.value(request, handler, i));
            } else if (taken.isAnnotationPresent(ModelAttribute.class)) {
                received.putAll(contents(FormFields.read(taken.getType(), request, Locale.CANADA)));
            }
        }
        return received;
    }

    /** The fields of a form that hold something. */
    private static Map<String, Object> contents(Object form) throws IllegalAccessException {
        Map<String, Object> set = new TreeMap<>();
        for (Field field : form.getClass().getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers())) {
                field.setAccessible(true);
                Object value = field.get(form);
                if (!Objects.equals(value, Array.get(Array.newInstance(field.getType(), 1), 0))) {
                    set.put(field.getName(), value);
                }
            }
        }
        return set;
    }

    @Test
    void shouldFindTheFormValues_ofAllTrack2Actions() {
        assertThat(TRACK2_ACTIONS.stream().flatMap(action -> FormFields.of(action).values().stream())
                .filter(EXAMPLES::containsKey)).hasSizeGreaterThanOrEqualTo(32);
    }

    /** Without the refusal the launch would run for patient 0, or for the patient of an earlier value. */
    @Test
    void shouldReturnBadRequest_whenTheLaunchNamesNoPatientNumber() throws Exception {
        SecurityInfoManager security = authorizeEndpoint("r", "_demographic");
        SmartEhrLaunchService launches = createAndRegisterMock(SmartEhrLaunchService.class);
        try (PageServletFixture pages = PageServletFixture.with(security, CreateSmartLaunchController.class,
                () -> new CreateSmartLaunchController(security, providerOf(launches)))) {
            MockHttpServletRequest request = pages.signedIn("POST", "/smart/launch");
            request.setSecure(true);
            LoggedInInfo staff = LoggedInInfo.getLoggedInInfoFromSession(request);
            Security login = new Security();
            login.setSecurityNo(42);
            staff.setLoggedInSecurity(login);
            staff.setSession(request.getSession());
            MobileBrowser.recordMfa(staff.getSession(), login.getId());
            request.setParameter("demographicNo", "abc");

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getForwardedUrl()).isNull();
            verifyNoInteractions(launches);

            // The right is asked before the form is read, so also for the request that was refused.
            when(launches.createEhrLaunch(staff, 7, null, null, null, null, null))
                    .thenReturn(new SmartEhrLaunchService.IssuedLaunch("FAKE", Instant.MAX, "https://fake.invalid/fhir"));
            MockHttpServletRequest valid = pages.request("POST", "/smart/launch");
            valid.setSecure(true);
            valid.setSession(staff.getSession());
            valid.setParameter("demographicNo", "7");
            assertThat(pages.send(valid).getStatus()).isEqualTo(200);
            verify(security, times(2)).hasPrivilege(any(), eq("_demographic"), eq("r"), (String) isNull());
            verify(security).hasPrivilege(staff, "_demographic", "r", "7");
        }
    }
}
