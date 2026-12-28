/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicPharmacyDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxReprintWorkspace;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The printed drug profile, rendered for a FAKE patient. */
@Tag("integration")
@Tag("prescript")
class PrintDrugProfileJspIntegrationTest {
    private static final String PROFILE = "/WEB-INF/jsp/rx/PrintDrugProfile2.jsp";
    /** Opens Rx for the patient in the page's own class loader, as the search page does, and shows the profile. */
    private static final String OPEN_RX = "/WEB-INF/jsp/rx/openRxAndPrint.jsp";
    private static final int PATIENT = 41;

    @TempDir
    Path directory;

    /** The chart stores the code of its province list; an address on paper has the symbol of Canada Post. */
    @ParameterizedTest(name = "{0} is printed as {1}")
    @CsvSource({"CA-BC, BC", "ON, ON", "US-WA, US-WA"})
    void shouldPrintTheProvinceSymbol_inThePatientAddress(String stored, String printed) throws Exception {
        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setFirstName("FAKE-First");
        patient.setLastName("FAKE-Last");
        patient.setCity("Victoria");
        patient.setProvince(stored);
        patient.setPostal("V8V 1A1");

        assertThat(profileOf(patient).body().text()).contains("Victoria, " + printed + " V8V 1A1");
    }

    private Document profileOf(Demographic patient) throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        DemographicManager demographics = mock(DemographicManager.class);
        when(demographics.getDemographic(any(), any(Integer.class))).thenReturn(patient);
        when(demographics.getDemographic(any(), anyString())).thenReturn(patient);

        try (JspRenderServer server = JspRenderServer.builder(directory)
                .jsp(PROFILE)
                .file(OPEN_RX.substring(1), """
                        <%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean" %>
                        <%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver" %>
                        <%
                            RxSessionBean bean = new RxSessionBean();
                            bean.setDemographicNo(41);
                            bean.setProviderNo("990001");
                            RxSessionBeanResolver.register(session, bean);
                        %><jsp:include page="PrintDrugProfile2.jsp"/>""")
                .isolateClass(RxPatientData.class)
                .isolateClass(RxSessionBean.class)
                .isolateClass(RxSessionBeanResolver.class)
                .isolateClass(RxReprintWorkspace.class)
                .isolateClass(RxRequestedPatientAccess.class)
                .grantRole("doctor", "r", security)
                .bean(DemographicManager.class, demographics)
                .bean(DrugDao.class, mock(DrugDao.class))
                .bean(AllergyDao.class, mock(AllergyDao.class))
                .bean(PartialDateDao.class, mock(PartialDateDao.class))
                .bean(PharmacyInfoDao.class, mock(PharmacyInfoDao.class))
                .bean(DemographicPharmacyDao.class, mock(DemographicPharmacyDao.class))
                .start()) {
            return server.request(OPEN_RX).parameter("demographicNo", String.valueOf(PATIENT)).render(request -> {
                Provider provider = new Provider();
                provider.setProviderNo("990001");
                LoggedInInfo user = new LoggedInInfo();
                user.setLoggedInProvider(provider);
                LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
                request.getSession().setAttribute("userrole", "doctor");
                request.getSession().setAttribute("user", "990001");
            }).assertOk().document();
        }
    }
}
