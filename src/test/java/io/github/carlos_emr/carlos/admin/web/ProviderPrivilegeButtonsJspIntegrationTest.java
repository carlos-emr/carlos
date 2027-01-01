/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.admin.web;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjectNameDao;
import io.github.carlos_emr.carlos.commn.dao.SecPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Render the production JSP's action cell with a protected role, a protected grant and both together. */
@Tag("integration")
class ProviderPrivilegeButtonsJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/admin/providerPrivilege.jsp";

    @Test
    void shouldProtectOnlyBootstrapRow_whenSuperAdminEditsPrivileges(@TempDir Path directory) throws Exception {
        SecRole adminRole = new SecRole();
        adminRole.setName("admin");
        SecRole doctorRole = new SecRole();
        doctorRole.setName("doctor");

        SecRoleDao roleDao = mock(SecRoleDao.class);
        when(roleDao.findAllOrderByRole()).thenReturn(List.of(adminRole, doctorRole));
        SecPrivilegeDao privilegeDao = mock(SecPrivilegeDao.class);
        when(privilegeDao.findAll()).thenReturn(List.of());
        SecObjectNameDao objectDao = mock(SecObjectNameDao.class);
        when(objectDao.findAll()).thenReturn(List.of());
        when(objectDao.findDistinctObjectNames()).thenReturn(List.of());
        ProviderDataDao providerDao = mock(ProviderDataDao.class);
        when(providerDao.findAllOrderByLastName()).thenReturn(List.of());
        SecObjPrivilegeDao grantDao = mock(SecObjPrivilegeDao.class);

        UserAdminTargetValidator validator = mock(UserAdminTargetValidator.class);
        when(validator.isFullAdmin(any())).thenReturn(true);
        when(validator.isSiteScoped(any())).thenReturn(false);
        when(validator.isPrivilegedRoleGroup("admin")).thenReturn(true);
        when(validator.isProtectedSecurityObject("_admin")).thenReturn(true);
        when(validator.assignableRoleNames(any())).thenReturn(List.of("doctor"));
        when(validator.filterAdministrableProviderNos(any(), any())).thenReturn(java.util.Set.of());

        ProviderPrivilegeViewModelAssembler assembler = new ProviderPrivilegeViewModelAssembler(
                roleDao, privilegeDao, objectDao, providerDao, grantDao, validator);
        LoggedInInfo actor = new LoggedInInfo();

        try (var server = JspRenderServer.builder(directory).jsp(PAGE).start()) {
            for (boolean superAdmin : new boolean[]{false, true}) {
                when(validator.isSuperAdmin(any())).thenReturn(superAdmin);
                for (String role : new String[]{"doctor", "admin"}) {
                    for (String object : new String[]{"_billing", "_admin"}) {
                        SecObjPrivilege grant = new SecObjPrivilege();
                        grant.setId(new SecObjPrivilegePrimaryKey(role, object));
                        grant.setPrivilege("r");
                        grant.setPriority(0);
                        when(grantDao.findByRoleUserGroup("%")).thenReturn(List.of(grant));

                        ProviderPrivilegeViewModel view = assembler.assemble(actor, "");
                        var result = server.request(PAGE)
                                .render(request -> request.setAttribute("page", view))
                                .assertOk().document();
                        boolean editable = ("doctor".equals(role) && "_billing".equals(object))
                                || (superAdmin && ("doctor".equals(role) || "_billing".equals(object)));
                        assertThat(result.select("#tblpp tbody input[type=submit]"))
                                .as("%s %s %s", superAdmin, role, object)
                                .hasSize(editable ? 2 : 0);
                    }
                }
            }
        }
    }
}
