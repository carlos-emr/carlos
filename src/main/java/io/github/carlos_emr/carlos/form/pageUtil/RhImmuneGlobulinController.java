/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * Modifications by CARLOS Contributors, 2026: from FrmFormRHPreventionController and FrmFormAddRHWorkFlowController.
 */
package io.github.carlos_emr.carlos.form.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.form.LegacyFormRefusal;
import io.github.carlos_emr.carlos.form.StaleFormRevisionException;
import io.github.carlos_emr.carlos.form.service.RhImmuneGlobulinPersister;
import io.github.carlos_emr.carlos.form.service.RhImmuneGlobulinPersister.SavedForm;
import io.github.carlos_emr.carlos.form.web.FormPageAssemblerSupport;
import io.github.carlos_emr.carlos.form.web.FormPageRequest;
import io.github.carlos_emr.carlos.form.web.RhAndGrowthFormPageAssembler;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

import java.io.IOException;
import java.sql.SQLException;

/** Saves the RH form of a pregnancy, and the workflow that the pregnancy has. */
@Controller
public class RhImmuneGlobulinController {

    private static final Logger LOG = MiscUtils.getLogger();
    private static final String PAGE = "form/formRhImmuneGlobulin";
    private static final String VIEW_NAME = "formRhImmuneGlobulin";
    private static final String PATIENT_REQUIRED = "Select a valid patient and try again.";
    private static final String INVALID_WORKFLOW =
            "Invalid RH workflow selection. Reload the patient chart and try again.";
    private static final String SAVE_FAILED =
            "The RH form or workflow was not saved. Reload the patient chart before retrying.";

    private final RhImmuneGlobulinPersister pregnancies;
    private final RhAndGrowthFormPageAssembler pages;

    public RhImmuneGlobulinController(RhImmuneGlobulinPersister pregnancies, RhAndGrowthFormPageAssembler pages) {
        this.pregnancies = pregnancies;
        this.pages = pages;
    }

    /** Shows the version that was stored, not the one that the page had opened. */
    @PostMapping("/form/RHPrevention")
    @RequiresPrivilege(value = "_form", level = SecurityInfoManager.WRITE)
    public String saveForm(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Model model,
            @ModelAttribute RhImmuneGlobulinForm form) throws IOException {
        Integer demographicNo = parsePositiveInt(form.demographic_no());
        if (demographicNo == null) {
            refuse(response, HttpServletResponse.SC_BAD_REQUEST, PATIENT_REQUIRED);
            return null;
        }
        return answer(request, response, form.demographic_no(), () -> {
            String provider = user.getLoggedInProviderNo();
            SavedForm saved = pregnancies.saveForm(provider, form.demographic_no(), form);
            String id = String.valueOf(saved.id());
            LogAction.addLog(provider, LogConst.ADD, "RhImmuneGlobulin", id, request.getRemoteAddr());
            LogAction.addLog(provider, LogConst.UPDATE, "WF_RH", saved.state(), request.getRemoteAddr());
            model.addAttribute("savedRhFormId", id);
            populatePage(request, user, model, demographicNo, saved.id());
        });
    }

    @PostMapping("/form/AddRHWorkFlow")
    @RequiresPrivilege(value = "_form", level = SecurityInfoManager.WRITE)
    public String saveWorkflow(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Model model,
            @ModelAttribute RhWorkflowForm form) throws IOException {
        Integer demographicNo = parsePositiveInt(form.demographic_no());
        if (demographicNo == null) {
            refuse(response, HttpServletResponse.SC_BAD_REQUEST, PATIENT_REQUIRED);
            return null;
        }
        int formId;
        try {
            formId = FormPageAssemblerSupport.parseFormId(request.getParameter("formId"));
        } catch (NumberFormatException invalidFormId) {
            refuse(response, HttpServletResponse.SC_BAD_REQUEST, INVALID_WORKFLOW);
            return null;
        }
        return answer(request, response, form.demographic_no(), () -> {
            pregnancies.saveWorkflow(user.getLoggedInProviderNo(), form.demographic_no(), form);
            populatePage(request, user, model, demographicNo, formId);
        });
    }

    private static Integer parsePositiveInt(String raw) {
        if (raw == null || !raw.matches("[1-9]\\d*")) {
            return null;
        }
        try {
            return Integer.valueOf(raw);
        } catch (NumberFormatException overflow) {
            return null;
        }
    }

    private void populatePage(HttpServletRequest request, LoggedInInfo user, Model model, int demographicNo, int formId) {
        FormPageRequest pageRequest = new FormPageRequest(
                user,
                VIEW_NAME,
                demographicNo,
                formId,
                "1".equals(request.getParameter("view")),
                request.getContextPath(),
                LocaleUtils.resolveBundleLocale(request),
                FormPageAssemblerSupport.extractRequestParameters(request),
                null,
                null);
        pages.resolve(pageRequest).ifPresent(resolution -> model.addAttribute("page", resolution.pageModel()));
    }

    private interface Save {
        void run() throws SQLException;
    }

    private static String answer(HttpServletRequest request, HttpServletResponse response, String patient, Save save)
            throws IOException {
        if (parsePositiveInt(patient) == null) {
            refuse(response, HttpServletResponse.SC_BAD_REQUEST, PATIENT_REQUIRED);
            return null;
        }
        try {
            save.run();
            return PAGE;
        } catch (IllegalArgumentException _) {
            refuse(response, HttpServletResponse.SC_BAD_REQUEST, INVALID_WORKFLOW);
        } catch (StaleFormRevisionException stale) {
            LegacyFormRefusal.reject(request, response, stale);
        } catch (SecurityException denied) {
            throw denied;
        } catch (SQLException | RuntimeException failure) {
            LOG.error("RH form or workflow was not saved{}", LogSafe.exceptionTrace(failure));
            refuse(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, SAVE_FAILED);
        }
        return null;
    }

    /** @param message one of the sentences of this class, never a value of the request */
    private static void refuse(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("text/plain;charset=UTF-8");
        response.getWriter().write(message);
    }
}
