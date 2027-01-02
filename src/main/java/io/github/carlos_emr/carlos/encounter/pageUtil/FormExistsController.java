/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.history.HistoryEntry;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/** Tells the chart, before it opens a blank form that is continued over the years, whether the patient has one already. */
@Controller
public class FormExistsController {
    // Forms that are not packages yet. Snapshot forms deliberately start blank. Caregiver is longitudinal too (#3354).
    private static final Set<String> LONGITUDINAL = Set.of(
            "formCaregiver", "formRourke", "formRourke2006", "formRourke2009", "formRourke2017", "formRourke2020",
            "formGrowth0_36", "formGrowthChart", "formBCAR", "formBCAR2007", "formBCAR2012",
            "formBCAR2020", "formBCHP", "formBCClientChartChecklist", "formchf",
            "formPalliativeCare", "formPeriMenopausal", "formMentalHealth", "formImmunAllergy");
    private static final int MAX_NAME_LENGTH = 255;

    private final FormCatalog formCatalog;
    private final SecurityInfoManager securityInfoManager;
    private final FormHistory formHistory;

    public FormExistsController(FormCatalog formCatalog, SecurityInfoManager securityInfoManager,
            FormHistory formHistory) {
        this.formCatalog = formCatalog;
        this.securityInfoManager = securityInfoManager;
        this.formHistory = formHistory;
    }

    /** @param appointmentNo the visit that the chart was opened for; -1 if there is none */
    @GetMapping("/encounter/formExists")
    @RequiresSignIn("checks the right of the form for the patient")
    public void check(@RequestParam(defaultValue = "") String formname,
                      @RequestParam(required = false) Integer appointmentNo,
                      HttpServletRequest request, LoggedInInfo user, HttpServletResponse response) throws IOException {
        String patient = EncounterPatientContext.requireDemographicNo(request);
        if (formname.isBlank() || formname.length() > MAX_NAME_LENGTH || appointmentNo != null && appointmentNo < -1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        String right = formCatalog.byName(formname).map(FormPlan::right).orElse(Registration.FORM);
        if (!securityInfoManager.hasPrivilege(user, right, SecurityInfoManager.READ, patient)) {
            throw new SecurityException("missing required sec object (" + right + ")");
        }
        String visit = appointmentNo == null ? "" : "&appointmentNo=" + appointmentNo;
        JsonResponseWriter.write(response, newest(user, patient, formname).filter(this::isLongitudinal)
                .map(saved -> new Answer(true, StartedFormWindow.name(saved, patient),
                        request.getContextPath() + saved.latestUrl() + visit))
                .orElse(Answer.NONE));
    }

    /** A history that cannot be read fails the check, so that nobody starts a second record without knowing it. */
    private Optional<HistoryEntry> newest(LoggedInInfo user, String patient, String formname) {
        int chart = Integer.parseInt(patient);
        return formHistory.records(user, chart, formname).stream()
                .filter(saved -> saved.demographicNo() == chart).findFirst();
    }

    private boolean isLongitudinal(HistoryEntry saved) {
        return formCatalog.active(saved.form()).map(plan -> plan.registration().longitudinal())
                .orElseGet(() -> LONGITUDINAL.contains(saved.ref().source()));
    }

    /** The names are those that formOpenGuard.js reads. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record Answer(boolean exists, String windowName, String url) {
        static final Answer NONE = new Answer(false, null, null);
    }
}
