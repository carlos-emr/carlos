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

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.AbstractCodeSystemDao;
import io.github.carlos_emr.carlos.commn.dao.CodeSystemDaoResolver;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import org.apache.commons.lang3.EnumUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;

/** The disease registry of a patient: adds diagnoses, resolves or deletes them, and corrects when they began. */
@Controller
public class DxResearchController {

    private static final String PAGE = "oscarResearch/oscarDxResearch/dxResearch";
    private static final String REDIRECT = "redirect:";

    /** Refuses a day the calendar does not have, where a lenient parser takes a day of the next month. */
    private static final DateTimeFormatter CALENDAR_DAY = DateTimeFormatter.ofPattern("uuuu-M-d", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);

    private final SecurityInfoManager securityInfoManager;
    private final DxresearchDAO dxresearchDAO;
    private final CodeSystemDaoResolver codeSystemDaoResolver;
    private final PartialDateDao partialDateDao;

    public DxResearchController(SecurityInfoManager securityInfoManager, DxresearchDAO dxresearchDAO,
            CodeSystemDaoResolver codeSystemDaoResolver, PartialDateDao partialDateDao) {
        this.securityInfoManager = securityInfoManager;
        this.dxresearchDAO = dxresearchDAO;
        this.codeSystemDaoResolver = codeSystemDaoResolver;
        this.partialDateDao = partialDateDao;
    }

    /** Adds the clicked, checked or typed diagnoses and returns to the patient’s registry. */
    @PostMapping(path = "/oscarResearch/oscarDxResearch/dxResearch", params = "!forwardTo")
    @RequiresPrivilege(value = "_dxresearch", level = SecurityInfoManager.WRITE)
    public String add(HttpServletRequest request, LoggedInInfo user, @Valid @ModelAttribute DxResearchForm form,
            BindingResult problems, Model model, PageMessages messages) {
        String patient = patientToAddTo(form.demographicNo(), user);
        refuseIfMalformed(problems);
        addAll(request, user, patient, form.diagnoses(), messages);
        if (messages.hasErrors()) {
            model.addAttribute("quickList", form.quickList());
            return pageWithMessages(request, user, patient, form.providerNo());
        }
        return REDIRECT + registry(patient, form.providerNo());
    }

    /**
     * Adds the diagnoses that were ticked in the quick code list of the Ontario billing review. The script of that page
     * puts the answer in the place of the list.
     */
    @PostMapping("/oscarResearch/oscarDxResearch/dxResearchAddFromQuickCodeList")
    @RequiresPrivilege(value = "_dxresearch", level = SecurityInfoManager.WRITE)
    public String addFromQuickCodeList(HttpServletRequest request, LoggedInInfo user,
            @Valid @ModelAttribute DxResearchQuickCodeListForm form, BindingResult problems, PageMessages messages) {
        String patient = patientToAddTo(form.demographicNo(), user);
        refuseIfMalformed(problems);
        addAll(request, user, patient, form.getDiagnoses(), messages);
        if (messages.hasErrors()) {
            return pageWithMessages(request, user, patient, user.getLoggedInProviderNo());
        }
        return REDIRECT + LocalAddress.of("/oscarResearch/oscarDxResearch/ViewQuickCodeList").with("demographicNo", patient);
    }

    /** Resolves or deletes a diagnosis (status {@code C} or {@code D}), or corrects the day on which it began. */
    @PostMapping("/oscarResearch/oscarDxResearch/dxResearchUpdate")
    @RequiresPrivilege(value = "_dxresearch", level = SecurityInfoManager.UPDATE)
    public String update(HttpServletRequest request, LoggedInInfo user, @ModelAttribute DxResearchUpdateForm form,
            PageMessages messages) {
        String patient = PatientRecordAccess.canonicalizePositiveDemographicNo(form.demographicNo());
        if (patient == null || !isNumber(form.did()) || !isNumber(form.providerNo())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        PatientRecordAccess.require(securityInfoManager, user, patient, "_dxresearch", SecurityInfoManager.UPDATE);
        Dxresearch diagnosis = dxresearchDAO.find(ConversionUtils.fromIntString(form.did()));
        if (diagnosis == null || !Integer.valueOf(patient).equals(diagnosis.getDemographicNo())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if ("C".equals(form.status()) || "D".equals(form.status())) {
            diagnosis.setStatus(form.status().charAt(0));
        }
        // One form serves Update, Resolve and Delete, and the last two post no date: then the stored
        // date and its precision stay as they are.
        String typedDate = StringUtils.trimToEmpty(form.startdate());
        if (diagnosis.getStatus() == 'A' && !typedDate.isEmpty()) {
            String submitted = typedDate.replace('/', '-');
            LocalDate startDate = firstDay(submitted);
            if (startDate == null) {
                messages.addError("oscarResearch.oscarDxResearch.dxResearch.msgStartDateNotSaved", typedDate);
                return pageWithMessages(request, user, patient, form.providerNo());
            }
            diagnosis.setStartDate(java.sql.Date.valueOf(startDate));
            partialDateDao.setPartialDate(submitted, PartialDate.DXRESEARCH, diagnosis.getId(), PartialDate.DXRESEARCH_STARTDATE);
        }
        diagnosis.setUpdateDate(new Date());
        dxresearchDAO.merge(diagnosis);
        log(request, user, LogConst.UPDATE, diagnosis);
        return REDIRECT + registry(patient, form.providerNo());
    }

    private String patientToAddTo(String demographicNo, LoggedInInfo user) {
        String patient = DxSetupResearchController.canonicalPatientNo(demographicNo);
        if (patient == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        PatientRecordAccess.require(securityInfoManager, user, patient, "_dxresearch", SecurityInfoManager.WRITE);
        PatientRecordAccess.require(securityInfoManager, user, patient, "_demographic", SecurityInfoManager.READ);
        return patient;
    }

    /** No page sends a malformed pair. It is refused after the question whether the user may see this patient. */
    private static void refuseIfMalformed(BindingResult problems) {
        if (problems.hasErrors()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    private void addAll(HttpServletRequest request, LoggedInInfo user, String patient,
            List<CodedDiagnosis> diagnoses, PageMessages messages) {
        for (CodedDiagnosis diagnosis : diagnoses) {
            addDiagnosis(request, user, patient, diagnosis.codingSystem(), diagnosis.code(), messages);
        }
    }

    /** A diagnosis that the patient has, resolved or not, is active again; a new one needs a code that exists. */
    private void addDiagnosis(HttpServletRequest request, LoggedInInfo user, String patient, String codingSystem,
            String code, PageMessages messages) {
        List<Dxresearch> known = dxresearchDAO.findByDemographicNoResearchCodeAndCodingSystem(Integer.valueOf(patient),
                code, codingSystem);
        for (Dxresearch diagnosis : known) {
            diagnosis.setUpdateDate(new Date());
            diagnosis.setStatus('A');
            dxresearchDAO.save(diagnosis);
            log(request, user, LogConst.UPDATE, diagnosis);
        }
        if (!known.isEmpty()) {
            return;
        }
        if (!EnumUtils.isValidEnum(AbstractCodeSystemDao.codingSystem.class, codingSystem)
                || codeSystemDaoResolver.resolve(codingSystem).findByCode(code) == null) {
            messages.addError("errors.codeNotFound", code, codingSystem);
            return;
        }
        Dxresearch diagnosis = new Dxresearch();
        diagnosis.setDemographicNo(Integer.valueOf(patient));
        diagnosis.setStartDate(new Date());
        diagnosis.setUpdateDate(new Date());
        diagnosis.setStatus('A');
        diagnosis.setDxresearchCode(code);
        diagnosis.setCodingSystem(codingSystem);
        diagnosis.setProviderNo(user.getLoggedInProviderNo());
        dxresearchDAO.persist(diagnosis);
        log(request, user, LogConst.ADD, diagnosis);
    }

    /** The patient's number makes the entry appear on the patient's own audit page. */
    private static void log(HttpServletRequest request, LoggedInInfo user, String action, Dxresearch diagnosis) {
        LogAction.addLog(user.getLoggedInProviderNo(), action, "DX", String.valueOf(diagnosis.getId()),
                request.getRemoteAddr(), String.valueOf(diagnosis.getDemographicNo()));
    }

    /**
     * The day to store for a typed YYYY, YYYY-MM or YYYY-MM-DD (a one-digit month or day is read as
     * well), or {@code null} for any other text and for a date that does not exist.
     */
    private LocalDate firstDay(String submitted) {
        String day = partialDateDao.getFullDate(submitted);
        if (!day.matches("[1-9]\\d{3}-\\d{1,2}-\\d{1,2}")) { // NOSONAR javabugs:S2259 - getFullDate returns null only for null
            return null;
        }
        try {
            return LocalDate.parse(day, CALENDAR_DAY);
        } catch (DateTimeParseException _) {
            return null;
        }
    }

    private static boolean isNumber(String text) {
        return text != null && text.matches("\\d+");
    }

    private static LocalAddress registry(String patient, String providerNo) {
        return LocalAddress.of("/oscarResearch/dxresearch/setupDxResearch").with("demographicNo", patient)
                .with("providerNo", providerNo);
    }

    /**
     * The page once more, for the patient of the form that was sent and not for the one whom another window opened last:
     * the page writes what is sent next to the patient whom it shows (#4673).
     */
    private static String pageWithMessages(HttpServletRequest request, LoggedInInfo user, String patient, String providerNo) {
        boolean usable = providerNo != null && providerNo.matches("\\d{1,10}");
        DxSetupResearchController.publishPatient(request, patient, usable ? providerNo : user.getLoggedInProviderNo());
        return PAGE;
    }
}
