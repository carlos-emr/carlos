/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * {@link RxStashController#addChosenDrug}: the results page's "drug not found" link chooses a custom drug with a
 * blank id, and that must stage a card the prescriber names next (#3908).
 */
@Tag("unit")
@Tag("prescript")
@DisplayName("A drug chosen in the search results")
class RxChosenDrugUnitTest extends CarlosUnitTestBase {

    private static final int DEMOGRAPHIC_NO = 1001;
    private static final String PROVIDER_NO = "999998";

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private RxSessionBean bean;
    private SecurityInfoManager securityInfoManager;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("POST", "/rx/chooseDrug");
        response = new MockHttpServletResponse();
        securityInfoManager = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(UserPropertyDAO.class, mock(UserPropertyDAO.class));
        // addStashItem preloads interactions (DrugDao) and allergy warnings (RxPatientData's static
        // DemographicManager, AllergyDao); the latter's class init is an Error the bean does not catch.
        registerMock(DrugDao.class, mock(DrugDao.class));
        registerMock(DemographicManager.class, mock(DemographicManager.class));
        registerMock(AllergyDao.class, mock(AllergyDao.class));
        registerMock(PartialDateDao.class, mock(PartialDateDao.class));
        RxSearchDrugViewModelAssembler searchDrugViewAssembler = mock(RxSearchDrugViewModelAssembler.class);
        when(searchDrugViewAssembler.prepareView(any(), any(), anyBoolean()))
                .thenAnswer(invocation -> Boolean.TRUE.equals(invocation.getArgument(2))
                        ? "carlosrx/SearchDrug" : "rx/SearchDrug3");
        registerMock(RxSearchDrugViewModelAssembler.class, searchDrugViewAssembler);
        when(securityInfoManager.hasPrivilege(any(), eq("_rx"), eq("w"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_rx"), eq("w"), eq(DEMOGRAPHIC_NO))).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(DEMOGRAPHIC_NO))).thenReturn(true);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);

        bean = new RxSessionBean();
        bean.setDemographicNo(DEMOGRAPHIC_NO);
        bean.setProviderNo(PROVIDER_NO);
        RxSessionBeanResolver.register(request.getSession(), bean);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
    }

    @AfterEach
    void tearDown() {
        loggedInInfoMock.close();
    }

    @Test
    @DisplayName("should stage a custom card when the chooser names no drug id")
    void shouldStageCustomCard_whenDrugIdIsBlank() throws Exception {
        request.setParameter("BN", "");
        request.setParameter("drugId", "");

        assertThat(PageRequests.call(newController(RxStashController.class), "addChosenDrug", request, response)).isEqualTo("rx/SearchDrug3");

        assertThat(bean.getStashSize()).isEqualTo(1);
        assertThat(bean.getStashIndex()).isZero();
        RxPrescriptionData.Prescription staged = bean.getStashItem(0);
        // A custom card has no brand and GCN "0" (prescribe.jsp keys the editable name on that);
        // Prescription normalises the empty custom name to null until the prescriber types one.
        assertThat(staged.getWrittenDate()).isNotNull().isEqualTo(staged.getRxDate());
        assertThat(staged.getBrandName()).isNull();
        assertThat(staged.getGCN_SEQNO()).isEqualTo("0");
        assertThat(staged.getDemographicNo()).isEqualTo(DEMOGRAPHIC_NO);
    }

    @Test
    @DisplayName("should stage a custom card when the chooser sends no drug id parameter at all")
    void shouldStageCustomCard_whenDrugIdIsAbsent() throws Exception {
        assertThat(PageRequests.call(newController(RxStashController.class), "addChosenDrug", request, response)).isEqualTo("rx/SearchDrug3");

        assertThat(bean.getStashSize()).isEqualTo(1);
        assertThat(bean.getStashItem(0).getGCN_SEQNO()).isEqualTo("0");
    }

    @Test
    @DisplayName("should refuse GET before staging anything")
    void shouldRejectGet_beforeStaging() throws Exception {
        request.setMethod("GET");

        assertThat(PageRequests.answer(newController(RxStashController.class), "addChosenDrug", securityInfoManager,
                request, response)).isNull();

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        assertThat(bean.getStashSize()).isZero();
    }

    @Test
    @DisplayName("should stage drugForm, route, and catalogRoute from monograph even when components are null")
    void shouldStageMonographFormAndCatalogRoute_whenComponentsAreNull() throws Exception {
        io.github.carlos_emr.carlos.prescript.data.RxDrugData drugData =
                new io.github.carlos_emr.carlos.prescript.data.RxDrugData();
        io.github.carlos_emr.carlos.prescript.data.RxDrugData.DrugMonograph monograph =
                drugData.new DrugMonograph();
        monograph.product = "TIMOLOL";
        monograph.name = "TIMOLOL MALEATE";
        monograph.atc = "S01ED01";
        monograph.regionalIdentifier = "02242900";
        monograph.drugForm = "OPHTHALMIC SOLUTION, DROPS";
        monograph.route = new java.util.Vector<>(java.util.List.of("OPHTHALMIC"));
        monograph.components = null;

        request.setParameter("BN", "TIMOLOL");
        request.setParameter("drugId", "12345");
        try (var mocked = org.mockito.Mockito.mockConstruction(
                io.github.carlos_emr.carlos.prescript.data.RxDrugData.class,
                (mock, ctx) -> when(mock.getDrug("12345")).thenReturn(monograph))) {
            assertThat(PageRequests.call(newController(RxStashController.class), "addChosenDrug", request, response)).isEqualTo("rx/SearchDrug3");
        }

        assertThat(bean.getStashSize()).isEqualTo(1);
        RxPrescriptionData.Prescription staged = bean.getStashItem(0);
        assertThat(staged.getBrandName()).isEqualTo("TIMOLOL");
        assertThat(staged.getGenericName()).isEqualTo("TIMOLOL MALEATE");
        assertThat(staged.getDrugForm()).isEqualTo("OPHTHALMIC SOLUTION");
        assertThat(staged.getRoute()).isEqualTo("OPHTHALMIC");
        assertThat(staged.getCatalogRoute()).isEqualTo("ophthalmic");
    }

    @Test
    @DisplayName("should open the error page of the module when the patient has no open page")
    void shouldShowTheErrorPage_withoutAnOpenPageOfThePatient() throws Exception {
        MockHttpServletRequest expired = new MockHttpServletRequest("POST", "/carlosrx/chooseDrug");
        expired.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));

        assertThat(PageRequests.call(newController(RxStashController.class), "addChosenDrugInCarlosRx", expired,
                response)).isEqualTo("redirect:/carlosrx/error.html");
        assertThat(bean.getStashSize()).isZero();
    }
}
