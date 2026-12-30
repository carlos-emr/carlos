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
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;

import org.apache.struts2.ActionContext;
import org.apache.struts2.ActionProxy;
import org.apache.struts2.ActionProxyFactory;
import org.apache.struts2.dispatcher.Dispatcher;
import org.apache.struts2.dispatcher.HttpParameters;
import org.apache.struts2.inject.Container;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.web.context.WebApplicationContext;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Drives {@link RxWriteScript2Action} through the real Struts interceptor stack with the request
 * shape the Rx staging page sends. The unit and integration tests call the action's methods
 * directly and so never bind parameters; the packaged install showed why that matters.
 *
 * <p>SearchDrug3's Save posts the drug form, which carries a hidden {@code demographicNo}, and
 * {@code rx-patient-context.js} used to add {@code demographicNo} to the URL as well. The action
 * then received two values. Struts bound them into the action's {@code int demographicNo}, failed
 * the conversion, and the workflow interceptor answered with the undefined {@code input} result
 * (HTTP 404), so every prescription save was refused. The patient is resolved from the request by
 * {@link RxSessionBeanResolver}, which accepts repeated equal values, so the action must not bind
 * {@code demographicNo} itself. The same holds for {@link RxChoosePatient2Action} and
 * {@link RxSearchDrug2Action}, whose String property turned the repeat into "1001, 1001".</p>
 *
 * @since 2026-09-24
 */
@DisplayName("Rx actions Struts binding of a repeated demographicNo")
@Tag("integration")
@Tag("prescript")
class RxWriteScript2ActionStrutsBindingIntegrationTest extends CarlosWebTestBase {

    @org.junit.jupiter.api.BeforeEach
    void grantPatientAccess() {
        // Opening Rx also authorises the named patient (#3908); the base class grants only the
        // global checks.
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
    }

    @Test
    void shouldRefuseRetiredEditorPost_withoutSavingOrChangingTheMainDraft() throws Exception {
        replaceSpringUtilsBean(RxSubmissionReceiptService.class, mock(RxSubmissionReceiptService.class));
        RxSessionBean bean = RxSessionBeanResolver.activate(mockRequest, 1001, "999998");
        var selected = new RxPrescriptionData.Prescription(0, "999998", 1001);
        selected.setRandomId(1);
        selected.setBrandName("SYNTHETIC PRODUCT");
        var other = new RxPrescriptionData.Prescription(0, "999998", 1001);
        other.setRandomId(2);
        other.setBrandName("OTHER PRODUCT");
        other.setSpecial("Take one capsule daily");
        bean.getStashList().add(selected);
        bean.getStashList().add(other);

        BindingResult result = bindThroughStruts(Map.of(
                "action", new String[]{"updateAndPrint"},
                "demographicNo", new String[]{"1001"},
                "randomId", new String[]{"1"},
                "draftRevision", new String[]{selected.getDraftRevision()},
                "draftRevision_1", new String[]{selected.getDraftRevision()},
                "draftRevision_2", new String[]{other.getDraftRevision()},
                "special", new String[]{"Changed directions"}));

        assertThat(result.failure()).isNull();
        assertThat(((RxWriteScript2Action) result.action()).getAction()).isEmpty();
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        assertThat(mockResponse.getContentAsString()).contains("NOT saved", "/rx/choosePatient?demographicNo=1001");
        assertThat(bean.getStashList()).containsExactly(selected, other);
        assertThat(selected.getSpecial()).isNotEqualTo("Changed directions");
        assertThat(other.getSpecial()).isEqualTo("Take one capsule daily");
    }

    @Test
    @DisplayName("should reach the action when demographicNo arrives in both the URL and the form body")
    void shouldReachAction_whenDemographicNoIsRepeated() throws Exception {
        // parameterValue names no operation, so execute() returns before any Rx work: the test is
        // only about whether the interceptor stack lets the request through.
        BindingResult result = bindThroughStruts(Map.of(
                "parameterValue", new String[]{"noSuchOperation"},
                "demographicNo", new String[]{"1001", "1001"}));

        assertThat(result.failure()).isNull();
        assertThat(result.action().hasFieldErrors()).isFalse();
        assertThat(result.action().hasActionErrors()).isFalse();
        assertThat(result.code()).isNull();
    }

    @Test
    @DisplayName("should reach the action when demographicNo arrives once")
    void shouldReachAction_whenDemographicNoIsSingle() throws Exception {
        BindingResult result = bindThroughStruts(Map.of(
                "parameterValue", new String[]{"noSuchOperation"},
                "demographicNo", new String[]{"1001"}));

        assertThat(result.failure()).isNull();
        assertThat(result.action().hasFieldErrors()).isFalse();
        assertThat(result.code()).isNull();
    }

    private void installCharts(Demographic... charts) {
        DemographicManager manager = mock(DemographicManager.class);
        for (Demographic chart : charts) {
            when(manager.getDemographic(mockLoggedInInfo, chart.getDemographicNo())).thenReturn(chart);
        }
        replaceSpringUtilsBean(DemographicManager.class, manager);
        mockSession.setAttribute("user", "999998");
    }

    private static Demographic syntheticChart() {
        Demographic chart = new Demographic();
        chart.setDemographicNo(1001);
        return chart;
    }

    @Test
    void shouldOfferPatientSearch_whenNoChartsExist() throws Exception {
        installCharts();
        BindingResult result = bindThroughStruts("rx-choosepatient-binding-test", Map.of(
                "demographicNo", new String[]{"1"}));

        assertThat(result.failure()).isNull();
        assertThat(result.code()).isEqualTo("patientUnavailable");
        assertThat(RxSessionBeanResolver.find(mockSession, 1)).isNull();
        assertThat(mockSession.getAttribute("profileViewSpec")).isNull();
    }

    @Test
    void shouldLeaveOpenChartAlone_whenRequestedChartIsAbsent() throws Exception {
        installCharts(syntheticChart());
        RxSessionBean existing = RxSessionBeanResolver.activate(mockRequest, 1001, "999998");
        BindingResult result = bindThroughStruts("rx-choosepatient-binding-test", Map.of(
                "demographicNo", new String[]{"1002"}));

        assertThat(result.failure()).isNull();
        assertThat(result.code()).isEqualTo("patientUnavailable");
        assertThat(RxSessionBeanResolver.find(mockSession, 1002)).isNull();
        assertThat(RxSessionBeanResolver.find(mockSession, 1001)).isSameAs(existing);
    }

    @Test
    @DisplayName("should open Rx for the patient when choosePatient receives demographicNo twice")
    void shouldOpenRxForPatient_whenChoosePatientReceivesRepeatedDemographicNo() throws Exception {
        installCharts(syntheticChart());
        BindingResult result = bindThroughStruts("rx-choosepatient-binding-test", Map.of(
                "demographicNo", new String[]{"1001", "1001"}));

        assertThat(result.failure()).isNull();
        assertThat(result.action().hasFieldErrors()).isFalse();
        assertThat(result.code()).isEqualTo("success");
        assertThat(((RxChoosePatient2Action) result.action()).getDemographicNo()).isEqualTo("1001");
        assertThat(RxSessionBeanResolver.find(mockRequest.getSession(false), 1001)).isNotNull();
    }

    @Test
    @DisplayName("should refuse to open Rx when choosePatient receives two different patients")
    void shouldNotOpenRx_whenChoosePatientReceivesConflictingDemographicNo() throws Exception {
        mockSession.setAttribute("user", "999998");
        BindingResult result = bindThroughStruts("rx-choosepatient-binding-test", Map.of(
                "demographicNo", new String[]{"1001", "1002"}));

        assertThat(result.failure()).isNull();
        assertThat(result.code()).isEqualTo(org.apache.struts2.ActionSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(RxSessionBeanResolver.find(mockRequest.getSession(false), 1001)).isNull();
        assertThat(RxSessionBeanResolver.find(mockRequest.getSession(false), 1002)).isNull();
    }

    @Test
    void shouldKeepThePatientAndSkipDrugLookup_whenReturningFromFavorites() throws Exception {
        try (var data = org.mockito.Mockito.mockConstruction(
                io.github.carlos_emr.carlos.prescript.data.RxDrugData.class)) {
            BindingResult result = bindThroughStruts("rx-searchdrug-binding-test", Map.of(
                    "demographicNo", new String[]{"1001"}));

            assertThat(result.failure()).isNull();
            assertThat(result.code()).isEqualTo(org.apache.struts2.ActionSupport.SUCCESS);
            assertThat(mockRequest.getAttribute("demoNo")).isEqualTo("1001");
            data.constructed().forEach(drugData -> org.mockito.Mockito.verifyNoInteractions(drugData));
        }
    }

    @Test
    @DisplayName("should pass one patient number on when searchDrug receives demographicNo twice")
    void shouldExposeSinglePatient_whenSearchDrugReceivesRepeatedDemographicNo() throws Exception {
        try (var drugData = org.mockito.Mockito.mockConstruction(
                io.github.carlos_emr.carlos.prescript.data.RxDrugData.class)) {
            BindingResult result = bindThroughStruts("rx-searchdrug-binding-test", Map.of(
                    "searchString", new String[]{"zz"},
                    "demographicNo", new String[]{"1001", "1001"}));

            assertThat(result.failure()).isNull();
            assertThat(result.action().hasFieldErrors()).isFalse();
            assertThat(mockRequest.getAttribute("demoNo")).isEqualTo("1001");
            assertThat(drugData.constructed()).hasSize(1);
            org.mockito.Mockito.verify(drugData.constructed().getFirst()).listDrug("zz");
        }
    }

    private record BindingResult(org.apache.struts2.ActionSupport action, String code, Exception failure) {
    }

    private BindingResult bindThroughStruts(Map<String, String[]> parameters) throws Exception {
        return bindThroughStruts("rx-writescript-binding-test", parameters);
    }

    private BindingResult bindThroughStruts(String actionName, Map<String, String[]> parameters) throws Exception {
        // Collaborators the action resolves in its constructor; none is used by this request.
        replaceSpringUtilsBean(RxManager.class, mock(RxManager.class));
        parameters.forEach((name, values) -> {
            requestParameters.put(name, values);
            mockRequest.setParameter(name, values);
        });
        mockRequest.setMethod("POST");
        mockRequest.getServletContext().setAttribute(
                WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, applicationContext);
        // RxChoosePatient2Action looks the context up through the session's servlet context.
        mockRequest.getSession().getServletContext().setAttribute(
                WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, applicationContext);
        Dispatcher dispatcher = new Dispatcher(mockRequest.getServletContext(), Map.of(
                "config", "struts-default.xml,struts-plugin.xml,struts-rx-writescript-binding-test.xml"));
        dispatcher.init();
        try {
            Container container = dispatcher.getContainer();
            ActionContext bindingContext = ActionContext.of(
                            new HashMap<>(ActionContext.getContext().getContextMap()))
                    .withContainer(container)
                    .withServletContext(mockRequest.getServletContext())
                    .withServletRequest(mockRequest)
                    .withServletResponse(mockResponse)
                    .withSession(new HashMap<>())
                    .withParameters(HttpParameters.create(requestParameters).build());
            bindingContext.bind();
            ActionProxy proxy = container.getInstance(ActionProxyFactory.class).createActionProxy(
                    "/", actionName, null,
                    bindingContext.getContextMap(), false, true);
            String code = null;
            Exception failure = null;
            try {
                code = proxy.execute();
            } catch (Exception e) {
                // An "input" result has no mapping, so a conversion error surfaces here.
                failure = e;
            }
            return new BindingResult((org.apache.struts2.ActionSupport) proxy.getAction(), code, failure);
        } finally {
            dispatcher.cleanup();
            Dispatcher.clearInstance();
            setUpActionContext();
        }
    }
}
