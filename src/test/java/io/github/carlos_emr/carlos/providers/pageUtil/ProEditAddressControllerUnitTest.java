/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.providers.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.Mockito.times;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

import java.util.HashMap;
import java.util.Map;

@Tag("unit")
class ProEditAddressControllerUnitTest extends CarlosUnitTestBase {

    private static final String PROVIDER = "999998";

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final LoggedInInfo info = mock(LoggedInInfo.class);
    private SecurityInfoManager security;
    private UserPropertyDAO dao;

    @BeforeEach
    void setUp() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(info.getLoggedInProviderNo()).thenReturn(PROVIDER);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
        dao = createAndRegisterMock(UserPropertyDAO.class);
        when(security.hasPrivilege(info, "_pref", "w", null)).thenReturn(true);
    }

    @ParameterizedTest
    @CsvSource({"GET,address", "GET,city", "GET,province", "GET,postal", "HEAD,address"})
    void shouldRefuseAddressParameters_whenRequestIsNotPost(String verb, String parameter) throws Exception {
        request.setMethod(verb);
        request.addParameter(parameter, "");

        assertThat(newController(ProEditAddressController.class).execute(request, response, Forms.of(ProEditAddressForm.class, Map.of()))).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(dao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRenderCurrentSettings_whenRequestHasNoAddressParameters(String verb) throws Exception {
        request.setMethod(verb);

        assertThat(newController(ProEditAddressController.class).execute(request, response, Forms.of(ProEditAddressForm.class, Map.of()))).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute("status")).isNull();
        verifyNoInteractions(dao);
    }

    @Test
    void shouldRefuseAddressRequest_forUnsupportedVerb() throws Exception {
        request.setMethod("DELETE");

        assertThat(newController(ProEditAddressController.class).execute(request, response, Forms.of(ProEditAddressForm.class, Map.of()))).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD, POST");
        verifyNoInteractions(dao);
    }

    @Test
    void shouldRefuseAddressSave_withoutPreferenceWrite() {
        request.setMethod("POST");
        when(security.hasPrivilege(info, "_pref", "w", null)).thenReturn(false);
        ProEditAddressController action = newController(ProEditAddressController.class);
        Map<String, Object> form = new HashMap<>();
        form.put("address", "1 Test Street");

        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", security, request)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_pref)");
        verifyNoInteractions(dao);
    }

    @Test
    void shouldSaveAllAddressFields_whenPostedByTheSessionProvider() throws Exception {
        request.setMethod("POST");
        UserProperty existingCity = new UserProperty();
        existingCity.setName("rxCity");
        existingCity.setProviderNo(PROVIDER);
        existingCity.setValue("Old City");
        when(dao.getProp(PROVIDER, "rxCity")).thenReturn(existingCity);
        ProEditAddressController action = newController(ProEditAddressController.class);
        Map<String, Object> form = new HashMap<>();
        form.put("address", "1 Test Street");
        form.put("city", "Test City");
        form.put("province", "BC");
        form.put("postal", "V0V 0V0");

        assertThat(action.execute(request, response, Forms.of(ProEditAddressForm.class, form))).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute("status")).isEqualTo("complete");
        ArgumentCaptor<UserProperty> saved = ArgumentCaptor.forClass(UserProperty.class);
        verify(dao, times(4)).saveProp(saved.capture());
        assertThat(saved.getAllValues()).anySatisfy(property -> assertThat(property).isSameAs(existingCity));
        assertThat(existingCity.getValue()).isEqualTo("Test City");
        assertThat(saved.getAllValues())
                .allSatisfy(property -> assertThat(property.getProviderNo()).isEqualTo(PROVIDER))
                .extracting(UserProperty::getName, UserProperty::getValue)
                .containsExactly(tuple("rxAddress", "1 Test Street"), tuple("rxCity", "Test City"),
                        tuple("rxProvince", "BC"), tuple("rxPostal", "V0V 0V0"));
    }

}
