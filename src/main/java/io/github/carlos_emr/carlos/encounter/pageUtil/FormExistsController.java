/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.history.HistoryEntry;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.io.IOException;
import java.util.Set;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/** Read-only, chart-specific check before opening a blank longitudinal encounter form. */
@PageController
public class FormExistsController extends PageSupport {
    // Forms that are not packages yet. Snapshot forms deliberately start blank. Caregiver is longitudinal too (#3354).
    private static final Set<String> LONGITUDINAL = Set.of(
            "formCaregiver", "formRourke", "formRourke2006", "formRourke2009", "formRourke2017", "formRourke2020",
            "formGrowth0_36", "formGrowthChart", "formBCAR", "formBCAR2007", "formBCAR2012",
            "formBCAR2020", "formBCHP", "formBCClientChartChecklist", "formchf",
            "formPalliativeCare", "formPeriMenopausal", "formMentalHealth", "formImmunAllergy");
    private final FormCatalog formCatalog;
    private final SecurityInfoManager securityInfoManager;
    private final FormHistory formHistory;

    public FormExistsController(FormCatalog formCatalog, SecurityInfoManager securityInfoManager,
            FormHistory formHistory) {
        this.formCatalog = formCatalog;
        this.securityInfoManager = securityInfoManager;
        this.formHistory = formHistory;
    }

    @RequestMapping(path = "/encounter/formExists", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        var request = CurrentRequest.getRequest();
        var response = CurrentRequest.getResponse();
        response.setHeader("Cache-Control", "no-store");
        if (!"GET".equals(request.getMethod())) {
            response.setHeader("Allow", "GET");
            response.sendError(405);
            return NONE;
        }
        String patient = request.getParameter("demographicNo");
        String appointment = request.getParameter("appointmentNo");
        String name = request.getParameter("formname");
        if (!validInput(patient, appointment, name)) {
            response.sendError(400);
            return NONE;
        }
        var loggedIn = LoggedInInfo.getLoggedInInfoFromSession(request);
        String right = formCatalog.byName(name).map(FormPlan::right).orElse(Registration.FORM);
        if (!securityInfoManager.hasPrivilege(loggedIn, right, "r", patient)) {
            throw new SecurityException("missing required sec object (" + right + ")");
        }
        ObjectMapper mapper = new ObjectMapper();
        ObjectNode result = findExisting(mapper, loggedIn, patient, name, appointment, request.getContextPath());
        response.setContentType("application/json;charset=UTF-8");
        mapper.writeValue(response.getWriter(), result);
        return NONE;
    }

    private static boolean validInput(String patient, String appointment, String name) {
        return patient != null && patient.matches("[1-9]\\d{0,9}") && Long.parseLong(patient) <= Integer.MAX_VALUE
                && name != null && !name.isBlank() && name.length() <= 255
                && (appointment == null || appointment.isEmpty() || "-1".equals(appointment)
                    || (appointment.matches("\\d{1,10}") && Long.parseLong(appointment) <= Integer.MAX_VALUE));
    }

    /** Whether the menu item {@code name} starts a form that is continued rather than repeated and that this chart already has. */
    private ObjectNode findExisting(ObjectMapper mapper, LoggedInInfo user, String patient, String name,
                                           String appointment, String contextPath) {
        ObjectNode result = mapper.createObjectNode().put("exists", false);
        int chart = Integer.parseInt(patient);
        // A history that cannot be read fails the check, so that nobody starts a second record without knowing it.
        var newest = formHistory.records(user, chart, name).stream()
                .filter(saved -> saved.demographicNo() == chart).findFirst();
        if (newest.filter(this::isLongitudinal).isPresent()) {
            var saved = newest.get();
            result.put("exists", true);
            result.put("windowName", NavBarDisplayDAO.popupWindowHash(saved.label() + patient + EctDisplayFormController.edited(saved)) + "started");
            result.put("url", contextPath + saved.latestUrl()
                    + (appointment != null && !appointment.isEmpty() ? "&appointmentNo=" + appointment : ""));
        }
        return result;
    }

    private boolean isLongitudinal(HistoryEntry saved) {
        return formCatalog.active(saved.form()).map(plan -> plan.registration().longitudinal())
                .orElseGet(() -> LONGITUDINAL.contains(saved.ref().source()));
    }
}
