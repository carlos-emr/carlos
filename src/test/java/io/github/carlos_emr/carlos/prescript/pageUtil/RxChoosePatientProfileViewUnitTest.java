/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Which drug profile links opening Rx gives the prescription page. SearchDrug3.jsp hides a link
 * whose entry in the session's {@code profileViewSpec} is missing or false.
 */
@Tag("unit")
@Tag("prescript")
@DisplayName("Drug profile links when Rx opens")
class RxChoosePatientProfileViewUnitTest extends CarlosUnitTestBase {
    private static final String PROVIDER = "999998";
    private static final List<String> LINKS = List.of("show_current", "show_all", "active", "inactive",
            "longterm_acute", "longterm_acute_inactive_external");

    private final UserPropertyDAO properties = mock(UserPropertyDAO.class);
    private MockHttpServletRequest request;
    private MockedStatic<ServletActionContext> servletActionContext;
    private MockedStatic<LoggedInInfo> sessions;
    private MockedStatic<RxPatientData> patients;

    @BeforeEach
    void openRxFor1001() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        registerMock(SecurityInfoManager.class, security);
        registerMock(UserPropertyDAO.class, properties);
        // RxPatientData looks these up once, when the first test of this JVM loads it.
        registerMock(AllergyDao.class, mock(AllergyDao.class));
        registerMock(PartialDateDao.class, mock(PartialDateDao.class));
        registerMock(DemographicManager.class, mock(DemographicManager.class));
        Demographic demographic = new Demographic();
        demographic.setDemographicNo(1001);
        RxPatientData.Patient patient = new RxPatientData.Patient(demographic);
        patients = mockStatic(RxPatientData.class);
        patients.when(() -> RxPatientData.getPatient(any(LoggedInInfo.class), anyInt())).thenReturn(patient);

        request = new MockHttpServletRequest();
        request.setParameter("demographicNo", "1001");
        request.getSession().setAttribute("user", PROVIDER);
        WebApplicationContext context = mock(WebApplicationContext.class);
        when(context.getBean(UserPropertyDAO.class)).thenReturn(properties);
        request.getSession().getServletContext().setAttribute(
                WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, context);
        servletActionContext = mockStatic(ServletActionContext.class);
        servletActionContext.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContext.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());
        LoggedInInfo clinician = mock(LoggedInInfo.class);
        when(clinician.getLoggedInProviderNo()).thenReturn(PROVIDER);
        sessions = mockStatic(LoggedInInfo.class);
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(clinician);
    }

    @AfterEach
    void closeStatics() {
        Stream.of(patients, sessions, servletActionContext).forEach(MockedStatic::close);
    }

    @ParameterizedTest
    @CsvSource({
            "' active  longterm_acute ', active;longterm_acute",
            "' inactive ', inactive",
            "' longterm_acute_inactive_external ', longterm_acute_inactive_external",
            "' show_all ', show_all",
            "' show_current  show_all  active  inactive  longterm_acute  longterm_acute_inactive_external ',"
                    + " show_current;show_all;active;inactive;longterm_acute;longterm_acute_inactive_external"})
    void shouldShowOnlyStoredLinks_whenViewsAreStored(String stored, String expected) throws Exception {
        store(stored);

        assertThat(shownLinks()).containsExactly(expected.split(";"));
    }

    /** Such a value is what the preference page used to store for every choice. */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", " all "})
    void shouldShowEveryLink_whenNoLinkIsStored(String stored) throws Exception {
        store(stored);

        assertThat(shownLinks()).containsExactlyElementsOf(LINKS);
    }

    @Test
    void shouldForgetEarlierLinks_whenPreferenceIsEmptied() throws Exception {
        store(" active ");
        assertThat(shownLinks()).containsExactly("active");

        store("");

        assertThat(shownLinks()).containsExactlyElementsOf(LINKS);
    }

    private void store(String value) {
        UserProperty property = new UserProperty();
        property.setValue(value);
        when(properties.getProp(PROVIDER, UserProperty.RX_PROFILE_VIEW)).thenReturn(property);
    }

    /** Opens Rx and reads the session as SearchDrug3.jsp does: no map means every link. */
    private List<String> shownLinks() throws Exception {
        assertThat(new RxChoosePatient2Action().execute()).isEqualTo("success");
        Map<?, ?> links = (HashMap<?, ?>) request.getSession().getAttribute("profileViewSpec");
        return LINKS.stream().filter(link -> links == null || Boolean.TRUE.equals(links.get(link))).toList();
    }
}
