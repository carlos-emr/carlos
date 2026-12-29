/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Properties;
import java.util.Vector;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * The eChart eForms panel lists a patient's stored eForms. A copy whose eForm carries a role type
 * ({@code _eform.<roleType>}) is listed only when the login's role holds that right, as the patient's eForm lists
 * in {@code EFormUtil} already do.
 *
 * @since 2026-10-20
 */
@Tag("unit")
@Tag("encounter")
@DisplayName("eChart eForms panel role filter")
class EctDisplayEForm2ActionRoleFilterUnitTest extends CarlosUnitTestBase {
    private static final String ROLE_NAME = "doctor,999998";

    private MockHttpServletRequest request;
    private EctSessionBean bean;
    private MockedStatic<ServletActionContext> servlet;

    @BeforeEach
    void prepare() {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        var user = mock(LoggedInInfo.class);
        when(security.hasPrivilege(eq(user), anyString(), eq("r"), isNull())).thenReturn(true);
        request = new MockHttpServletRequest();
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        bean = mock(EctSessionBean.class);
        bean.demographicNo = "101";
        bean.appointmentNo = "0";
        servlet = mockStatic(ServletActionContext.class);
        servlet.when(ServletActionContext::getRequest).thenReturn(request);
    }

    @AfterEach
    void closeServletContext() {
        servlet.close();
    }

    private static EFormData storedForm(int id, String name, String roleType) {
        var form = new EFormData();
        form.setId(id);
        form.setFormName(name);
        form.setSubject("FAKE subject");
        form.setFormDate(new Date(1000));
        form.setRoleType(roleType);
        return form;
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("should list a role-restricted copy only when the login's role holds its right")
    void shouldListRestrictedCopy_onlyWithTheRoleRight(boolean granted) {
        var action = spy(new EctDisplayEForm2Action());
        doReturn("eForms").when(action).getText(anyString());
        var open = storedForm(201, "FAKE open form", null);
        var restricted = storedForm(202, "FAKE restricted form", "FAKE_ROLE");
        var rights = new Vector<Object>(List.of(new Properties(), new Vector<String>()));
        try (var forms = mockStatic(EFormUtil.class); var privileges = mockStatic(OscarRoleObjectPrivilege.class)) {
            forms.when(() -> EFormUtil.listEForms(EFormUtil.DATE, EFormUtil.CURRENT, ROLE_NAME)).thenReturn(new ArrayList<>());
            forms.when(() -> EFormUtil.listPatientEformsCurrent(101, true, 0, 100)).thenReturn(List.of(open, restricted));
            privileges.when(() -> OscarRoleObjectPrivilege.getPrivilegeProp("_eform.FAKE_ROLE")).thenReturn(rights);
            // With no login provider number the panel falls back to the session: provider "999998"
            // is passed as its own identity, the session role "doctor" as the role list.
            privileges.when(() -> OscarRoleObjectPrivilege.checkPrivilege(eq("999998"), eq(List.of("doctor")), eq(rights),
                    eq(SecurityInfoManager.READ))).thenReturn(granted);
            var panel = new NavBarDisplayDAO();

            assertThat(action.getInfo(bean, request, panel)).isTrue();

            List<String> listed = new ArrayList<>();
            for (int i = 0; i < panel.numItems(); i++) {
                listed.add(panel.getItem(i).getURL());
            }
            assertThat(listed).anyMatch(url -> url.contains("fdid=201"));
            if (granted) {
                assertThat(listed).hasSize(2).anyMatch(url -> url.contains("fdid=202"));
            } else {
                assertThat(listed).hasSize(1).noneMatch(url -> url.contains("fdid=202"));
            }
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "admin")
    @DisplayName("should use only the session roles when the fallback provider is missing or names a role")
    void shouldUseOnlySessionRoles_whenSessionProviderIsAbsentOrReserved(String provider) {
        request.getSession().setAttribute("user", provider);
        when(SpringUtils.getBean(SecurityInfoManager.class).isRoleGroup("admin")).thenReturn(true);
        var privileges = createAndRegisterMock(SecObjPrivilegeDao.class);
        var assigned = new SecObjPrivilege();
        assigned.setId(new SecObjPrivilegePrimaryKey("doctor", "_eform.CLINICAL"));
        assigned.setPrivilege("r");
        var unassigned = new SecObjPrivilege();
        unassigned.setId(new SecObjPrivilegePrimaryKey("admin", "_eform.RESTRICTED"));
        unassigned.setPrivilege("r");
        when(privileges.findByObjectNames(List.of("_eform.CLINICAL"))).thenReturn(List.of(assigned));
        when(privileges.findByObjectNames(List.of("_eform.RESTRICTED"))).thenReturn(List.of(unassigned));

        var action = spy(new EctDisplayEForm2Action());
        doReturn("eForms").when(action).getText(anyString());
        try (var forms = mockStatic(EFormUtil.class)) {
            forms.when(() -> EFormUtil.listEForms(EFormUtil.DATE, EFormUtil.CURRENT, "doctor"))
                    .thenReturn(new ArrayList<>());
            forms.when(() -> EFormUtil.listPatientEformsCurrent(101, true, 0, 100))
                    .thenReturn(List.of(storedForm(201, "FAKE clinical", "CLINICAL"),
                            storedForm(202, "FAKE restricted", "RESTRICTED")));
            var panel = new NavBarDisplayDAO();
            assertThat(action.getInfo(bean, request, panel)).isTrue();

            forms.verify(() -> EFormUtil.listEForms(EFormUtil.DATE, EFormUtil.CURRENT, "doctor"));
            assertThat(panel.numItems()).isEqualTo(1);
            assertThat(panel.getItem(0).getURL()).contains("fdid=201");
        }
    }

    @org.junit.jupiter.api.Test
    @DisplayName("should enforce per-provider NORIGHTS override for alphanumeric providerNo via explicit identity filtering")
    void shouldEnforceProviderNoRightsOverride_forAlphanumericProviderNo() {
        var security = SpringUtils.getBean(SecurityInfoManager.class);
        var privDao = createAndRegisterMock(SecObjPrivilegeDao.class);
        var doctorGrant = new SecObjPrivilege();
        doctorGrant.setId(new SecObjPrivilegePrimaryKey("doctor", "_eform.SECRET"));
        doctorGrant.setPrivilege("x");
        doctorGrant.setPriority(0);
        var alphaDeny = new SecObjPrivilege();
        alphaDeny.setId(new SecObjPrivilegePrimaryKey("HAR100", "_eform.SECRET"));
        alphaDeny.setPrivilege("o");
        alphaDeny.setPriority(0);
        when(privDao.findByObjectNames(List.of("_eform.SECRET"))).thenReturn(List.of(doctorGrant, alphaDeny));

        var user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("HAR100");
        var doctorRole = new io.github.carlos_emr.carlos.model.security.Secuserrole();
        doctorRole.setRoleName("doctor");
        when(security.hasPrivilege(eq(user), eq("_eform"), eq("r"), isNull())).thenReturn(true);
        when(security.getRoles(user)).thenReturn(List.of(doctorRole));
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);

        var action = spy(new EctDisplayEForm2Action());
        doReturn("eForms").when(action).getText(anyString());
        var open = storedForm(201, "FAKE open form", null);
        var secret = storedForm(202, "FAKE secret form", "SECRET");
        try (var forms = mockStatic(EFormUtil.class)) {
            forms.when(() -> EFormUtil.listEFormsForLogin(any(), eq(EFormUtil.DATE), eq(EFormUtil.CURRENT), isNull()))
                    .thenReturn(new ArrayList<>());
            forms.when(() -> EFormUtil.listPatientEformsCurrent(101, true, 0, 100)).thenReturn(List.of(open, secret));
            var panel = new NavBarDisplayDAO();
            assertThat(action.getInfo(bean, request, panel)).isTrue();
            assertThat(panel.numItems()).isEqualTo(1);
            assertThat(panel.getItem(0).getURL()).contains("fdid=201");

            // Allowed alphanumeric provider dr001 retains both open and secret forms.
            assertThat(EctDisplayEForm2Action.filterRoles(List.of(open, secret), "dr001", List.of("doctor")))
                    .hasSize(2);

            // The panel itself lists both forms for dr001: a provider number alone does not hide them.
            var allowed = mock(LoggedInInfo.class);
            when(allowed.getLoggedInProviderNo()).thenReturn("dr001");
            when(security.hasPrivilege(eq(allowed), eq("_eform"), eq("r"), isNull())).thenReturn(true);
            when(security.getRoles(allowed)).thenReturn(List.of(doctorRole));
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), allowed);
            var allowedPanel = new NavBarDisplayDAO();
            assertThat(action.getInfo(bean, request, allowedPanel)).isTrue();
            List<String> allowedUrls = new ArrayList<>();
            for (int i = 0; i < allowedPanel.numItems(); i++) {
                allowedUrls.add(allowedPanel.getItem(i).getURL());
            }
            assertThat(allowedUrls).hasSize(2)
                    .anyMatch(url -> url.contains("fdid=201"))
                    .anyMatch(url -> url.contains("fdid=202"));

            // Null LoggedInInfo falls back cleanly through getRoleNames when _eform privilege allows it.
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), null);
            when(security.hasPrivilege(isNull(), eq("_eform"), eq("r"), isNull())).thenReturn(true);
            var fallbackPanel = new NavBarDisplayDAO();
            assertThat(action.getInfo(bean, request, fallbackPanel)).isTrue();
            assertThat(fallbackPanel.numItems()).isEqualTo(2);

            // Without a login, an alphanumeric session provider keeps its own deny: the CSV form
            // could not tell "HAR100" from a role name and would let the doctor grant win.
            request.getSession().setAttribute("user", "HAR100");
            var deniedFallbackPanel = new NavBarDisplayDAO();
            assertThat(action.getInfo(bean, request, deniedFallbackPanel)).isTrue();
            assertThat(deniedFallbackPanel.numItems()).isEqualTo(1);
            assertThat(deniedFallbackPanel.getItem(0).getURL()).contains("fdid=201");
        }
    }

    @org.junit.jupiter.api.Test
    @DisplayName("should keep the CSV path only when the session holds no provider number")
    void shouldFilterWithoutLogin_bySessionProviderIdentity() {
        var privDao = createAndRegisterMock(SecObjPrivilegeDao.class);
        var doctorGrant = new SecObjPrivilege();
        doctorGrant.setId(new SecObjPrivilegePrimaryKey("doctor", "_eform.SECRET"));
        doctorGrant.setPrivilege("x");
        doctorGrant.setPriority(0);
        var alphaDeny = new SecObjPrivilege();
        alphaDeny.setId(new SecObjPrivilegePrimaryKey("dr001", "_eform.SECRET"));
        alphaDeny.setPrivilege("o");
        alphaDeny.setPriority(0);
        when(privDao.findByObjectNames(List.of("_eform.SECRET"))).thenReturn(List.of(doctorGrant, alphaDeny));
        var open = storedForm(201, "FAKE open form", null);
        var secret = storedForm(202, "FAKE secret form", "SECRET");

        assertThat(EctDisplayEForm2Action.filterRolesWithoutLogin(List.of(open, secret), "doctor,dr001", "dr001"))
                .containsExactly(open);
        assertThat(EctDisplayEForm2Action.filterRolesWithoutLogin(List.of(open, secret), "doctor, ,dr002", " dr002 "))
                .containsExactly(open, secret);
        assertThat(EctDisplayEForm2Action.filterRolesWithoutLogin(List.of(open, secret), "null,dr001", "dr001"))
                .containsExactly(open);
        assertThat(EctDisplayEForm2Action.filterRolesWithoutLogin(List.of(open, secret), "doctor", null))
                .containsExactly(open, secret);
        assertThat(EctDisplayEForm2Action.filterRolesWithoutLogin(List.of(open, secret), null, "dr002"))
                .containsExactly(open);
    }

    @org.junit.jupiter.api.Test
    @DisplayName("should filter showLatestFormOnly eForms using batched winning ids and fall back when batch returns null")
    void shouldFilterShowLatestFormOnly_usingBatchedIdsAndFallback() {
        var action = spy(new EctDisplayEForm2Action());
        doReturn("eForms").when(action).getText(anyString());
        var winning = storedForm(301, "FAKE latest", null);
        winning.setShowLatestFormOnly(true);
        var superseded = storedForm(302, "FAKE older", null);
        superseded.setShowLatestFormOnly(true);

        try (var forms = mockStatic(EFormUtil.class)) {
            forms.when(() -> EFormUtil.listEForms(EFormUtil.DATE, EFormUtil.CURRENT, ROLE_NAME))
                    .thenReturn(new ArrayList<>());
            forms.when(() -> EFormUtil.listPatientEformsCurrent(101, true, 0, 100))
                    .thenReturn(List.of(winning, superseded));
            forms.when(() -> EFormUtil.findLatestShowLatestFormOnlyIds(101))
                    .thenReturn(java.util.Set.of(301));

            var panel = new NavBarDisplayDAO();
            assertThat(action.getInfo(bean, request, panel)).isTrue();
            assertThat(panel.numItems()).isEqualTo(1);
            assertThat(panel.getItem(0).getURL()).contains("fdid=301");

            // Fallback path when findLatestShowLatestFormOnlyIds returns null
            forms.when(() -> EFormUtil.findLatestShowLatestFormOnlyIds(101)).thenReturn(null);
            forms.when(() -> EFormUtil.isLatestShowLatestFormOnlyPatientForm(301)).thenReturn(true);
            forms.when(() -> EFormUtil.isLatestShowLatestFormOnlyPatientForm(302)).thenReturn(false);

            var fallbackPanel = new NavBarDisplayDAO();
            assertThat(action.getInfo(bean, request, fallbackPanel)).isTrue();
            assertThat(fallbackPanel.numItems()).isEqualTo(1);
            assertThat(fallbackPanel.getItem(0).getURL()).contains("fdid=301");
        }
    }

    @org.junit.jupiter.api.Test
    @DisplayName("should cache role checks per roleType in legacy filterRoles")
    void shouldFilterRolesWithRoleTypeCache_inLegacyFilterRoles() {
        var openNull = storedForm(401, "FAKE null role", null);
        var openBlank = storedForm(402, "FAKE blank role", "");
        var allowedFirst = storedForm(403, "FAKE allowed 1", "ALLOW_ROLE");
        var allowedSecond = storedForm(404, "FAKE allowed 2", "ALLOW_ROLE");
        var denied = storedForm(405, "FAKE denied", "DENY_ROLE");
        var allowRights = new Vector<Object>(List.of(new Properties(), new Vector<String>(List.of("allow"))));
        var denyRights = new Vector<Object>(List.of(new Properties(), new Vector<String>(List.of("deny"))));

        try (var privileges = mockStatic(OscarRoleObjectPrivilege.class)) {
            privileges.when(() -> OscarRoleObjectPrivilege.getPrivilegeProp("_eform.ALLOW_ROLE")).thenReturn(allowRights);
            privileges.when(() -> OscarRoleObjectPrivilege.getPrivilegeProp("_eform.DENY_ROLE")).thenReturn(denyRights);
            privileges.when(() -> OscarRoleObjectPrivilege.checkPrivilege(ROLE_NAME, allowRights, SecurityInfoManager.READ))
                    .thenReturn(true);
            privileges.when(() -> OscarRoleObjectPrivilege.checkPrivilege(ROLE_NAME, denyRights, SecurityInfoManager.READ))
                    .thenReturn(false);

            List<EFormData> filtered = EctDisplayEForm2Action.filterRoles(
                    List.of(openNull, openBlank, allowedFirst, allowedSecond, denied), ROLE_NAME);
            assertThat(filtered).containsExactly(openNull, openBlank, allowedFirst, allowedSecond);
            privileges.verify(() -> OscarRoleObjectPrivilege.getPrivilegeProp("_eform.ALLOW_ROLE"), times(1));
        }
    }
}
