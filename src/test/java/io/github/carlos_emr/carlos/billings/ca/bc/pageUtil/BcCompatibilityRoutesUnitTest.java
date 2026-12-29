/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.*;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** Retained route behavior, authorization and invalid opener refusal. @since 2026-11-09 */
@Tag("unit")
class BcCompatibilityRoutesUnitTest extends CarlosUnitTestBase {
    @Test
    void shouldUseOnlyTheTeleplanWriter_whenOpeningBillingOrAnOlderBookmark() throws Exception {
        var root = java.nio.file.Path.of("src/main/webapp/WEB-INF");
        assertThat(PageRoutes.has("/billing/CA/BC/GenerateTeleplanFile")).isTrue();
        assertThat(PageRoutes.has("/billing/CA/BC/ViewGenTeleplanGroupReport")).isFalse();
        assertThat(PageRoutes.all()).flatExtracting(PageRoutes.Route::pages)
                .contains("/WEB-INF/jsp/billing/CA/BC/TeleplanSubmission.jsp")
                .doesNotContain("/WEB-INF/jsp/billing/CA/BC/genTeleplanGroupReport.jsp",
                        "/WEB-INF/jsp/billing/CA/BC/genSimulation.jsp", "/WEB-INF/jsp/billing/CA/BC/billingSim.jsp",
                        "/WEB-INF/jsp/billing/CA/BC/billingTeleplanGroupReport.jsp");
        for (String file : java.util.List.of("jsp/admin/admin.jsp", "jsp/administration/leftNav.jspf")) {
            assertThat(java.nio.file.Files.readString(root.resolve(file)))
                    .contains("/BC/GenerateTeleplanFile", "/BC/SimulateTeleplanFile", "/BC/ManageTeleplan", "/BC/ViewBillingTA")
                    .doesNotContain("NEW_BC_TELEPLAN", "/BC/ViewBillingSim", "/BC/ViewBillingTeleplanGroupReport");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans={false,true})
    void shouldKeepPrivateBookmarksUseful_withoutAnUnassembledStatement(boolean preview) throws Exception {
        var request=new MockHttpServletRequest(); request.setContextPath("/carlos"); request.setParameter("providerId","BC60");
        var response=new MockHttpServletResponse();
        var security=createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(),eq("_billing"),eq("r"),isNull())).thenReturn(true);
        var properties=mock(CarlosProperties.class); when(properties.getProperty("billregion","")).thenReturn("BC");
        try(var servlet=mockStatic(CurrentRequest.class);var config=mockStatic(CarlosProperties.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request); servlet.when(CurrentRequest::getResponse).thenReturn(response);
            config.when(CarlosProperties::getInstance).thenReturn(properties);
            String result=preview?newController(ViewPrivateBillingPrintPreviewController.class).execute():newController(ViewPrivateBillingStatementController.class).execute();
            assertThat(result).isEqualTo("none");
            assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/billing/CA/BC/reprocessBill?showPRIV=show&providerview=BC60");
        }
    }

    @Test
    void shouldRetainPreparedPrivatePreview_forInternalDispatchers() throws Exception {
        var request=new MockHttpServletRequest(); request.setAttribute("patientBills",java.util.List.of());
        var security=createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(),eq("_billing"),eq("r"),isNull())).thenReturn(true);
        try(var servlet=mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            assertThat(newController(ViewPrivateBillingPrintPreviewController.class).execute()).isEqualTo("success");
        }
    }

    @ParameterizedTest
    @ValueSource(strings={"", "form.name", "x'];alert(1);//"})
    void shouldRefuseInvalidOpener_beforeCodePickerDispatch(String form) throws Exception {
        var request=new MockHttpServletRequest(); request.setParameter("form",form); request.setParameter("field","xml_other1");
        var response=new MockHttpServletResponse();
        var security=createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(),eq("_billing"),eq("r"),isNull())).thenReturn(true);
        try(var servlet=mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request); servlet.when(CurrentRequest::getResponse).thenReturn(response);
            assertThat(newController(ViewSupportBillingCodesController.class).execute()).isEqualTo("none");
            assertThat(response.getStatus()).isEqualTo(400);
        }
    }

    @Test
    void shouldValidateTypedLegacyAssociations_throughTheLiveWriter() {
        var request=new MockHttpServletRequest("POST","/billing/CA/BC/associateCodesAction");
        var response=new MockHttpServletResponse();
        var security=createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(),eq("_billing"),eq("w"),isNull())).thenReturn(true);
        try(var servlet=mockStatic(CurrentRequest.class);
            var persistence=mockConstruction(BillingAssociationPersistence.class,(mock,context)->{
                when(mock.serviceCodeExists("00100")).thenReturn(true); when(mock.dxcodeExists("250")).thenReturn(true);
            })) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request); servlet.when(CurrentRequest::getResponse).thenReturn(response);
            var action=newController(AssociateCodesController.class); var association=new ServiceCodeAssociation();
            association.setServiceCode("00100"); association.addDXCode("250"); action.setSvcAssoc(association);
            assertThat(action.execute()).isEqualTo("success");
            verify(persistence.constructed().getFirst()).saveServiceCodeAssociation(association,"");
        }
    }

    @Test
    void shouldRefuseGetOnLegacyAssociationWriter_beforePersistence() {
        var request=new MockHttpServletRequest("GET","/billing/CA/BC/associateCodesAction");
        var response=new MockHttpServletResponse();
        var security=createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(),eq("_billing"),eq("w"),isNull())).thenReturn(true);
        try(var servlet=mockStatic(CurrentRequest.class);var persistence=mockConstruction(BillingAssociationPersistence.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request); servlet.when(CurrentRequest::getResponse).thenReturn(response);
            assertThat(newController(AssociateCodesController.class).execute()).isEqualTo("none");
            assertThat(response.getStatus()).isEqualTo(405); assertThat(persistence.constructed()).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans={false,true})
    void shouldSavePostedAssociation_forTypedAndEditorClients(boolean typed) throws Exception {
        var security=createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(),eq("_billing"),eq("w"),isNull())).thenReturn(true);
        var properties=mock(CarlosProperties.class); when(properties.getProperty("billregion","")).thenReturn("BC");
        try(var pages=PageServletFixture.with(AssociateCodesController.class,()->new AssociateCodesController(security));
            var config=mockStatic(CarlosProperties.class);
            var persistence=mockConstruction(BillingAssociationPersistence.class,(mock,context)->{
                when(mock.serviceCodeExists("00100")).thenReturn(true);
                when(mock.dxcodeExists("250")).thenReturn(true); when(mock.dxcodeExists("401")).thenReturn(true);
            })) {
            config.when(CarlosProperties::getInstance).thenReturn(properties);
            var request=pages.signedIn("POST","/billing/CA/BC/associateCodesAction");
            request.setParameter(typed ? "svcAssoc.serviceCode" : "xml_other1", "00100");
            request.setParameter(typed ? "svcAssoc.dxCodes" : "xml_diagnostic_detail1", "250");
            if (typed) request.addParameter("svcAssoc.dxCodes", "401");
            else request.setParameter("xml_diagnostic_detail2", "401");

            var response=pages.send(request);

            assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/billing/CA/BC/showServiceCodeAssocs");
            var saved=ArgumentCaptor.forClass(ServiceCodeAssociation.class);
            verify(persistence.constructed().getFirst()).saveServiceCodeAssociation(saved.capture(),eq(""));
            assertThat(saved.getValue().getServiceCode()).isEqualTo("00100");
            assertThat(saved.getValue().getDxCodes()).containsExactly("250","401");
        }
    }

    @Test
    void shouldAnswerWithTheEditor_whenATypedAssociationIsRefused() throws Exception {
        var security=createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(),eq("_billing"),eq("w"),isNull())).thenReturn(true);
        var properties=mock(CarlosProperties.class); when(properties.getProperty("billregion","")).thenReturn("BC");
        try(var pages=PageServletFixture.with(AssociateCodesController.class,()->new AssociateCodesController(security));
            var config=mockStatic(CarlosProperties.class);
            var persistence=mockConstruction(BillingAssociationPersistence.class)) {
            config.when(CarlosProperties::getInstance).thenReturn(properties);
            var request=pages.signedIn("POST","/billing/CA/BC/associateCodesAction");
            request.setParameter("svcAssoc.serviceCode","00100"); request.setParameter("svcAssoc.dxCodes","250");

            assertThat(pages.send(request).getForwardedUrl())
                    .isEqualTo("/WEB-INF/jsp/billing/CA/BC/dxcode_svccode_assoc.jsp");
            verify(persistence.constructed().getFirst(),never()).saveServiceCodeAssociation(any(),any());
            assertThat(request.getAttribute("actionErrors")).asInstanceOf(LIST).isNotEmpty();
        }
    }
}
