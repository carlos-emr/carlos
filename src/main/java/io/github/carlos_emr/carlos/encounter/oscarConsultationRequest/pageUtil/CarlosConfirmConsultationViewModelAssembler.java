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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import java.util.List;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.utility.WebUtils;

/**
 * Assembles {@link CarlosConfirmConsultationViewModel} for {@code ConfirmConsultationRequest.jsp}
 * across confirmation, print-preview, and fax-queued flows.
 *
 * @since 2027-01-02
 */
@Component
public class CarlosConfirmConsultationViewModelAssembler {

    private static final String POSITIVE_INTEGER = "^[1-9]\\d*$";

    /**
     * Builds the confirmation view model from the current request attributes, parameters, and existing session.
     *
     * @param request HttpServletRequest the active request
     * @return CarlosConfirmConsultationViewModel immutable view model for rendering
     */
    public CarlosConfirmConsultationViewModel assemble(HttpServletRequest request) {
        String transType = attributeOrParameter(request, "transType");
        boolean signatureNotApplied = Boolean.TRUE.equals(request.getAttribute("signatureNotApplied"))
                || "1".equals(request.getParameter("signatureNotApplied"));

        List<String> infoMessages = List.of();
        HttpSession session = request.getSession(false);
        if (session != null) {
            List<String> popped = WebUtils.popInfoMessages(session);
            if (popped != null && !popped.isEmpty()) {
                infoMessages = popped.stream().filter(Objects::nonNull).toList();
            }
        }

        boolean previewReady = "true".equals(request.getAttribute("isPreviewReady"));
        String previewPdfName = stringAttribute(request, "consultPDFName");
        String previewPdf = stringAttribute(request, "consultPDF");
        boolean downloadPreview = previewReady && !previewPdfName.isEmpty() && !previewPdf.isEmpty();

        String fallbackDemographicNo = validDemographicNo(request);
        String contextPath = StringUtils.defaultString(request.getContextPath());
        String fallbackUrl = fallbackDemographicNo.isEmpty()
                ? contextPath + "/encounter/ViewConsultation"
                : contextPath + LocalAddress
                        .of("/encounter/oscarConsultationRequest/ViewDisplayDemographicConsultationRequests")
                        .with("de", fallbackDemographicNo);

        return new CarlosConfirmConsultationViewModel(
                transType,
                signatureNotApplied,
                infoMessages,
                previewReady,
                downloadPreview,
                downloadPreview ? previewPdfName : "",
                downloadPreview ? previewPdf : "",
                fallbackUrl);
    }

    private static String attributeOrParameter(HttpServletRequest request, String name) {
        Object attr = request.getAttribute(name);
        if (attr instanceof String value) {
            return value;
        }
        return StringUtils.defaultString(request.getParameter(name));
    }

    private static String stringAttribute(HttpServletRequest request, String name) {
        Object attr = request.getAttribute(name);
        return attr == null ? "" : String.valueOf(attr);
    }

    private static String validDemographicNo(HttpServletRequest request) {
        String candidate = request.getParameter("demographicNo");
        if (StringUtils.isBlank(candidate)) {
            candidate = request.getParameter("de");
        }
        if (candidate == null) {
            return "";
        }
        String trimmed = candidate.trim();
        return trimmed.matches(POSITIVE_INTEGER) ? trimmed : "";
    }
}
