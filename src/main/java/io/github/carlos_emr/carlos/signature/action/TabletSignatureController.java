/*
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
 */
package io.github.carlos_emr.carlos.signature.action;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.DigitalSignatureUtils;
import io.github.carlos_emr.carlos.utility.DigitalSignatureUtils.Capture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The pad on which a patient or a colleague signs with a pen, a finger or the mouse.
 *
 * <p>Whoever shows the pad has asked for a capture before, which stands for one signature of one patient on one kind of form,
 * and names it here. An installed eForm knows only the patient. For it the capture is made when the pad opens.
 *
 * @since 2026-04-14
 */
@Controller
public class TabletSignatureController {

    private static final String UNAVAILABLE = "Signature capture unavailable";

    private final SecurityInfoManager rights;

    public TabletSignatureController(SecurityInfoManager rights) {
        this.rights = rights;
    }

    /**
     * @param requestId the capture; without one, an eForm opens the pad
     * @param module    the kind of form that is signed, as a {@link ModuleType}; it must be the one of the capture
     * @param patient   the number of the patient, who must be the one of the capture
     */
    @GetMapping("/signature_pad/tabletSignature")
    @RequiresSignIn("the kind of form that is signed decides which right it needs, for its patient: _con, _eform or _rx")
    public String show(@RequestParam(name = DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, required = false) String requestId,
                       @RequestParam(name = "ModuleType", required = false) String module,
                       @RequestParam(name = "demographicNo", required = false) String patient,
                       LoggedInInfo user, HttpServletRequest request, Model model) {
        boolean opensNew = requestId == null;
        String token = opensNew ? openForEForm(module, patient, user, request) : requestId;
        Capture capture = DigitalSignatureUtils.find(request.getSession(), user.getLoggedInProviderNo(), token);
        if (capture == null || !isFor(capture, module, patient) || !capture.writable(user, rights)) {
            if (opensNew && capture != null) {
                capture.discard();
            }
            throw new SecurityException(UNAVAILABLE);
        }
        model.addAttribute("page", new SignatureCaptureViewModel(token, capture.module().name(), capture.patient()));
        return "signature_pad/tabletSignature";
    }

    private String openForEForm(String module, String patient, LoggedInInfo user, HttpServletRequest request) {
        if (!rights.hasPrivilege(user, "_eform", SecurityInfoManager.WRITE, (String) null)) {
            throw new SecurityException("missing required sec object (_eform)");
        }
        if (module != null && ModuleType.getByName(module) != ModuleType.E_FORM) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        try {
            return DigitalSignatureUtils.issue(request.getSession(), user.getLoggedInProviderNo(), ModuleType.E_FORM,
                    Integer.parseInt(patient));
        } catch (IllegalArgumentException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, null, invalid);
        }
    }

    private static boolean isFor(Capture capture, String module, String patient) {
        return (module == null || ModuleType.getByName(module) == capture.module())
                && (patient == null || patient.equals(Integer.toString(capture.patient())));
    }
}
