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


package io.github.carlos_emr.carlos.facility;

import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.commn.dao.FacilityDao;
import io.github.carlos_emr.carlos.commn.dto.FacilityFormDto;
import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.WebUtils;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;

/**
 * Administration &gt; Manage Facilities ({@code /FacilityManager}): lists the facilities and edits,
 * adds, saves or disables one, dispatching on the {@code method} parameter.
 *
 * <p>Facilities are clinic-wide settings. Every dispatch needs a session with {@code _admin}
 * rights, the object the Administration menu entry is shown for: read for the list and the forms,
 * write for {@code save} and {@code delete}. Those two writes come only as the forms' POST; a GET
 * or HEAD naming one is answered 405 before any rights lookup or facility read.</p>
 */
public class FacilityManager2Action extends ActionSupport {
    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();

    private final transient FacilityDao facilityDao;
    private final transient SecurityInfoManager securityInfoManager;

    private static final String FORWARD_EDIT = "edit";
    private static final String FORWARD_LIST = "list";
    private static final String BEAN_FACILITIES = "facilities";
    private static final String ADMIN_ACCESS_REQUIRED = "missing required sec object (_admin)";

    /** Struts builds this action through its no-argument constructor. */
    public FacilityManager2Action() {
        this(SpringUtils.getBean(FacilityDao.class), SpringUtils.getBean(SecurityInfoManager.class));
    }

    FacilityManager2Action(FacilityDao facilityDao, SecurityInfoManager securityInfoManager) {
        this.facilityDao = facilityDao;
        this.securityInfoManager = securityInfoManager;
    }

    @Override
    public String execute() {
        String method = request.getParameter("method");
        boolean write = "save".equals(method) || "delete".equals(method);
        // A replayed or cross-site GET must not write; refused before any rights lookup.
        if (write && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        // Checked here, not left to LoginFilter or the menu: an anonymous request (null session) fails it too.
        String right = write ? SecurityInfoManager.WRITE : SecurityInfoManager.READ;
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_admin", right, null)) {
            throw new SecurityException(ADMIN_ACCESS_REQUIRED);
        }
        if ("edit".equals(method)) {
            return edit();
        } else if ("delete".equals(method)) {
            return delete();
        } else if ("add".equals(method)) {
            return add();
        } else if ("save".equals(method)) {
            return save();
        }
        return list();
    }

    public String list() {
        List<Facility> facilities = facilityDao.findAll(true);
        request.setAttribute(BEAN_FACILITIES, facilities);

        return FORWARD_LIST;
    }

    public String edit() {
        String id = request.getParameter("id");
        Facility facility = facilityDao.find(Integer.valueOf(id));
        if (facility == null) {
            return list();
        }

        this.setFacility(FacilityFormDto.from(facility));

        request.setAttribute("id", facility.getId());
        request.setAttribute("orgId", facility.getOrgId());
        request.setAttribute("sectorId", facility.getSectorId());

        return FORWARD_EDIT;
    }

    public String delete() {
        String id = request.getParameter("id");
        Facility facility = facilityDao.find(Integer.valueOf(id));
        if (facility != null) {
            facility.setDisabled(true);
            facilityDao.merge(facility);
        }

        return list();
    }

    public String add() {
        Facility facility = new Facility("", "");
        this.setFacility(FacilityFormDto.from(facility));

        return FORWARD_EDIT;
    }

    public String save() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException(ADMIN_ACCESS_REQUIRED);
        }

        FacilityFormDto dto = this.getFacility();
        if (dto == null) {
            dto = new FacilityFormDto();
        }

        Integer targetId = dto.getId();
        if (targetId == null) {
            String rawId = request.getParameter("id");
            if (rawId != null && !rawId.isBlank()) {
                try {
                    targetId = Integer.valueOf(rawId.trim());
                } catch (NumberFormatException e) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    return NONE;
                }
            }
        }
        boolean isUpdate = targetId != null && targetId > 0;
        Facility facility;
        if (isUpdate) {
            facility = facilityDao.find(targetId);
            if (facility == null) {
                return list();
            }
        } else {
            facility = new Facility();
        }

        var phones = new PhoneColumnForm(request, "Facility", null);
        phones.add("contactPhone", "facility.contactPhone", "appointment.addappointment.msgPhone",
                facility.getContactPhone(), facility::setContactPhone, () -> facility.contactPhoneAsNumber().stored());
        var checked = phones.check();
        if (checked.refused()) return phones.refuse(checked, response);

        facility.setName(dto.getName());
        facility.setDescription(dto.getDescription());
        if (dto.getContactName() != null) {
            facility.setContactName(dto.getContactName());
        }
        if (dto.getContactEmail() != null) {
            facility.setContactEmail(dto.getContactEmail());
        }
        facility.setOrgId(dto.getOrgId());
        facility.setSectorId(dto.getSectorId());
        facility.setRxInteractionWarningLevel(dto.getRxInteractionWarningLevel());
        if (!isUpdate || request.getParameter("facility.hic") != null) {
            facility.setHic(WebUtils.isChecked(request, "facility.hic"));
        }
        if (!isUpdate || request.getParameter("facility.enableHealthNumberRegistry") != null) {
            facility.setEnableHealthNumberRegistry(WebUtils.isChecked(request, "facility.enableHealthNumberRegistry"));
        }
        facility.setEnableDigitalSignatures(WebUtils.isChecked(request, "facility.enableDigitalSignatures"));

        phones.save(checked, () -> {
            if (isUpdate) facilityDao.merge(facility);
            else facilityDao.persist(facility);
        }, facility::getId);

        // if we just updated our current facility, refresh local cached data in the session / thread local variable
        if (loggedInInfo.getCurrentFacility() != null
                && loggedInInfo.getCurrentFacility().getId() != null
                && loggedInInfo.getCurrentFacility().getId().intValue() == facility.getId().intValue()) {
            // nosemgrep: tainted-session-from-http-request -- facility fields from admin form, persisted/merged to DB above; execute() requires POST and _admin write
            request.getSession().setAttribute(SessionConstants.CURRENT_FACILITY, facility); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): admin-persisted facility entity (DAO-sourced); _admin write hasPrivilege checked in execute()
            loggedInInfo.setCurrentFacility(facility);
        }
        addActionMessage(getText("facility.saved", facility.getName()));
        request.setAttribute("id", facility.getId());

        return list();
    }

    private FacilityFormDto facility = new FacilityFormDto();

    @StrutsParameter(depth = 1)
    public FacilityFormDto getFacility() {
        return facility;
    }

    @StrutsParameter
    public void setFacility(FacilityFormDto facility) {
        this.facility = facility;
    }
}
