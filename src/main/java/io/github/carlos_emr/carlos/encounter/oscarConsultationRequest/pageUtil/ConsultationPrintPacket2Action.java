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

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.openpdf.text.DocumentException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Struts 7 MVC action mapped to {@code encounter/oscarConsultationRequest/printPdf2}.
 *
 * <p>Verifies consultation read access and stored patient ownership with a single
 * {@link ConsultationRequestDao#find(Object)} lookup, emits a PHI-safe read audit entry,
 * delegates fail-closed packet assembly to {@link ConsultationPrintPacketService}, and streams
 * the resulting inline PDF.</p>
 *
 * @since 2026-12-18
 */
@Component("consultationPrintPacket2Action")
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ConsultationPrintPacket2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final String RESULT_ERROR = "error";
    private static final String AUDIT_CONTENT = "consultationPrint";
    private static final DateTimeFormatter FILENAME_TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd.hh.mm.ss");

    private final transient SecurityInfoManager securityInfoManager;
    private final transient ConsultationRequestDao consultationRequestDao;
    private final transient ConsultationPrintPacketService packetService;

    /**
     * Public no-arg constructor for Struts reflective instantiation and black-box harnesses.
     */
    public ConsultationPrintPacket2Action() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(ConsultationRequestDao.class),
                new ConsultationPrintPacketService(
                        SpringUtils.getBean(ConsultationManager.class),
                        SpringUtils.getBean(AttachmentOwnershipService.class),
                        SpringUtils.getBean(FaxManager.class),
                        SpringUtils.getBean(NioFileManager.class)));
    }

    /**
     * Dependency-injection constructor for Spring and unit tests.
     *
     * @param securityInfoManager    authorization manager
     * @param consultationRequestDao consultation DAO
     * @param packetService          packet assembler service
     */
    @Autowired
    public ConsultationPrintPacket2Action(
            SecurityInfoManager securityInfoManager,
            ConsultationRequestDao consultationRequestDao,
            ConsultationPrintPacketService packetService) {
        this.securityInfoManager = securityInfoManager;
        this.consultationRequestDao = consultationRequestDao;
        this.packetService = packetService;
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_con)");
        }

        String rawReqId = resolveRequestId(request);
        Integer requestId = parsePositiveInt(rawReqId);
        if (requestId == null) {
            request.setAttribute("printError", Boolean.TRUE);
            return RESULT_ERROR;
        }

        ConsultationRequest consultation = consultationRequestDao.find(requestId);
        if (consultation == null || consultation.getDemographicId() == null) {
            request.setAttribute("printError", Boolean.TRUE);
            return RESULT_ERROR;
        }

        int ownerDemographicNo = consultation.getDemographicId();
        String demoIdStr = Integer.toString(ownerDemographicNo);
        if (!securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, ownerDemographicNo)
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, demoIdStr)) {
            throw new SecurityException("missing required sec object (_con)");
        }

        String verifiedReqIdStr = requestId.toString();
        LogAction.addLog(
                loggedInInfo,
                LogConst.READ,
                AUDIT_CONTENT,
                verifiedReqIdStr,
                demoIdStr,
                "reqId=" + verifiedReqIdStr);

        request.setAttribute("reqId", verifiedReqIdStr);

        try {
            byte[] pdfBytes = packetService.assemblePacket(
                    loggedInInfo, request, response, requestId, ownerDemographicNo);

            if (response.isCommitted()) {
                LOGGER.warn("Consultation print response already committed before PDF streaming (reqId={})",
                        verifiedReqIdStr);
                return NONE;
            }
            String filename = "combinedPDF-" + LocalDateTime.now().format(FILENAME_TIMESTAMP) + ".pdf";
            response.setContentType("application/pdf");
            response.setHeader("Content-Disposition", "inline; filename=\"" + filename + "\"");
            response.setContentLength(pdfBytes.length);
            ServletOutputStream out = response.getOutputStream();
            out.write(pdfBytes);
            out.flush();
            return NONE;
        } catch (DocumentException | IOException | PDFGenerationException ex) {
            LOGGER.error("Consultation print packet generation failed (reqId={}, cause={})",
                    verifiedReqIdStr, ex.getClass().getName());
            if (response.isCommitted()) {
                LOGGER.error("Cannot forward consultation print error page because response is already committed");
                return NONE;
            }
            request.setAttribute("printError", Boolean.TRUE);
            return RESULT_ERROR;
        }
    }

    /**
     * Resolves {@code reqId} from request attribute, overriding with parameter ONLY when
     * the parameter is non-null and non-blank.
     */
    static String resolveRequestId(HttpServletRequest request) {
        String param = request.getParameter("reqId");
        if (param != null && !param.isBlank()) {
            return param.trim();
        }
        Object attr = request.getAttribute("reqId");
        return attr == null ? null : String.valueOf(attr).trim();
    }

    private static Integer parsePositiveInt(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(raw.trim());
            return parsed > 0 ? Integer.valueOf(parsed) : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
