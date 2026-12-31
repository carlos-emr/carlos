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

import java.util.Locale;

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * The list of referrals and eConsults, of the whole clinic or of one patient.
 *
 * @since 2026-12-21
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
public class EReferralWorkqueueController {

    private final SecurityInfoManager rights;
    private final EReferralRequestResolver referrals;
    // Created on first use, because not every clinic has eReferral.
    private final ObjectProvider<EReferralWorkqueueLoader> workqueue;

    public EReferralWorkqueueController(SecurityInfoManager rights, EReferralRequestResolver referrals,
            ObjectProvider<EReferralWorkqueueLoader> workqueue) {
        this.rights = rights;
        this.referrals = referrals;
        this.workqueue = workqueue;
    }

    /**
     * @param demographicNo the only patient whose referrals are wanted, if any
     * @param after         where the page before this one ended
     */
    @GetMapping("/ereferral/viewWorkqueue")
    @RequiresSignIn("asks for _con or _ereferral itself, so that a refusal reaches the access log")
    public String show(@RequestParam(required = false) Integer demographicNo,
            @RequestParam(defaultValue = "false") boolean includeClosed,
            @RequestParam(required = false) String after, LoggedInInfo user, Locale locale, Model model) {
        referrals.requireRight(user, SecurityInfoManager.READ, null, EReferralAccessAudit.WORKQUEUE);
        EReferralWorkqueuePosition start = StringUtils.isBlank(after) ? null
                : EReferralWorkqueuePosition.parse(after).filter(place -> includeClosed || !place.closed())
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST));
        if (demographicNo != null) {
            if (demographicNo <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            referrals.requireReadOfPatient(user, demographicNo, EReferralAccessAudit.WORKQUEUE);
        }

        EReferralWorkqueueLoader.Page page = workqueue.getObject().load(user, demographicNo, includeClosed, start);
        model.addAttribute("ereferralLocale", locale);
        model.addAttribute("ereferralRequests", page.rows());
        model.addAttribute("ereferralNeedsToBeSeenIds", workqueue.getObject().needToBeSeen(page));
        model.addAttribute("ereferralPatients", workqueue.getObject().patientsOf(page));
        model.addAttribute("ereferralDemographicNo", demographicNo);
        model.addAttribute("ereferralIncludeClosed", includeClosed);
        model.addAttribute("ereferralContinued", start != null);
        model.addAttribute("ereferralNextAfter", page.next() == null ? null : page.next().toString());
        model.addAttribute("ereferralCanWrite", mayWrite(user, demographicNo));
        EReferralAccessAudit.listed(user, demographicNo, page.rows());
        return "integration/ereferral/workqueue";
    }

    private boolean mayWrite(LoggedInInfo user, Integer demographicNo) {
        String patient = demographicNo == null ? null : demographicNo.toString();
        return rights.hasPrivilege(user, SmartPrivileges.CON, SecurityInfoManager.WRITE, patient)
                || rights.hasPrivilege(user, SmartPrivileges.EREFERRAL, SecurityInfoManager.WRITE, patient);
    }
}
