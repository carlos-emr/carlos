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
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.admin.service.CheckedProviderRecord;
import io.github.carlos_emr.carlos.admin.service.ProviderNumberRefusal;
import io.github.carlos_emr.carlos.admin.service.ProviderRecordService;
import io.github.carlos_emr.carlos.admin.service.ProviderRecordValidator;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.PhoneFormErrors;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The records of the providers: Administration &gt; User Management &gt; Add a Provider Record and Search/Edit/Delete Provider
 * Records.
 *
 * <p>An administrator who is bound to sites, or who only manages users, does not reach every provider. The services refuse the
 * others.
 *
 * @since 2026-04-05
 */
@Controller
public class ProviderRecordController {

    private static final String ADD = "/admin/ProviderAddARecord";
    private static final String UPDATE = "/admin/ProviderUpdate";

    private static final Map<String, String> PHONE_LABELS = Map.of("phone", "admin.provider.formHomePhone",
            "workphone", "admin.provider.formWorkPhone", "xml_p_pager", "admin.provider.formPager",
            "xml_p_cell", "admin.provider.formCell", "xml_p_phone2", "admin.provider.formOtherPhone",
            "xml_p_fax", "admin.provider.formFax");

    /** What the page that asks for a phone number again sends once more, beside the numbers. */
    private static final List<String> KEPT_FOR_ANOTHER_TRY = List.of(FormSubmissionGuard.PARAMETER, "address", "billcenter",
            "billing_no", "dob", "email", "first_name", "hso_no", "last_name", "officialFirstName", "officialLastName",
            "officialSecondName", "ohip_no", "practitionerNo", "practitionerNoType", "provider_activity", "provider_no",
            "provider_type", "rma_no", "sex", "sites", "specialty", "status", "supervisor", "team", "xml_p_billinggroup_no",
            "xml_p_nbr", "xml_p_slpusername", "xml_p_specialty_code");
    private static final String PASSWORD = "xml_p_slppassword";

    private final UserAdminTargetValidator targets;
    private final ProviderRecordValidator validator;
    private final ProviderRecordService records;
    private final ProviderAddFormViewModelAssembler addForms;
    private final ProviderSearchViewModelAssembler searches;
    private final ProviderUpdateFormViewModelAssembler editForms;

    /**
     * Creates a new provider record controller.
     *
     * @param targets   UserAdminTargetValidator delegated-admin boundary validator
     * @param validator ProviderRecordValidator record validation service
     * @param records   ProviderRecordService record persistence service
     * @param addForms  ProviderAddFormViewModelAssembler add-form page model assembler
     * @param searches  ProviderSearchViewModelAssembler search-results page model assembler
     * @param editForms ProviderUpdateFormViewModelAssembler edit-form page model assembler
     */
    public ProviderRecordController(
            UserAdminTargetValidator targets,
            ProviderRecordValidator validator,
            ProviderRecordService records,
            ProviderAddFormViewModelAssembler addForms,
            ProviderSearchViewModelAssembler searches,
            ProviderUpdateFormViewModelAssembler editForms) {
        this.targets = targets;
        this.validator = validator;
        this.records = records;
        this.addForms = addForms;
        this.searches = searches;
        this.editForms = editForms;
    }

    @GetMapping("/admin/ViewProviderAddARecordHtm")
    @RequiresPrivilege({"_admin", "_admin.userAdmin"})
    public String showAddForm(LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("page", addForms.assemble(user, request.getSession(false)));
        return "admin/provideraddarecordhtm";
    }

    @GetMapping("/admin/ViewProviderSearchRecordsHtm")
    @RequiresPrivilege({"_admin", "_admin.userAdmin"})
    public String showSearch() {
        return "admin/providersearchrecordshtm";
    }

    /** The search form posts; the links to the other pages of a long list do not. */
    @GetOrPostMapping("/admin/ViewProviderSearchResults")
    @RequiresPrivilege({"_admin", "_admin.userAdmin"})
    public String search(
            @RequestParam(defaultValue = "") String keyword,
            @RequestParam(name = "search_mode", required = false) String searchMode,
            @RequestParam(name = "search_status", required = false) String searchStatus,
            @RequestParam(name = "orderby", required = false) String orderBy,
            @RequestParam(name = "limit1", required = false) String limit1,
            @RequestParam(name = "limit2", required = false) String limit2,
            @RequestParam(name = "pageStarts", required = false) String pageStarts,
            LoggedInInfo user,
            Model model) {
        model.addAttribute("page", searches.assemble(user, keyword, searchMode, searchStatus, orderBy, limit1, limit2,
                pageStarts));
        return "admin/providersearchresults";
    }

    /** @param keyword the number of the provider */
    @GetMapping("/admin/ViewProviderUpdateProvider")
    @RequiresPrivilege({"_admin", "_admin.userAdmin"})
    public String showEditForm(@RequestParam(defaultValue = "") String keyword, LoggedInInfo user,
            HttpServletRequest request, Model model) {
        if (!keyword.isBlank() && !targets.mayAdministerProvider(user, keyword.trim())) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
        model.addAttribute("page", editForms.assemble(keyword, user, request));
        return "admin/providerupdateprovider";
    }

    /** A form adds one provider, however often it is sent. */
    @PostMapping(ADD)
    @RequiresPrivilege(value = {"_admin", "_admin.userAdmin"}, level = SecurityInfoManager.WRITE)
    public String add(@ModelAttribute ProviderRecordForm form,
                      @RequestParam(name = FormSubmissionGuard.PARAMETER, required = false) String token, LoggedInInfo user,
                      HttpServletRequest request, HttpServletResponse response, Model model) {
        CheckedProviderRecord checked = validator.checkNew(user, form);
        if (checked.refused()) {
            return refuse(checked, ADD, request, response);
        }
        String sent = DigestUtils.sha256Hex(form.toString());
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(), token,
                FormSubmissionGuard.Scope.PROVIDER_ADD, null, FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            case ABSENT, PROCEED -> {
                try (FormSubmissionGuard.Claim claim = attempt.claim()) {
                    Optional<ProviderNumberRefusal> refusal = records.add(user, checked, form, request.getRemoteAddr(),
                            claim == null ? () -> { } : claim::storageStarted);
                    if (refusal.isPresent()) {
                        model.addAttribute("page", refusal.get());
                        return "admin/provideraddarecord";
                    }
                    if (claim != null) {
                        claim.saved(sent);
                    }
                }
                return "admin/providerAddRecordSaved";
            }
            case ALREADY_SAVED -> {
                if (sent.equals(attempt.result())) {
                    return "admin/providerAddRecordSaved";
                }
                // Someone went back to the saved form and entered another provider, who was not added.
                FormSubmissionGuard.refuse(request, response, FormSubmissionGuard.Verdict.STALE);
            }
            default -> FormSubmissionGuard.refuse(request, response, attempt.verdict());
        }
        return "common/formSubmissionRefused";
    }

    @PostMapping(UPDATE)
    @RequiresPrivilege(value = {"_admin", "_admin.userAdmin"}, level = SecurityInfoManager.WRITE)
    public String update(@ModelAttribute ProviderRecordForm form, LoggedInInfo user, HttpServletRequest request,
                         HttpServletResponse response, Model model) {
        CheckedProviderRecord checked = validator.checkChange(user, form);
        if (checked.refused()) {
            return refuse(checked, UPDATE, request, response);
        }
        if (form.sites() == null && IsPropertiesOn.isMultisitesEnable()) {
            // Without the list nobody knows which sites are meant, so the provider keeps them.
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        Optional<ProviderNumberRefusal> refusal =
                records.update(user, checked, form, request.getRemoteAddr(), request.getSession());
        model.addAttribute("page", new ProviderUpdateViewModel(form.provider_no(), refusal.orElse(null)));
        return "admin/providerupdate";
    }

    /** A phone number can be corrected on the page that says what is wrong with it; anything else needs the form again. */
    private static String refuse(CheckedProviderRecord checked, String address, HttpServletRequest request,
                                 HttpServletResponse response) {
        if (checked.phones() == null) {
            request.setAttribute("phoneFormMessages", List.of(LocaleUtils.getMessage(request, checked.problem())));
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return "common/phoneFormError";
        }
        // An emptied password stays empty. One that was entered is not written into the page: it has to be entered again.
        String password = request.getParameter(PASSWORD);
        boolean emptied = "".equals(password);
        PhoneFormErrors.retry(request, address, PHONE_LABELS, KEPT_FOR_ANOTHER_TRY, emptied ? Map.of(PASSWORD, "") : Map.of());
        if (password != null && !emptied) {
            request.setAttribute("phoneRetryProviderPassword", true);
        }
        PhoneFormErrors.refuse(request, response, checked.phones(), PHONE_LABELS);
        return "common/phoneFormError";
    }
}
