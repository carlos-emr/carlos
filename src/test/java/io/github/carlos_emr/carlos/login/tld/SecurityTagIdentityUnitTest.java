/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.login.tld;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.jsp.PageContext;
import jakarta.servlet.jsp.tagext.Tag;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@org.junit.jupiter.api.Tag("unit")
class SecurityTagIdentityUnitTest extends CarlosUnitTestBase {
    private final MockHttpServletRequest request = new MockHttpServletRequest();

    private SecurityTag tag() {
        var context = mock(PageContext.class);
        when(context.getRequest()).thenReturn(request);
        var tag = new SecurityTag();
        tag.setPageContext(context);
        tag.setRoleName(" ,Doctor,100,Inactive");
        tag.setObjectName("_schedule");
        return tag;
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
        var doctor = new Secuserrole();
        doctor.setRoleName("doctor");
        when(manager.getRoles(actor)).thenReturn(List.of(doctor, new Secuserrole()));
        try (var privileges = mockStatic(OscarRoleObjectPrivilege.class)) {
            privileges.when(() -> OscarRoleObjectPrivilege.hasPrivilegeForAnyObject("Doctor,100", "_schedule", "r"))
                    .thenReturn(true);
            assertThat(tag().doStartTag()).isEqualTo(Tag.EVAL_BODY_INCLUDE);
        }
        verify(actor).getLoggedInProviderNo();
    }

    @Test
    void shouldDiscardCachedRoles_whenTheProviderChangesOnTheRequest() throws Exception {
        var first = mock(LoggedInInfo.class);
        var second = mock(LoggedInInfo.class);
        when(first.getLoggedInProviderNo()).thenReturn("100");
        when(second.getLoggedInProviderNo()).thenReturn("200");
        var manager = createAndRegisterMock(SecurityInfoManager.class);
        var doctor = new Secuserrole();
        doctor.setRoleName("doctor");
        when(manager.getRoles(first)).thenReturn(List.of(doctor));
        when(manager.getRoles(second)).thenReturn(List.of());
        var tag = tag();
        try (var privileges = mockStatic(OscarRoleObjectPrivilege.class)) {
            privileges.when(() -> OscarRoleObjectPrivilege.hasPrivilegeForAnyObject("Doctor,100", "_schedule", "r"))
                    .thenReturn(true);
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), first);
            assertThat(tag.doStartTag()).isEqualTo(Tag.EVAL_BODY_INCLUDE);
            assertThat(tag.doStartTag()).isEqualTo(Tag.EVAL_BODY_INCLUDE);
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), second);
            assertThat(tag.doStartTag()).isEqualTo(Tag.SKIP_BODY);
        }
        verify(manager).getRoles(first);
        verify(manager).getRoles(second);
    }
}
