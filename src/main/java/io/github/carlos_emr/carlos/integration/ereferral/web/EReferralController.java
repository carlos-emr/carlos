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

import java.io.IOException;
import java.util.Locale;

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.pdf.EReferralPacketComposer;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * One referral or eConsult: its page and the same as a PDF.
 *
 * @since 2026-12-21
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
public class EReferralController {

    private final EReferralRequestResolver referrals;
    // Created on first use, because not every clinic has eReferral: each is asked for by the request that needs it.
    private final ObjectProvider<EReferralDetailViewModelAssembler> details;
    private final ObjectProvider<EReferralPacketComposer> packets;

    public EReferralController(EReferralRequestResolver referrals,
            ObjectProvider<EReferralDetailViewModelAssembler> details,
            ObjectProvider<EReferralPacketComposer> packets) {
        this.referrals = referrals;
        this.details = details;
        this.packets = packets;
    }

    @GetMapping("/ereferral/viewDetail")
    @RequiresSignIn("asks for _con or _ereferral itself, so that a refusal reaches the access log")
    public String show(@RequestParam(required = false) String serviceRequestId, LoggedInInfo user, Locale locale,
            Model model) {
        EReferralRequest referral = open(user, serviceRequestId, EReferralAccessAudit.DETAILS);
        model.addAttribute("ereferralLocale", locale);
        model.addAllAttributes(details.getObject().assemble(user, referral));
        EReferralAccessAudit.done(user, LogConst.READ, referral, EReferralAccessAudit.DETAILS);
        return "integration/ereferral/detail";
    }

    @GetMapping("/ereferral/printPacket")
    @RequiresSignIn("asks for _con or _ereferral itself, so that a refusal reaches the access log")
    public void print(@RequestParam(required = false) String serviceRequestId, LoggedInInfo user,
            HttpServletResponse response) throws IOException {
        EReferralRequest referral = open(user, serviceRequestId, EReferralAccessAudit.PDF_PACKET);
        if (referral.isRevoked()) {
            EReferralAccessAudit.revoked(user, referral, EReferralAccessAudit.PDF_PACKET);
            throw new ResponseStatusException(HttpStatus.GONE);
        }
        byte[] pdf = packets.getObject().compose(referral)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
        EReferralAccessAudit.done(user, LogConst.READ, referral, EReferralAccessAudit.PDF_PACKET);
        response.setContentType("application/pdf");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Cache-Control", "no-store");
        // The id was checked: it has only letters, digits, points, hyphens and underscores.
        response.setHeader("Content-Disposition",
                "inline; filename=\"ereferral-packet-" + serviceRequestId + ".pdf\"");
        response.setContentLength(pdf.length);
        // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- verified %PDF- binary eReferral packet stream with application/pdf and nosniff
        response.getOutputStream().write(pdf);
    }

    private EReferralRequest open(LoggedInInfo user, String id, String what) {
        referrals.requireRight(user, SecurityInfoManager.READ, id, what);
        EReferralRequest referral = referrals.find(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        referrals.requireRead(user, referral, what);
        return referral;
    }
}
