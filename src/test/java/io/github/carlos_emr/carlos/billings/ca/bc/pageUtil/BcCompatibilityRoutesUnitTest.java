/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** Retained route behavior, authorization and invalid opener refusal. @since 2026-11-09 */
@Tag("unit")
class BcCompatibilityRoutesUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @ValueSource(booleans={false,true})
    void shouldKeepPrivateBookmarksUseful_withoutAnUnassembledStatement(boolean preview) throws Exception {
        var request=new MockHttpServletRequest(); request.setContextPath("/carlos"); request.setParameter("providerId","BC60");
        var response=new MockHttpServletResponse();
        var security=createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(),eq("_billing"),eq("r"),isNull())).thenReturn(true);
        var properties=mock(CarlosProperties.class); when(properties.getProperty("billregion","")).thenReturn("BC");
        try(var config=mockStatic(CarlosProperties.class)) {
            config.when(CarlosProperties::getInstance).thenReturn(properties);
            String result=preview?newController(ViewPrivateBillingPrintPreviewController.class).execute(request, response):newController(ViewPrivateBillingStatementController.class).execute(request, response);
            assertThat(result).isEqualTo("none");
            assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/billing/CA/BC/reprocessBill?showPRIV=show&providerview=BC60");
        }
    }

    @Test
    void shouldRetainPreparedPrivatePreview_forInternalDispatchers() throws Exception {
        var request=new MockHttpServletRequest(); request.setAttribute("patientBills",java.util.List.of());
        var security=createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(),eq("_billing"),eq("r"),isNull())).thenReturn(true);
        assertThat(newController(ViewPrivateBillingPrintPreviewController.class).execute(request, new MockHttpServletResponse())).isEqualTo("success");
    }

    @ParameterizedTest
    @ValueSource(strings={"", "form.name", "x'];alert(1);//"})
    void shouldRefuseInvalidOpener_beforeCodePickerDispatch(String form) throws Exception {
        var request=new MockHttpServletRequest(); request.setParameter("form",form); request.setParameter("field","xml_other1");
        var response=new MockHttpServletResponse();
        var security=createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(),eq("_billing"),eq("r"),isNull())).thenReturn(true);
        assertThat(newController(ViewSupportBillingCodesController.class).execute(request, response)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(400);
    }
}
