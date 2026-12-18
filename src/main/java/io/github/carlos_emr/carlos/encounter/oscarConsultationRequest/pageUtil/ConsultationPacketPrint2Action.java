/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * Clean-room Struts 7 MVC action for {@code encounter/oscarConsultationRequest/printPdf2}.
 *
 * <p>Enforces {@code _con} READ privilege and stored patient record ownership via
 * {@link ConsultationRequestDao} before delegating combined packet rendering to
 * {@link ConsultationPacketAssemblerService}.</p>
 *
 * @since 2026-12-18
 */
public final class ConsultationPacketPrint2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    private final SecurityInfoManager securityInfoManager;
    private final ConsultationRequestDao consultationRequestDao;
    private final ConsultationPacketAssemblerService assemblerService;

    public ConsultationPacketPrint2Action() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(ConsultationRequestDao.class),
                new ConsultationPacketAssemblerService(
                        SpringUtils.getBean(ConsultationManager.class),
                        SpringUtils.getBean(AttachmentOwnershipService.class),
                        SpringUtils.getBean(FaxManager.class),
                        SpringUtils.getBean(NioFileManager.class)));
    }

    ConsultationPacketPrint2Action(
            SecurityInfoManager securityInfoManager,
            ConsultationRequestDao consultationRequestDao,
            ConsultationPacketAssemblerService assemblerService) {
        this.securityInfoManager = securityInfoManager;
        this.consultationRequestDao = consultationRequestDao;
        this.assemblerService = assemblerService;
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_con", "r", null)) {
            throw new SecurityException("missing required sec object (_con)");
        }

        Object reqIdAttr = request.getAttribute("reqId");
        String reqIdParam = request.getParameter("reqId");
        String resolvedReqId = reqIdParam != null
                ? reqIdParam
                : (reqIdAttr == null ? null : reqIdAttr.toString());

        Integer requestId = parseRequestId(resolvedReqId);
        if (requestId == null) {
            request.setAttribute("printError", Boolean.TRUE);
            return ERROR;
        }

        ConsultationRequest consultation = findConsultation(requestId);
        if (consultation == null || consultation.getDemographicId() == null) {
            request.setAttribute("printError", Boolean.TRUE);
            return ERROR;
        }

        int ownerDemographicNo = consultation.getDemographicId();
        if (!securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, ownerDemographicNo)
                || !securityInfoManager.hasPrivilege(
                        loggedInInfo, "_con", "r", String.valueOf(ownerDemographicNo))) {
            throw new SecurityException("missing required patient consultation read privilege");
        }

        return assemblerService.assembleAndStream(
                loggedInInfo, request, response, requestId, ownerDemographicNo);
    }

    private ConsultationRequest findConsultation(int requestId) {
        ConsultationRequest found = consultationRequestDao.find(requestId);
        return found != null ? found : consultationRequestDao.find(Integer.valueOf(requestId));
    }

    private static Integer parseRequestId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
