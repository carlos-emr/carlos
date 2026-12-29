/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import java.io.IOException;

import jakarta.servlet.ServletException;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.ServiceSpecialistsDao;
import io.github.carlos_emr.carlos.commn.model.ServiceSpecialists;
import io.github.carlos_emr.carlos.commn.model.ServiceSpecialistsPK;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

@PageController
public class EctConDisplayServiceController extends PageSupport {
    private final ServiceSpecialistsDao dao;

    public EctConDisplayServiceController(ServiceSpecialistsDao dao) {
        this.dao = dao;
    }

    @PostMapping("/encounter/UpdateServiceSpecialists")
    @RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/ShowAllServices.jsp")
    public String execute(@ModelAttribute EctConDisplayServiceForm form)
            throws ServletException, IOException {

        String serviceId = form.getServiceId();
        String specialists[] = form.getSpecialists();
        MiscUtils.getLogger().debug("service id ".concat(String.valueOf(String.valueOf(serviceId))));
        MiscUtils.getLogger().debug("num specs".concat(String.valueOf(specialists.length)));

        for (ServiceSpecialists s : dao.findByServiceId(Integer.parseInt(serviceId))) {
            dao.remove(s.getId());
        }
        for (String specialist : specialists) {
            ServiceSpecialists ss = new ServiceSpecialists();
            ss.setId(new ServiceSpecialistsPK(Integer.parseInt(serviceId), Integer.parseInt(specialist)));
            dao.persist(ss);
        }

        return SUCCESS;
    }
}
