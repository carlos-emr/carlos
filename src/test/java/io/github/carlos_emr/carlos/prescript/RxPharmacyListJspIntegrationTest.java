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
package io.github.carlos_emr.carlos.prescript;

import java.nio.file.Path;
import java.util.List;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxPharmacyViewModelAssembler;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("The list of the pharmacies, rendered")
@Tag("integration")
@Tag("prescript")
class RxPharmacyListJspIntegrationTest {

    private static final int PATIENT = 41;
    private static final String PROVIDER = "990001";
    /** What a browser would run if the page wrote it as it is stored. */
    private static final String SCRIPT = "<img src=x onerror=alert(1)>";

    @TempDir
    Path directory;

    @ParameterizedTest
    @ValueSource(strings = {"/WEB-INF/jsp/rx/SelectPharmacy2.jsp", "/WEB-INF/jsp/carlosrx/SelectPharmacy2.jsp"})
    void shouldShowEachPharmacyAsText_withItsNumber(String list) throws Exception {
        PharmacyInfo pharmacy = new PharmacyInfo();
        pharmacy.setId(3);
        pharmacy.setName("FAKE Pharmacy " + SCRIPT);
        pharmacy.setAddress("3 FAKE St " + SCRIPT);
        pharmacy.setCity("FAKE City " + SCRIPT);
        pharmacy.setPostalCode("A1A1A1 " + SCRIPT);
        PharmacyInfo nameless = new PharmacyInfo();
        nameless.setId(4);

        Document page = render(list, List.of(pharmacy, nameless));

        assertThat(page.select("#pharmacyList .pharmacyItem").eachAttr("pharmId")).containsExactly("3");
        assertThat(page.select("[onerror]")).isEmpty();
        assertThat(page.select("#pharmacyList .pharmacyItem").text()).contains("FAKE Pharmacy " + SCRIPT,
                "3 FAKE St " + SCRIPT, "FAKE City " + SCRIPT, "A1A1A1 " + SCRIPT);
        assertThat(page.select("#pharmacyList .fax").text()).as("no number on file").isEmpty();
        assertThat(page.select("#pharmacyList button[data-on-click='rx.selectPharmacy.edit'][data-pharm-id='3']"))
                .hasSize(1);
    }

    private Document render(String list, List<PharmacyInfo> pharmacies) throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(security.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setFirstName("FAKE-First");
        patient.setLastName("FAKE-Last");
        DemographicManager demographics = mock(DemographicManager.class);
        when(demographics.getDemographic(any(), any(Integer.class))).thenReturn(patient);
        when(demographics.getDemographic(any(), anyString())).thenReturn(patient);

        try (JspRenderServer server = JspRenderServer.builder(directory)
                .jsp(list)
                .grantRole("doctor", "x", security)
                .bean(DemographicManager.class, demographics)
                .bean(AllergyDao.class, mock(AllergyDao.class))
                .bean(PartialDateDao.class, mock(PartialDateDao.class))
                .start()) {
            return server.request(list).parameter("demographicNo", String.valueOf(PATIENT)).render(request -> {
                Provider provider = new Provider();
                provider.setProviderNo(PROVIDER);
                LoggedInInfo user = new LoggedInInfo();
                user.setLoggedInProvider(provider);
                LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
                request.getSession().setAttribute("userrole", "doctor");
                request.getSession().setAttribute("user", PROVIDER);
                RxSessionBean bean = new RxSessionBean();
                bean.setDemographicNo(PATIENT);
                bean.setProviderNo(PROVIDER);
                RxSessionBeanResolver.register(request.getSession(), bean);
                String basePath = list.startsWith("/WEB-INF/jsp/carlosrx/") ? "/carlosrx" : "/rx";
                request.setAttribute("pharmacies", pharmacies);
                request.setAttribute("page",
                        RxPharmacyViewModelAssembler.selectView(security, user, request, pharmacies, basePath));
            }).assertOk().document();
        }
    }
}
