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
 */

package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;
import io.github.carlos_emr.carlos.dxresearch.bean.dxQuickListBeanHandler;
import io.github.carlos_emr.carlos.dxresearch.bean.dxQuickListItemsHandler;
import io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBeanHandler;
import io.github.carlos_emr.carlos.dxresearch.service.DxQuickListService;
import io.github.carlos_emr.carlos.dxresearch.service.DxRegistryService;
import io.github.carlos_emr.carlos.dxresearch.util.dxResearchCodingSystem;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

import java.util.List;

import jakarta.validation.Valid;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/** The disease registry of a patient: shows it, adds diagnoses, resolves or deletes them, and corrects when they began. */
@Controller
public class DxResearchController {

    /** The registry of the patient of the form, with the messages. */
    private static final String SHOW_AGAIN = "forward:/oscarResearch/oscarDxResearch/setupDxResearch";

    private final SecurityInfoManager securityInfoManager;
    private final DxRegistryService registry;
    private final DxQuickListService quickListService;
    private final QuickListDao quickListDao;

    public DxResearchController(SecurityInfoManager securityInfoManager, DxRegistryService registry,
            DxQuickListService quickListService, QuickListDao quickListDao) {
        this.securityInfoManager = securityInfoManager;
        this.registry = registry;
        this.quickListService = quickListService;
        this.quickListDao = quickListDao;
    }

    /**
     * @param providerNo the provider for whom the chart opens the page; the signed-in user if it is missing
     * @param quickList  the quick list to offer; the default one of the clinic if it is missing
     */
    @GetOrPostMapping({"/oscarResearch/oscarDxResearch/setupDxResearch", "/oscarResearch/dxresearch/setupDxResearch"})
    @RequiresPrivilege("_dxresearch")
    public String show(@RequestParam Integer demographicNo, @RequestParam(required = false) String providerNo,
            @RequestParam(required = false) String quickList, LoggedInInfo user, Model model) {
        int patient = recordNumber(demographicNo);
        requireRegistry(user, patient, SecurityInfoManager.READ);
        String provider = provider(providerNo, user);
        if (StringUtils.isNotEmpty(quickList) && !quickListDao.findDistinct().contains(quickList)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        dxQuickListBeanHandler quickLists = new dxQuickListBeanHandler(provider);
        String offered = StringUtils.defaultString(StringUtils.defaultIfEmpty(quickList, quickLists.getLastUsedQuickList()));
        if (!offered.isEmpty()) {
            quickListService.noteUse(provider, offered);
        }
        model.addAttribute("demographicNo", patient);
        model.addAttribute("providerNo", provider);
        model.addAttribute("allDiagnostics", new dxResearchBeanHandler(String.valueOf(patient)));
        model.addAttribute("codingSystem", new dxResearchCodingSystem());
        model.addAttribute("allQuickLists", quickLists);
        model.addAttribute("allQuickListItems", new dxQuickListItemsHandler(offered));
        return "oscarResearch/oscarDxResearch/dxResearch";
    }

    /** Adds the diagnosis that was clicked in the quick list, or those that were ticked, or the codes that were typed. */
    @PostMapping(path = "/oscarResearch/oscarDxResearch/dxResearch", params = "!forwardTo")
    @RequiresPrivilege(value = "_dxresearch", level = SecurityInfoManager.WRITE)
    public String add(@Valid @ModelAttribute DxResearchForm form, BindingResult problems, LoggedInInfo user,
            PageMessages messages) {
        int patient = recordNumber(form.demographicNo());
        requireRegistry(user, patient, SecurityInfoManager.WRITE);
        refuseIfMalformed(problems);
        String provider = providerOrCurrent(form.providerNo(), user);
        addAll(user, patient, form.diagnoses(), messages);
        return messages.hasErrors() ? SHOW_AGAIN : "redirect:" + registryOf(patient, provider);
    }

    /**
     * Adds the diagnoses that were ticked in the quick code list of the Ontario billing review. The script of that page
     * puts the answer in the place of the list.
     */
    @PostMapping("/oscarResearch/oscarDxResearch/dxResearchAddFromQuickCodeList")
    @RequiresPrivilege(value = "_dxresearch", level = SecurityInfoManager.WRITE)
    public String addFromQuickCodeList(@Valid @ModelAttribute DxResearchQuickCodeListForm form, BindingResult problems,
            LoggedInInfo user, PageMessages messages) {
        int patient = recordNumber(form.demographicNo());
        requireRegistry(user, patient, SecurityInfoManager.WRITE);
        refuseIfMalformed(problems);
        addAll(user, patient, form.getDiagnoses(), messages);
        return messages.hasErrors() ? SHOW_AGAIN : "redirect:"
                + LocalAddress.of("/oscarResearch/oscarDxResearch/ViewQuickCodeList").with("demographicNo", patient);
    }

    /** Resolves or deletes a diagnosis, or corrects when it began. */
    @PostMapping("/oscarResearch/oscarDxResearch/dxResearchUpdate")
    @RequiresPrivilege(value = "_dxresearch", level = SecurityInfoManager.UPDATE)
    public String update(@Valid @ModelAttribute DxResearchUpdateForm form, BindingResult problems, LoggedInInfo user,
            PageMessages messages) {
        int patient = recordNumber(form.demographicNo());
        requireRight(user, patient, "_dxresearch", SecurityInfoManager.UPDATE);
        refuseIfMalformed(problems);
        String provider = providerOrCurrent(form.providerNo(), user);
        return switch (registry.change(user, patient, form.did(), form.status(), form.startdate())) {
            case SAVED -> "redirect:" + registryOf(patient, provider);
            case NOT_FOUND -> throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            case UNREADABLE_DATE -> {
                messages.addError("oscarResearch.oscarDxResearch.dxResearch.msgStartDateNotSaved", form.startdate().trim());
                yield SHOW_AGAIN;
            }
        };
    }

    private void addAll(LoggedInInfo user, int patient, List<CodedDiagnosis> diagnoses, PageMessages messages) {
        for (CodedDiagnosis diagnosis : diagnoses) {
            if (!registry.add(user, patient, diagnosis.codingSystem(), diagnosis.code())) {
                messages.addError("errors.codeNotFound", diagnosis.code(), diagnosis.codingSystem());
            }
        }
    }

    private void requireRegistry(LoggedInInfo user, int patient, String right) {
        requireRight(user, patient, "_dxresearch", right);
        requireRight(user, patient, "_demographic", SecurityInfoManager.READ);
    }

    private void requireRight(LoggedInInfo user, int patient, String object, String right) {
        PatientRecordAccess.require(securityInfoManager, user, String.valueOf(patient), object, right);
    }

    /** Patients and diagnoses are numbered from 1. */
    private static int recordNumber(Integer sent) {
        if (sent == null || sent < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return sent;
    }

    /** No page sends a malformed form. It is refused after the question whether the user may see this patient. */
    private static void refuseIfMalformed(BindingResult problems) {
        if (problems.hasErrors()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    private static String providerOrCurrent(String sent, LoggedInInfo user) {
        return StringUtils.defaultIfEmpty(sent, user.getLoggedInProviderNo());
    }

    private static String provider(String sent, LoggedInInfo user) {
        if (StringUtils.isEmpty(sent)) {
            return user.getLoggedInProviderNo();
        }
        if (!sent.matches("\\d+")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return sent;
    }

    private static LocalAddress registryOf(int patient, String provider) {
        return LocalAddress.of("/oscarResearch/dxresearch/setupDxResearch").with("demographicNo", patient)
                .with("providerNo", provider);
    }
}
