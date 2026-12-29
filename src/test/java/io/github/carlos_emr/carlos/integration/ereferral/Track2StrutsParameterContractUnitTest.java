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

import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EConsult2Action;
import io.github.carlos_emr.carlos.integration.ereferral.web.ConvertEConsultToReferral2Action;
import io.github.carlos_emr.carlos.integration.ereferral.web.EReferralPdfDownload2Action;
import io.github.carlos_emr.carlos.integration.ereferral.web.PrintEReferralPacket2Action;
import io.github.carlos_emr.carlos.integration.ereferral.web.ReconcileEReferralCorrection2Action;
import io.github.carlos_emr.carlos.integration.ereferral.web.RequeueEReferralMessage2Action;
import io.github.carlos_emr.carlos.integration.ereferral.web.RevokeEReferralRequest2Action;
import io.github.carlos_emr.carlos.integration.ereferral.web.SaveEReferralSettings2Action;
import io.github.carlos_emr.carlos.integration.ereferral.web.SendEReferralMessage2Action;
import io.github.carlos_emr.carlos.integration.ereferral.web.ViewEReferralDetail2Action;
import io.github.carlos_emr.carlos.integration.ereferral.web.ViewEReferralWorkqueue2Action;
import io.github.carlos_emr.carlos.integration.smart.web.RevokeSmartGrants2Action;
import io.github.carlos_emr.carlos.integration.smart.web.RotateSmartSigningKey2Action;
import io.github.carlos_emr.carlos.integration.smart.web.CreateSmartLaunch2Action;
import io.github.carlos_emr.carlos.integration.smart.web.SaveSmartConfig2Action;
import io.github.carlos_emr.carlos.integration.smart.web.SaveSmartClient2Action;
import java.io.IOException;
import io.github.carlos_emr.carlos.integration.smart.web.SetSmartClientEnabled2Action;
import io.github.carlos_emr.carlos.integration.smart.web.WithdrawSmartSigningKey2Action;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import org.jsoup.Jsoup;
import org.jsoup.parser.Parser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Verifies Struts 7 {@link StrutsParameter} opt-in annotations on every request-bound setter
 * across all Track 2 SMART-on-FHIR, Contextual Launch, and Ontario eReferral/eConsult actions.
 *
 * @since 2026-12-21
 */
@Tag("unit")
class Track2StrutsParameterContractUnitTest {

    private static final List<Class<?>> TRACK2_ACTIONS = List.of(
            SaveEReferralSettings2Action.class,
            RevokeSmartGrants2Action.class,
            CreateSmartLaunch2Action.class,
            SaveSmartConfig2Action.class,
            SaveSmartClient2Action.class,
            RotateSmartSigningKey2Action.class,
            WithdrawSmartSigningKey2Action.class,
            SetSmartClientEnabled2Action.class,
            ViewEReferralWorkqueue2Action.class,
            ViewEReferralDetail2Action.class,
            PrintEReferralPacket2Action.class,
            EReferralPdfDownload2Action.class,
            SendEReferralMessage2Action.class,
            RevokeEReferralRequest2Action.class,
            ReconcileEReferralCorrection2Action.class,
            ConvertEConsultToReferral2Action.class,
            RequeueEReferralMessage2Action.class,
            EConsult2Action.class);

    private static final Set<Class<?>> REQUEST_PARAM_TYPES = Set.of(
            String.class,
            boolean.class,
            Boolean.class,
            int.class,
            Integer.class,
            long.class,
            Long.class);

    @Test
    void shouldReturnBadRequest_whenStrutsCannotConvertLaunchDemographicNo() throws IOException {
        Path config = Path.of("src/main/webapp/WEB-INF/classes/struts-integration.xml");
        var routes = Jsoup.parse(Files.readString(config), "", Parser.xmlParser());
        var launch = routes.expectFirst("package[name=integration] > action[name='smart/launch']");
        assertThat(launch.attr("class")).isEqualTo(CreateSmartLaunch2Action.class.getName());
        var input = launch.expectFirst("result[name=input]");
        assertThat(input.attr("type")).isEqualTo("httpheader");
        assertThat(input.expectFirst("param[name=error]").text()).isEqualTo("400");
    }

    @Test
    void shouldAnnotateEveryRequestParameterSetterWithStrutsParameter_acrossAllTrack2Actions() {
        int annotatedSetters = 0;
        for (Class<?> actionClass : TRACK2_ACTIONS) {
            int actionAnnotatedCount = 0;
            for (Method m : actionClass.getDeclaredMethods()) {
                if (!Modifier.isPublic(m.getModifiers())
                        || !m.getName().startsWith("set")
                        || m.getParameterCount() != 1) {
                    continue;
                }
                Class<?> paramType = m.getParameterTypes()[0];
                if (REQUEST_PARAM_TYPES.contains(paramType)) {
                    assertThat(m.isAnnotationPresent(StrutsParameter.class))
                            .as("%s.%s(%s) must carry @StrutsParameter for Struts 7 parameter binding",
                                    actionClass.getSimpleName(), m.getName(), paramType.getSimpleName())
                            .isTrue();
                    annotatedSetters++;
                    actionAnnotatedCount++;
                }
            }
            assertThat(actionAnnotatedCount)
                    .as("%s should expose at least one @StrutsParameter request setter", actionClass.getSimpleName())
                    .isGreaterThanOrEqualTo(1);
        }
        assertThat(annotatedSetters).isGreaterThanOrEqualTo(32);
    }
}
