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
package io.github.carlos_emr.carlos.login.tld;

import java.util.Collection;
import java.util.List;

import jakarta.servlet.jsp.PageContext;
import static jakarta.servlet.jsp.tagext.Tag.EVAL_BODY_INCLUDE;
import static jakarta.servlet.jsp.tagext.Tag.SKIP_BODY;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link SecurityTag} ({@code <security:oscarSec>}) verifying live active DB role
 * resolution via {@link SecurityInfoManager}, immediate mid-session role revocation enforcement,
 * multi-object row isolation, canonical patient-ID suffix validation, and legacy {@code _all}/{@code _principal}
 * {@code or}/{@code ow} policy queries.
 *
 * @since 2026-12-05
 */
@DisplayName("SecurityTag Live Role Resolution and Enforcement Tests")
@Tag("unit")
@Tag("fast")
@Tag("security")
class SecurityTagUnitTest extends CarlosUnitTestBase {

    private static final String PROVIDER_NO = "999998";

    private SecObjPrivilegeDao mockPrivilegeDao;
    private SecurityInfoManager mockSecurityInfoManager;
    private MockHttpServletRequest request;
    private PageContext pageContext;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        mockPrivilegeDao = createAndRegisterMock(SecObjPrivilegeDao.class);
        mockSecurityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        when(mockPrivilegeDao.findByObjectNames(any())).thenReturn(List.of());

        request = new MockHttpServletRequest();
        request.getSession().setAttribute("userrole", "doctor,admin");
        request.getSession().setAttribute("user", PROVIDER_NO);

        loggedInInfo = new LoggedInInfo();
        Provider provider = new Provider();
        provider.setProviderNo(PROVIDER_NO);
        loggedInInfo.setLoggedInProvider(provider);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);

        pageContext = mock(PageContext.class);
        when(pageContext.getRequest()).thenReturn(request);
    }

    private static Secuserrole activeRole(String roleName) {
        Secuserrole role = new Secuserrole();
        role.setProviderNo(PROVIDER_NO);
        role.setRoleName(roleName);
        role.setActiveyn(1);
        return role;
    }

    private static SecObjPrivilege privilege(String roleUserGroup, String objectName, String privilege, int priority) {
        SecObjPrivilege sop = new SecObjPrivilege();
        sop.setId(new SecObjPrivilegePrimaryKey(roleUserGroup, objectName));
        sop.setPrivilege(privilege);
        sop.setPriority(priority);
        return sop;
    }

    private SecurityTag createTag(String roleName, String objectName, String rights, boolean reverse) {
        SecurityTag tag = new SecurityTag();
        tag.setPageContext(pageContext);
        tag.setRoleName(roleName);
        tag.setObjectName(objectName);
        tag.setRights(rights);
        tag.setReverse(reverse);
        return tag;
    }

    @Test
    @DisplayName("should deny immediately when admin role is revoked in DB despite stale session userrole")
    void shouldDenyImmediately_whenRoleRevokedDespiteStaleSessionAttribute() throws Exception {
        when(mockPrivilegeDao.findByObjectNames(any()))
                .thenReturn(List.of(privilege("admin", "_admin", "x", 0)));
        // Session still claims "doctor,admin", but live DB roles are empty after revocation.
        when(mockSecurityInfoManager.getRoles(loggedInInfo)).thenReturn(List.of());

        SecurityTag normalTag = createTag("doctor,admin," + PROVIDER_NO, "_admin", "r", false);
        SecurityTag reverseTag = createTag("doctor,admin," + PROVIDER_NO, "_admin", "r", true);

        assertThat(normalTag.doStartTag()).isEqualTo(SKIP_BODY);
        assertThat(reverseTag.doStartTag()).isEqualTo(EVAL_BODY_INCLUDE);
    }

    @Test
    @DisplayName("should grant access when a role the page names is live and holds the requested privilege")
    void shouldGrantAccess_whenLiveActiveRoleHoldsPrivilege() throws Exception {
        when(mockPrivilegeDao.findByObjectNames(any()))
                .thenReturn(List.of(privilege("admin", "_admin", "x", 0)));
        when(mockSecurityInfoManager.getRoles(loggedInInfo)).thenReturn(List.of(activeRole("admin")));

        assertThat(createTag("stale_role,Admin," + PROVIDER_NO, "_admin", "w", false).doStartTag())
                .isEqualTo(EVAL_BODY_INCLUDE);
        // A live role the page does not name (one granted after the session's login) does not
        // take part (#6955).
        assertThat(createTag("stale_role," + PROVIDER_NO, "_admin", "w", false).doStartTag())
                .isEqualTo(SKIP_BODY);
    }

    @Test
    @DisplayName("should fail closed when LoggedInInfo is missing from session")
    void shouldFailClosed_whenLoggedInInfoMissingFromSession() throws Exception {
        request.getSession().removeAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY");
        when(mockPrivilegeDao.findByObjectNames(any()))
                .thenReturn(List.of(privilege("admin", "_admin", "x", 0)));

        SecurityTag tag = createTag("admin," + PROVIDER_NO, "_admin", "r", false);

        assertThat(tag.doStartTag()).isEqualTo(SKIP_BODY);
    }

    @Test
    @DisplayName("should enforce per-provider priority-0 NORIGHTS and _all NORIGHTS in SecurityTag")
    void shouldEnforceNoRights_forPerProviderAndAllRows() throws Exception {
        when(mockSecurityInfoManager.getRoles(loggedInInfo)).thenReturn(List.of(activeRole("doctor")));
        when(mockPrivilegeDao.findByObjectNames(any())).thenReturn(List.of(
                privilege("doctor", "_tickler", "x", 0),
                privilege(PROVIDER_NO, "_tickler", "o", 0)));

        assertThat(createTag("doctor," + PROVIDER_NO, "_tickler", "r", false).doStartTag())
                .isEqualTo(SKIP_BODY);

        when(mockPrivilegeDao.findByObjectNames(any())).thenReturn(List.of(
                privilege("doctor", "_tickler", "x", 0),
                privilege("_all", "_tickler", "o", 0)));

        assertThat(createTag("doctor," + PROVIDER_NO, "_tickler", "r", false).doStartTag())
                .isEqualTo(SKIP_BODY);
    }

    @Test
    @DisplayName("should preserve multi-object independence when doctor holds _report x and _admin.reporting o")
    void shouldPreserveMultiObjectIndependence_forDoctorOnReportAndAdminReporting() throws Exception {
        when(mockSecurityInfoManager.getRoles(loggedInInfo)).thenReturn(List.of(activeRole("doctor")));
        when(mockPrivilegeDao.findByObjectNames(any())).thenReturn(List.of(
                privilege("doctor", "_admin.reporting", "o", 0),
                privilege("doctor", "_report", "x", 0)));

        SecurityTag tag = createTag("doctor," + PROVIDER_NO, "_report,_admin.reporting,_admin", "r", false);

        assertThat(tag.doStartTag()).isEqualTo(EVAL_BODY_INCLUDE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_demographic$00123", "_demographic$+123", "_demographic$0", "_demographic$-1", "_demographic$ 123", "_demographic$123 "})
    @DisplayName("should reject non-canonical patient suffixes in patient-scoped object names")
    void shouldRejectNonCanonicalPatientSuffix_inObjectName(String objectName) throws Exception {
        when(mockSecurityInfoManager.getRoles(loggedInInfo)).thenReturn(List.of(activeRole("doctor")));
        when(mockPrivilegeDao.findByObjectNames(any()))
                .thenReturn(List.of(privilege("doctor", "_demographic", "x", 0)));

        SecurityTag tag = createTag("doctor," + PROVIDER_NO, objectName, "r", false);

        assertThat(tag.doStartTag()).isEqualTo(SKIP_BODY);
    }

    @Test
    @DisplayName("should evaluate synthetic _all rights=or and _principal rights=ow without matching plain r/w")
    void shouldEvaluateSyntheticPseudoRoles_withoutMatchingPlainRights() throws Exception {
        when(mockPrivilegeDao.findByObjectNames(any()))
                .thenReturn(List.of(privilege("_all", "_eChart$42", "|or|", 0)));
        assertThat(createTag("_all", "_eChart$42", "or", false).doStartTag()).isEqualTo(EVAL_BODY_INCLUDE);

        when(mockPrivilegeDao.findByObjectNames(any()))
                .thenReturn(List.of(privilege("_all", "_eChart$42", "r", 0)));
        assertThat(createTag("_all", "_eChart$42", "or", false).doStartTag()).isEqualTo(SKIP_BODY);

        when(mockPrivilegeDao.findByObjectNames(any()))
                .thenReturn(List.of(privilege("_principal", "_eChart", "|ow|", 0)));
        assertThat(createTag("_principal", "_eChart", "ow", false).doStartTag()).isEqualTo(EVAL_BODY_INCLUDE);

        when(mockPrivilegeDao.findByObjectNames(any()))
                .thenReturn(List.of(privilege("_principal", "_eChart", "w", 0)));
        assertThat(createTag("_principal", "_eChart", "ow", false).doStartTag()).isEqualTo(SKIP_BODY);
    }

    @Test
    @DisplayName("should fail closed on rights=o when patient suffix is non-canonical or LoggedInInfo is missing")
    void shouldFailClosedOnNoRightsCheck_whenPatientSuffixMalformedOrSessionMissing() throws Exception {
        when(mockSecurityInfoManager.getRoles(loggedInInfo)).thenReturn(List.of(activeRole("doctor")));

        // Malformed patient ID on rights="o": triggers lockout redirect (reverse=false) and skips body (reverse=true).
        assertThat(createTag("doctor," + PROVIDER_NO, "_eChart$00123", "o", false).doStartTag())
                .isEqualTo(EVAL_BODY_INCLUDE);
        assertThat(createTag("doctor," + PROVIDER_NO, "_eChart$+123", "o", true).doStartTag())
                .isEqualTo(SKIP_BODY);

        // Missing LoggedInInfo on rights="o": also fails closed for both reverse modes.
        request.getSession().removeAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY");
        assertThat(createTag("doctor," + PROVIDER_NO, "_eChart$42", "o", false).doStartTag())
                .isEqualTo(EVAL_BODY_INCLUDE);
        assertThat(createTag("doctor," + PROVIDER_NO, "_formMentalHealth", "o", true).doStartTag())
                .isEqualTo(SKIP_BODY);
    }

    @Test
    @DisplayName("should cache active roles per HTTP request and re-query on the next request")
    void shouldCacheActiveRolesPerHttpRequest_andRequeryOnNextRequest() throws Exception {
        when(mockPrivilegeDao.findByObjectNames(any()))
                .thenReturn(List.of(privilege("admin", "_admin", "x", 0)));
        when(mockSecurityInfoManager.getRoles(loggedInInfo)).thenReturn(List.of(activeRole("admin")));

        when(mockSecurityInfoManager.isRoleGroup(PROVIDER_NO)).thenReturn(false, true);

        // Three tags within the same HTTP request should only issue ONE SecurityInfoManager.getRoles() call.
        assertThat(createTag("admin," + PROVIDER_NO, "_admin", "r", false).doStartTag()).isEqualTo(EVAL_BODY_INCLUDE);
        assertThat(createTag("admin," + PROVIDER_NO, "_admin", "w", false).doStartTag()).isEqualTo(EVAL_BODY_INCLUDE);
        assertThat(createTag("admin," + PROVIDER_NO, "_admin", "r", false).doStartTag()).isEqualTo(EVAL_BODY_INCLUDE);
        org.mockito.Mockito.verify(mockSecurityInfoManager, org.mockito.Mockito.times(1)).getRoles(loggedInInfo);

        org.mockito.Mockito.verify(mockSecurityInfoManager).isRoleGroup(PROVIDER_NO);

        // Next HTTP request (sharing the same HttpSession) immediately picks up mid-session role revocation.
        when(mockSecurityInfoManager.getRoles(loggedInInfo)).thenReturn(List.of());
        org.springframework.mock.web.MockHttpServletRequest nextRequest = new org.springframework.mock.web.MockHttpServletRequest();
        nextRequest.setSession(request.getSession());
        org.springframework.mock.web.MockPageContext nextPageContext =
                new org.springframework.mock.web.MockPageContext(new org.springframework.mock.web.MockServletContext(), nextRequest);
        SecurityTag nextTag = new SecurityTag();
        nextTag.setPageContext(nextPageContext);
        nextTag.setRoleName("admin," + PROVIDER_NO);
        nextTag.setObjectName("_admin");
        nextTag.setRights("r");
        when(mockPrivilegeDao.findByObjectNames(any()))
                .thenReturn(List.of(privilege("admin", "_admin", "x", 0), privilege(PROVIDER_NO, "_admin", "x", 0)));
        assertThat(nextTag.doStartTag()).isEqualTo(SKIP_BODY);
        org.mockito.Mockito.verify(mockSecurityInfoManager, org.mockito.Mockito.times(2)).getRoles(loggedInInfo);
        org.mockito.Mockito.verify(mockSecurityInfoManager, org.mockito.Mockito.times(2)).isRoleGroup(PROVIDER_NO);
    }

    @Test
    @DisplayName("should fail closed when Spring ApplicationContext is active and SecurityInfoManager cannot be resolved")
    void shouldFailClosed_whenSpringApplicationContextActiveAndSecurityInfoManagerUnavailable() throws Exception {
        when(mockPrivilegeDao.findByObjectNames(any()))
                .thenReturn(List.of(privilege("admin", "_admin", "x", 0)));
        org.springframework.context.ApplicationContext appCtx = org.mockito.Mockito.mock(org.springframework.context.ApplicationContext.class);
        springUtilsMock.when(io.github.carlos_emr.carlos.utility.SpringUtils::getBeanFactory).thenReturn(appCtx);
        springUtilsMock.when(() -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(SecurityInfoManager.class))
                .thenThrow(new org.springframework.beans.factory.NoSuchBeanDefinitionException(SecurityInfoManager.class));

        assertThat(createTag("admin," + PROVIDER_NO, "_admin", "r", false).doStartTag()).isEqualTo(SKIP_BODY);
        assertThat(createTag("admin," + PROVIDER_NO, "_admin", "o", false).doStartTag()).isEqualTo(EVAL_BODY_INCLUDE);
    }
}
