/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.pageUtil.BillingController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.when;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;

/** Who may open the BC billing pages: only a server of that province, whose database has their tables. */
@Tag("unit")
@Tag("billing")
@DisplayName("Province check of the BC billing pages")
class BcBillingProvinceInterceptorUnitTest {

    /** Every address of the BC billing package, so that one with another beginning is noticed here. */
    static Stream<String> bcRoutes() {
        List<String> routes = PageRoutes.all().stream()
                .filter(route -> route.controller().startsWith("io.github.carlos_emr.carlos.billings.ca.bc."))
                .map(PageRoutes.Route::address).toList();
        assertThat(routes).hasSizeGreaterThan(75).contains("/quickBillingBC", "/saveQuickBillingBC");
        return routes.stream();
    }

    @ParameterizedTest
    @MethodSource("bcRoutes")
    void shouldRefuseEveryBcRoute_beforeItsControllerIsTouchedOnOntario(String address) throws Exception {
        PageRoutes.Route route = PageRoutes.of(address);
        Object controller = mock(route.controllerType());

        MockHttpServletResponse response = send("ON", route.controllerType(), controller, address);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getForwardedUrl()).isNull();
        // Neither the handler nor, before it, a setter for a posted value.
        assertThat(mockingDetails(controller).getInvocations()).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("bcRoutes")
    void shouldDescribeBcRoute_onlyOnBritishColumbia(String address) throws Exception {
        PageRoutes.Route route = PageRoutes.of(address);
        Object controller = mock(route.controllerType());

        MockHttpServletResponse elsewhere = send("OPTIONS", "ON", route.controllerType(), controller, address);
        MockHttpServletResponse inBc = send("OPTIONS", "BC", route.controllerType(), controller, address);

        assertThat(elsewhere.getStatus()).isEqualTo(404);
        assertThat(elsewhere.getHeader("Allow")).isNull();
        assertThat(inBc.getStatus()).isEqualTo(200);
        assertThat(inBc.getHeader("Allow")).endsWith(", OPTIONS");
        assertThat(mockingDetails(controller).getInvocations()).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("bcRoutes")
    void shouldLetEveryBcRouteAnswer_onBritishColumbia(String address) throws Exception {
        PageRoutes.Route route = PageRoutes.of(address);
        Object controller = mock(route.controllerType());

        MockHttpServletResponse response = send(route.takes("POST") ? "POST" : "GET", "BC", route.controllerType(),
                controller, address);

        assertThat(response.getStatus()).isNotEqualTo(404);
        // A handler that needs a value of the form is not called without it; the answer is 400 then.
        assertThat(mockingDetails(controller).getInvocations())
                .filteredOn(call -> call.getMethod().getName().equals(route.handler()))
                .hasSize(response.getStatus() == 400 ? 0 : 1);
    }

    @Test
    void shouldRetainTheGenericProvinceRouter_onOntario() throws Exception {
        BillingController router = mock(BillingController.class);
        when(router.execute(any())).thenReturn("ON");

        MockHttpServletResponse response = send("ON", BillingController.class, router, "/billing");

        assertThat("forward:" + response.getForwardedUrl()).isEqualTo(PageRoutes.of("/billing").outcomes().get("ON"));
    }

    private static MockHttpServletResponse send(String province, Class<?> type, Object controller, String address)
            throws Exception {
        return send("POST", province, type, controller, address);
    }

    private static MockHttpServletResponse send(String method, String province, Class<?> type, Object controller,
                                                String address) throws Exception {
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("billregion", "")).thenReturn(province);
        try (PageServletFixture pages = fixture(type, controller);
             MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class)) {
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            MockHttpServletRequest request = pages.signedIn(method, address);
            request.setParameter("demographicNo", "3459");
            return pages.send(request);
        }
    }

    /** The user has every right, so only the province decides. */
    private static <T> PageServletFixture fixture(Class<T> type, Object controller) {
        SecurityInfoManager everyRight = mock(SecurityInfoManager.class);
        when(everyRight.hasPrivilege(any(), any(), any(), isNull())).thenReturn(true);
        return PageServletFixture.with(everyRight, type, () -> type.cast(controller));
    }
}
