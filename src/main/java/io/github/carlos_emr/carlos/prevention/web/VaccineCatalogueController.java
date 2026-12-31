/* Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.prevention.web;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.CVCImmunization;
import io.github.carlos_emr.carlos.commn.model.CVCMedication;
import io.github.carlos_emr.carlos.commn.model.CVCMedicationLotNumber;
import io.github.carlos_emr.carlos.managers.CanadianVaccineCatalogueManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Answers the scripts of the prevention pages from the locally installed vaccine catalogue. */
@Controller
public class VaccineCatalogueController {

    private static final int MOST_MATCHES = 25;

    private final CanadianVaccineCatalogueManager catalogue;

    public VaccineCatalogueController(CanadianVaccineCatalogueManager catalogue) {
        this.catalogue = catalogue;
    }

    /** Finds vaccines by a part of their name or by a lot number. */
    @PostMapping("/prevention/FindVaccines")
    @RequiresPrivilege("_prevention")
    public void findVaccines(@RequestParam(defaultValue = "") String query, LoggedInInfo user, HttpServletResponse response)
            throws IOException {
        protect(response);
        if (query.trim().length() < 3 || query.length() > 100) {
            refuse(response, "Enter 3 to 100 characters");
            return;
        }
        StringBuilder matchedLot = new StringBuilder();
        List<CVCImmunization> matches = catalogue.query(query.trim(), true, true, true, false, matchedLot);
        CVCMedicationLotNumber selectedLot = matchedLot.length() == 0 ? null
                : catalogue.findByLotNumber(user, matchedLot.toString());
        String lotConcept = selectedLot == null || selectedLot.getMedication() == null ? null
                : selectedLot.getMedication().getSnomedCode();
        List<Map<String, Object>> results = new ArrayList<>();
        for (CVCImmunization item : matches) {
            if (item == null) {
                continue;
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("name", item.getPicklistName() == null ? item.getDisplayName() : item.getPicklistName());
            result.put("generic", item.isGeneric());
            result.put("snomedId", item.getSnomedConceptId());
            result.put("genericSnomedId", item.isGeneric() ? item.getSnomedConceptId() : item.getParentConceptId());
            // A name match can accompany a lot match for a different vaccine.
            // Carry the lot only on the vaccine it actually belongs to.
            result.put("lotNumber", lotConcept != null && lotConcept.equals(item.getSnomedConceptId())
                    ? matchedLot.toString() : "");
            results.add(result);
            if (results.size() == MOST_MATCHES) {
                break;
            }
        }
        JsonResponseWriter.write(response, Map.of("results", results));
    }

    /** The lots of a vaccine in the order of their numbers; the day of the expiry can be missing. */
    @PostMapping("/prevention/FindVaccineLots")
    @RequiresPrivilege("_prevention")
    public void findVaccineLots(@RequestParam(defaultValue = "") String snomedConceptId, HttpServletResponse response)
            throws IOException {
        protect(response);
        if (!snomedConceptId.matches("[0-9]{1,18}")) {
            refuse(response, "Invalid vaccine concept");
            return;
        }
        CVCMedication medication = catalogue.getMedicationBySnomedConceptId(snomedConceptId);
        List<Map<String, Object>> results = new ArrayList<>();
        if (medication != null && medication.getLotNumberList() != null) {
            for (CVCMedicationLotNumber lot : medication.getLotNumberList()) {
                if (lot.getLotNumber() == null) {
                    continue;
                }
                Map<String, Object> result = new LinkedHashMap<>();
                result.put("lotNumber", lot.getLotNumber());
                result.put("expiryDate", lot.getExpiryDate() == null ? null : Map.of(
                        "time", lot.getExpiryDate().getTime(), "date", lot.expiryDay().toString()));
                results.add(result);
            }
        }
        results.sort(Comparator.comparing(row -> (String) row.get("lotNumber")));
        JsonResponseWriter.write(response, results);
    }

    private static void protect(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
    }

    private static void refuse(HttpServletResponse response, String message) throws IOException {
        JsonResponseWriter.write(response, HttpServletResponse.SC_BAD_REQUEST, Map.of("error", message));
    }
}
