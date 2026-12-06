/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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


package io.github.carlos_emr.carlos.commn.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dto.ClinicFormDto;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

public class ClinicManage2Action extends ActionSupport {
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();


    private ClinicDAO clinicDAO = SpringUtils.getBean(ClinicDAO.class);

    @Override
    public String execute() throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }

        if ("update".equals(request.getParameter("method"))) {
            if (!"POST".equals(request.getMethod())) {
                response.setHeader("Allow", "POST");
                response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                return NONE;
            }
            return update();
        }
        return view();
    }

    public String view() {
        Clinic clinic = clinicDAO.getClinic();

        this.setClinic(ClinicFormDto.from(clinic));
        request.setAttribute("clinicForm", clinic);
        return SUCCESS;
    }

    public String update() {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        ClinicFormDto dto = this.getClinic();
        if (dto == null) {
            dto = new ClinicFormDto();
        }
        Clinic entity = clinicDAO.getClinic();
        if (entity == null) {
            entity = new Clinic();
        }
        entity.setClinicName(dto.getClinicName());
        entity.setClinicAddress(dto.getClinicAddress());
        entity.setClinicCity(dto.getClinicCity());
        entity.setClinicPostal(dto.getClinicPostal());
        entity.setClinicPhone(dto.getClinicPhone());
        entity.setClinicFax(dto.getClinicFax());
        entity.setClinicLocationCode(dto.getClinicLocationCode());
        entity.setClinicProvince(dto.getClinicProvince());
        entity.setClinicDelimPhone(dto.getClinicDelimPhone());
        entity.setClinicDelimFax(dto.getClinicDelimFax());
        if ("A".equals(dto.getStatus()) || "I".equals(dto.getStatus())) {
            entity.setStatus(dto.getStatus());
        }
        clinicDAO.save(entity);
        this.setClinic(ClinicFormDto.from(entity));
        request.setAttribute("clinicForm", entity);

        return SUCCESS;
    }

    private ClinicFormDto clinic = new ClinicFormDto();

    @StrutsParameter(depth = 1)
    public ClinicFormDto getClinic() {
        return clinic;
    }

    @StrutsParameter
    public void setClinic(ClinicFormDto clinic) {
        this.clinic = clinic;
    }
}
