/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.login.tld;

import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.jsp.PageContext;
import jakarta.servlet.jsp.tagext.Tag;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The identity a {@code <security:oscarSec>} tag is decided for: the signed-in provider, read once,
 * and the roles the page names that the login still holds on this request (#6955), evaluated by
 * the real {@code OscarRoleObjectPrivilege} rules against stubbed {@code secObjPrivilege} rows.
 */
@org.junit.jupiter.api.Tag("unit")
class SecurityTagIdentityUnitTest extends CarlosUnitTestBase {
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private SecObjPrivilegeDao privileges;

    @BeforeEach
    void stubPrivilegeRows() {
        privileges = createAndRegisterMock(SecObjPrivilegeDao.class);
        rows(privilege("doctor", "_schedule", "r"));
    }

    private void rows(SecObjPrivilege... seeded) {
        // doAnswer: re-stubbing in a test must not invoke the earlier answer with a null argument.
        doAnswer(invocation -> {
            java.util.Collection<String> objects = invocation.getArgument(0);
            return Arrays.stream(seeded).filter(row -> objects.contains(row.getId().getObjectName())).toList();
        }).when(privileges).findByObjectNames(any());
    }

    private static SecObjPrivilege privilege(String role, String object, String right) {
        SecObjPrivilege row = new SecObjPrivilege();
        row.setId(new SecObjPrivilegePrimaryKey(role, object));
        row.setPrivilege(right);
        row.setPriority(0);
        return row;
    }

    private static Secuserrole role(String name) {
        Secuserrole role = new Secuserrole();
        role.setRoleName(name);
        return role;
    }

    private SecurityTag tag(String roleName) {
        var context = mock(PageContext.class);
        when(context.getRequest()).thenReturn(request);
        var tag = new SecurityTag();
        tag.setPageContext(context);
        tag.setRoleName(roleName);
        tag.setObjectName("_schedule");
        return tag;
    }

    private SecurityTag tag() {
        return tag(" ,Doctor,100,Inactive");
    }

    @Test
    void shouldSkipEvenAReversedTag_whenTheProviderIsAbsent() throws Exception {
        var tag = tag();
        tag.setReverse(true);
        assertThat(tag.doStartTag()).isEqualTo(Tag.SKIP_BODY);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
        assertThat(tag.doStartTag()).isEqualTo(Tag.SKIP_BODY);
    }

    @Test
    void shouldUseTheValidatedProviderIdentity_whenReadingRolesForTheTag() throws Exception {
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("100", (String) null);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        var manager = createAndRegisterMock(SecurityInfoManager.class);
        when(manager.getRoles(actor)).thenReturn(List.of(role("doctor"), new Secuserrole()));

        assertThat(tag().doStartTag()).isEqualTo(Tag.EVAL_BODY_INCLUDE);
        verify(actor).getLoggedInProviderNo();
    }

    @Test
    void shouldDiscardCachedRoles_whenTheProviderChangesOnTheRequest() throws Exception {
        var first = mock(LoggedInInfo.class);
        var second = mock(LoggedInInfo.class);
        when(first.getLoggedInProviderNo()).thenReturn("100");
        when(second.getLoggedInProviderNo()).thenReturn("200");
        var manager = createAndRegisterMock(SecurityInfoManager.class);
        when(manager.getRoles(first)).thenReturn(List.of(role("doctor")));
        when(manager.getRoles(second)).thenReturn(List.of());
        var tag = tag();

        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), first);
        assertThat(tag.doStartTag()).isEqualTo(Tag.EVAL_BODY_INCLUDE);
        assertThat(tag.doStartTag()).isEqualTo(Tag.EVAL_BODY_INCLUDE);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), second);
        assertThat(tag.doStartTag()).isEqualTo(Tag.SKIP_BODY);

        verify(manager).getRoles(first);
        verify(manager).getRoles(second);
    }

    @Test
    void shouldIgnoreAHeldRole_whenThePageDoesNotNameIt() throws Exception {
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("100");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        var manager = createAndRegisterMock(SecurityInfoManager.class);
        when(manager.getRoles(actor)).thenReturn(List.of(role("doctor"), role("receptionist")));

        assertThat(tag("receptionist,100").doStartTag()).isEqualTo(Tag.SKIP_BODY);
        assertThat(tag("Receptionist, DOCTOR ,100").doStartTag()).isEqualTo(Tag.EVAL_BODY_INCLUDE);
    }

    @Test
    void shouldApplyTheProvidersOwnLock_whenThePageLeavesTheProviderNumberOut() throws Exception {
        rows(privilege("doctor", "_schedule", "r"), privilege("100", "_schedule", "o"));
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("100");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        var manager = createAndRegisterMock(SecurityInfoManager.class);
        when(manager.getRoles(actor)).thenReturn(List.of(role("doctor")));

        assertThat(tag("doctor").doStartTag()).isEqualTo(Tag.SKIP_BODY);
    }
}
