/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.ereferral.web;

import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.pdf.EReferralPdfComposer;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.hl7.fhir.r4.model.QuestionnaireResponse;

/**
 * {@code GET /ereferral/printPacket}: read-only consolidated eReferral + SDC Questionnaire PDF
 * packet download ({@code _con r} + #3903 {@code _demographic r}).
 *
 * @since 2026-12-21
 */
public class PrintEReferralPacket2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartFeatureAvailability availability;
    private final transient EReferralRequestDao requestDao;
    private final transient EReferralQuestionnaireResponseDao qrDao;
    private final transient SdcQuestionnaireService sdcService;
    private final transient EReferralPdfComposer pdfComposer;

    private String serviceRequestId;

    public PrintEReferralPacket2Action() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(SmartFeatureAvailability.class),
                SpringUtils.getBean(EReferralRequestDao.class),
                SpringUtils.getBean(EReferralQuestionnaireResponseDao.class),
                SpringUtils.getBean(SdcQuestionnaireService.class),
                SpringUtils.getBean(EReferralPdfComposer.class));
    }

    public PrintEReferralPacket2Action(
            SecurityInfoManager securityInfoManager,
            SmartFeatureAvailability availability,
            EReferralRequestDao requestDao,
            EReferralQuestionnaireResponseDao qrDao,
            SdcQuestionnaireService sdcService,
            EReferralPdfComposer pdfComposer) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.availability = Objects.requireNonNull(availability, "availability");
        this.requestDao = Objects.requireNonNull(requestDao, "requestDao");
        this.qrDao = Objects.requireNonNull(qrDao, "qrDao");
        this.sdcService = Objects.requireNonNull(sdcService, "sdcService");
        this.pdfComposer = Objects.requireNonNull(pdfComposer, "pdfComposer");
    }

    public String getServiceRequestId() {
        return serviceRequestId;
    }

    public void setServiceRequestId(String serviceRequestId) {
        this.serviceRequestId = serviceRequestId;
    }

    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_con)");
        }
        if (!availability.isOntarioBillingRegion()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        if (serviceRequestId == null || !serviceRequestId.matches("^[A-Za-z0-9._-]{1,128}$")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        Optional<EReferralRequest> foundOpt = requestDao.findByFhirServiceRequestId(serviceRequestId);
        if (foundOpt.isEmpty()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        EReferralRequest entity = foundOpt.get();
        if (entity.getDemographicNo() != null && entity.getDemographicNo() > 0
                && !securityInfoManager.hasPrivilege(
                        loggedInInfo, "_demographic", "r", String.valueOf(entity.getDemographicNo()))) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        if (entity.isRevoked()) {
            response.sendError(HttpServletResponse.SC_GONE);
            return NONE;
        }

        List<SdcQuestionnaireService.ExtractedAnswer> answers = new ArrayList<>();
        for (EReferralQuestionnaireResponse row : qrDao.findByEReferralRequestId(entity.getId())) {
            if (row.getResponseJson() != null && !row.getResponseJson().isBlank()) {
                QuestionnaireResponse qr = sdcService.parseQuestionnaireResponse(row.getResponseJson());
                answers.addAll(sdcService.extractAnswers(qr));
            }
        }

        byte[] pdfBytes = pdfComposer.compose(entity, null, null, answers, List.of());
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("application/pdf");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Content-Disposition",
                "inline; filename=\"ereferral-packet-" + serviceRequestId.replaceAll("[^A-Za-z0-9._-]", "_") + ".pdf\"");
        response.setContentLength(pdfBytes.length);
        // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- verified %PDF- binary eReferral packet stream with application/pdf and nosniff
        response.getOutputStream().write(pdfBytes);
        return NONE;
    }
}
