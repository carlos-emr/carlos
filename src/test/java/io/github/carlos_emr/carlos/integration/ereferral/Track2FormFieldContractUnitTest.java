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

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.form.FormFields;
import io.github.carlos_emr.carlos.app.mvc.form.FormShape;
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
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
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
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;


/**
 * Every value a form posts arrives at the handler that takes it, as a single value or in its form, and no request
 * reaches the controller with its collaborators. Checked for the Ontario eReferral and
 * eConsult pages.
 *
 * @since 2026-12-21
 */
@Tag("unit")
class Track2FormFieldContractUnitTest extends CarlosUnitTestBase {

    private static final List<Class<?>> TRACK2_ACTIONS = List.of(
            SaveEReferralSettingsController.class,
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

        Map<String, Object> received = new TreeMap<>();
        Method handler = PageRequests.handler(actionClass, "execute");
        for (int i = 0; i < handler.getParameterCount(); i++) {
            Parameter taken = handler.getParameters()[i];
            if (taken.isAnnotationPresent(RequestParam.class)) {
                received.put(taken.getName(), PageRequests.value(request, handler, i));
            } else if (taken.isAnnotationPresent(ModelAttribute.class)) {
                received.putAll(contents(FormFields.read(taken.getType(), request, Locale.CANADA)));
            }
        }

        assertThat(received).isEqualTo(expected);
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
                .filter(EXAMPLES::containsKey)).hasSizeGreaterThanOrEqualTo(25);
    }
}
