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
package io.github.carlos_emr.carlos.demographic.cdsexport.web;

import io.github.carlos_emr.carlos.demographic.cdsexport.assembler.CdsExportViewModelAssembler;
import java.util.Set;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

/** GET page composition never performs export source work. */
@Component("viewCdsExport2Action")
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ViewCdsExport2Action extends ActionSupport {
    private final transient ExportPatientSets sets;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient CdsExportWebService web;
    private final transient CdsExportViewModelAssembler assembler;

    public ViewCdsExport2Action(
            CdsExportWebService web,
            CdsExportViewModelAssembler assembler,
            SecurityInfoManager securityInfoManager, ExportPatientSets sets) {
        this.sets = sets;
        this.web = web;
        this.assembler = assembler;
        this.securityInfoManager = securityInfoManager;
    }

    @Override
    public String execute() throws Exception {
        var request = ServletActionContext.getRequest();
        var response = ServletActionContext.getResponse();
        if (!Set.of("GET", "HEAD").contains(request.getMethod())) {
            response.setHeader("Allow", "GET, HEAD");
            response.sendError(jakarta.servlet.http.HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        var actor = web.authorize(request, securityInfoManager);
        web.parameters(request, Set.of("runId"), true);
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        var clinic = assembler.clinic();
        if (clinic != null && clinic.managed()) {
            request.setAttribute("managed", true);
            request.setAttribute("mayConfigure", securityInfoManager.hasPrivilege(actor, "_admin", "w", (String) null));
            var policy = clinic.current();
            if (policy != null) {
                request.setAttribute("hasCertificate", !policy.certificate().isEmpty());
                request.setAttribute("allowUnprotected", policy.allowUnprotected());
                request.setAttribute("recipientName", policy.recipient());
            }
        }
        request.setAttribute("patientSets", sets.names());
        request.setAttribute("model", assembler.assemble(actor));
        return SUCCESS;
    }
}
