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

import java.util.UUID;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralClinicianMessageService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralDirectMessagingService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralRevocationService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralRevocationService.RevocationReceipt;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralWorkflowService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * What a clinician does with a referral or eConsult: writes a message, revokes it, turns an eConsult into a referral
 * and decides on corrections. Each ends on the page of the referral.
 *
 * <p>The services lock the referral and look again whether the step is still possible; if it is not, the answer is
 * 409 and nothing has changed.</p>
 *
 * @since 2026-12-21
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
public class EReferralWorkflowController {

    private static final int LONGEST_MESSAGE = 8192;

    private final EReferralRequestResolver referrals;
    // Created on first use, because not every clinic has eReferral: each is asked for by the request that needs it.
    private final ObjectProvider<EReferralClinicianMessageService> messages;
    private final ObjectProvider<EReferralRevocationService> revocations;
    private final ObjectProvider<EReferralWorkflowService> workflow;
    private final ObjectProvider<EReferralDirectMessagingService> corrections;

    public EReferralWorkflowController(EReferralRequestResolver referrals,
            ObjectProvider<EReferralClinicianMessageService> messages,
            ObjectProvider<EReferralRevocationService> revocations, ObjectProvider<EReferralWorkflowService> workflow,
            ObjectProvider<EReferralDirectMessagingService> corrections) {
        this.referrals = referrals;
        this.messages = messages;
        this.revocations = revocations;
        this.workflow = workflow;
        this.corrections = corrections;
    }

    @PostMapping("/ereferral/sendMessage")
    @RequiresSignIn("asks for _con or _ereferral itself, so that a refusal reaches the access log")
    public String sendMessage(@RequestParam(required = false) String serviceRequestId,
            @RequestParam(required = false) String messageText, LoggedInInfo user) {
        referrals.requireRight(user, SecurityInfoManager.WRITE, serviceRequestId, EReferralAccessAudit.MESSAGE);
        if (StringUtils.isBlank(messageText) || messageText.length() > LONGEST_MESSAGE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        EReferralRequest referral = open(user, serviceRequestId, EReferralAccessAudit.MESSAGE, HttpStatus.CONFLICT);
        if (!referral.allowsMessaging()
                || !messages.getObject().send(referral, messageText, user.getLoggedInProviderNo())) {
            EReferralAccessAudit.revoked(user, referral, EReferralAccessAudit.MESSAGE);
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        EReferralAccessAudit.done(user, LogConst.ADD, referral, EReferralAccessAudit.MESSAGE);
        return pageOf(serviceRequestId);
    }

    @PostMapping("/ereferral/revokeRequest")
    @RequiresPrivilege(value = {SmartPrivileges.CON, SmartPrivileges.EREFERRAL}, level = SecurityInfoManager.WRITE)
    public String revoke(@RequestParam(required = false) String serviceRequestId, LoggedInInfo user) {
        EReferralRequest referral =
                open(user, serviceRequestId, EReferralAccessAudit.REVOCATION, HttpStatus.NOT_FOUND);
        if (referral.isRevoked()) {
            return pageOf(serviceRequestId);
        }
        RevocationReceipt receipt = revocations.getObject().revokeAndErasePhi(
                serviceRequestId, user.getLoggedInProviderNo(), null, UUID.randomUUID().toString(), true);
        if (!receipt.found()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        // The page of the referral says that the partner does not know, so that the clinician can tell them.
        return receipt.partnerNotTold() ? pageOf(serviceRequestId) : "redirect:/ereferral/viewWorkqueue";
    }

    @PostMapping("/ereferral/convertToReferral")
    @RequiresPrivilege(value = {SmartPrivileges.CON, SmartPrivileges.EREFERRAL}, level = SecurityInfoManager.WRITE)
    public String convertToReferral(@RequestParam(required = false) String serviceRequestId, LoggedInInfo user) {
        EReferralRequest referral =
                open(user, serviceRequestId, EReferralAccessAudit.CONVERSION, HttpStatus.NOT_FOUND);
        return done(!referral.isRevoked()
                && workflow.getObject().convertToReferral(referral, user.getLoggedInProviderNo()), serviceRequestId);
    }

    /**
     * Ends the review of a correction that has replaced the values of the referral already.
     *
     * @param correctionVersion the correction that the page showed
     */
    @PostMapping(value = "/ereferral/reconcileCorrection", params = "!decision")
    @RequiresPrivilege(value = {SmartPrivileges.CON, SmartPrivileges.EREFERRAL}, level = SecurityInfoManager.WRITE)
    public String reconcileCorrection(@RequestParam(required = false) String serviceRequestId,
            @RequestParam(required = false) String correctionVersion, LoggedInInfo user) {
        EReferralRequest referral =
                open(user, serviceRequestId, EReferralAccessAudit.CORRECTION, HttpStatus.CONFLICT);
        return done(!referral.isRevoked() && workflow.getObject().reconcileCorrection(
                referral, user.getLoggedInProviderNo(), correctionVersion), serviceRequestId);
    }

    /** Takes a correction that waits beside the referral over, or keeps the present values. */
    @PostMapping("/ereferral/decideOnCorrection")
    @RequiresPrivilege(value = {SmartPrivileges.CON, SmartPrivileges.EREFERRAL}, level = SecurityInfoManager.WRITE)
    public String decideOnCorrection(@ModelAttribute EReferralCorrectionDecisionForm form, LoggedInInfo user) {
        var decision = form.read().orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST));
        EReferralRequest referral =
                open(user, form.serviceRequestId(), EReferralAccessAudit.CORRECTION, HttpStatus.CONFLICT);
        return done(!referral.isRevoked() && corrections.getObject().decideOnCorrection(form.serviceRequestId(),
                decision.received(), decision.contentApplied(), decision.accept(), user.getLoggedInProviderNo()),
                form.serviceRequestId());
    }

    private EReferralRequest open(LoggedInInfo user, String id, String what, HttpStatus missing) {
        EReferralRequest referral = referrals.find(id).orElseThrow(() -> new ResponseStatusException(missing));
        referrals.requireWrite(user, referral, what);
        return referral;
    }

    private static String done(boolean changed, String id) {
        if (!changed) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        return pageOf(id);
    }

    private static String pageOf(String id) {
        return "redirect:" + LocalAddress.of("/ereferral/viewDetail").with("serviceRequestId", id);
    }
}
