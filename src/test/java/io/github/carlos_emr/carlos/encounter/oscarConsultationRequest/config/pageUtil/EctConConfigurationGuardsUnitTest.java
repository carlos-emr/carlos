/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormFields;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.consultation.ReferralSpecialistService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.beans.BeanUtils;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** Runs the real actions: an editor may be opened by GET, but every configuration write needs
 * administrator write permission and POST before parsing identifiers or touching stored data. */
@Tag("unit")
@Tag("fast")
@Tag("consultation")
class EctConConfigurationGuardsUnitTest extends CarlosUnitTestBase {
    private static final List<Class<? extends PageSupport>> ACTIONS = List.of(
            EctConAddServiceController.class, EctConDeleteServicesController.class,
            EctConDisplayServiceController.class, EctConEnableReqRespController.class);
    private MockedStatic<LoggedInInfo> sessions;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager security;
    private LoggedInInfo info;
    private ConsultationServiceDao services;
    private InstitutionDao institutions;
    private DepartmentDao departments;
    private ProfessionalSpecialistDao specialists;
    private ServiceSpecialistsDao serviceLinks;
    private InstitutitionDepartmentDao institutionLinks;
    private PropertyDao properties;
    private ReferralSpecialistService specialistManager;

    @BeforeEach
    void prepare() {
        services = createAndRegisterMock(ConsultationServiceDao.class);
        institutions = createAndRegisterMock(InstitutionDao.class);
        departments = createAndRegisterMock(DepartmentDao.class);
        specialists = createAndRegisterMock(ProfessionalSpecialistDao.class);
        serviceLinks = createAndRegisterMock(ServiceSpecialistsDao.class);
        institutionLinks = createAndRegisterMock(InstitutitionDepartmentDao.class);
        properties = createAndRegisterMock(PropertyDao.class);
        specialistManager = createAndRegisterMock(ReferralSpecialistService.class);
        security = createAndRegisterMock(SecurityInfoManager.class);
        info = mock(LoggedInInfo.class);
        when(security.hasPrivilege(info, "_admin.consult", "w", null)).thenReturn(true);
        request = new MockHttpServletRequest("POST", "/carlos/encounter");
        request.setPreferredLocales(List.of(Locale.ENGLISH));
        response = new MockHttpServletResponse();
        sessions = mockStatic(LoggedInInfo.class);
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(info);
    }

    @AfterEach
    void restore() {
        if (sessions != null) sessions.close();
    }

    static Stream<Arguments> deniedWriters() {
        return ACTIONS.stream().flatMap(type -> Stream.of("consultation", "admin-read-only", "anonymous")
                .map(role -> Arguments.of(type, role)));
    }

    static Stream<Arguments> refusedMethods() {
        return ACTIONS.stream().flatMap(type -> Stream.of("GET", "HEAD", "PUT")
                .map(method -> Arguments.of(type, method)));
    }

    /** The form of the controller that {@link #configuredWrite} made last; null when it takes single values. */
    private Object form;

    private PageSupport configuredWrite(Class<? extends PageSupport> type) throws Exception {
        PageSupport action = newController(type);
        Class<?> formType = FormFields.formOf(type);
        form = formType == null ? null : BeanUtils.instantiateClass(formType);
        // Deliberately unusable identifiers distinguish early guards from parse/DAO failures.
        if (form instanceof EctConDeleteServicesForm a) a.setService(new String[]{"not-an-id"});
        if (form instanceof EctConDisplayServiceForm a) a.setServiceId("not-an-id");
        return action;
    }

    private void assertNoStoredDataAccess() {
        verifyNoInteractions(services, institutions, departments, specialists, serviceLinks,
                institutionLinks, properties, specialistManager);
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest(name = "{0}: {1} cannot write configuration")
    @MethodSource("deniedWriters")
    void refusesWithoutAdminWriteBeforeParsingOrDataAccess(Class<? extends PageSupport> type,
                                                           String role) throws Exception {
        when(security.hasPrivilege(info, "_admin.consult", "w", null)).thenReturn(false);
        // Consultation clinical rights and administration read rights do not confer config write.
        when(security.hasPrivilege(eq(info), eq("_con"), anyString(), isNull())).thenReturn(true);
        when(security.hasPrivilege(info, "_admin", "r", null)).thenReturn("admin-read-only".equals(role));
        when(security.hasPrivilege(info, "_admin.consult", "r", null)).thenReturn("admin-read-only".equals(role));
        if ("anonymous".equals(role)) {
            sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(null);
        }
        PageSupport action = configuredWrite(type);
        assertThatThrownBy(() -> PageRequests.answer(action, "execute", security, request, response, form)).isInstanceOf(SecurityException.class);
        assertNoStoredDataAccess();
        if ("anonymous".equals(role)) verifyNoInteractions(security);
        else {
            verify(security).hasPrivilege(info, "_admin", "w", null);
            verify(security).hasPrivilege(info, "_admin.consult", "w", null);
        }
    }

    @ParameterizedTest(name = "{0}: {1} cannot perform its write")
    @MethodSource("refusedMethods")
    void refusesNonPostBeforeParsingOrDataAccess(Class<? extends PageSupport> type,
                                                 String method) throws Exception {
        when(security.hasPrivilege(eq(info), eq("_con"), anyString(), isNull())).thenReturn(true);
        request.setMethod(method);
        assertThat(PageRequests.answer(configuredWrite(type), "execute", security, request, response, form)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        // An address that also shows its form for a GET refuses the writing GET itself.
        Set<String> declared = DeclaredMethods.of(type, "execute");
        assertThat(response.getHeader("Allow")).isEqualTo(declared.contains(method) ? "POST" : String.join(", ", declared));
        assertNoStoredDataAccess();
    }

    @Test
    void adminPostEnablesRequestResponseAndReferringDoctor() throws Exception {
        EctConEnableReqRespController action = newController(EctConEnableReqRespController.class);
        assertThat(action.execute(request, true, true)).isEqualTo(PageSupport.SUCCESS);
        ArgumentCaptor<Property> flags = ArgumentCaptor.forClass(Property.class);
        verify(properties, times(2)).merge(flags.capture());
        assertThat(flags.getAllValues()).allSatisfy(flag -> assertThat(flag.getValue()).isEqualTo("Y"));
        ArgumentCaptor<ConsultationServices> referringDoctor = ArgumentCaptor.forClass(ConsultationServices.class);
        verify(services).merge(referringDoctor.capture());
        assertThat(referringDoctor.getValue().getActive()).isEqualTo(ConsultationServiceDao.ACTIVE);
        assertThat(request.getAttribute("ENABLE_REQUEST_RESPONSE_UPDATED")).isEqualTo("updated");
    }
}
