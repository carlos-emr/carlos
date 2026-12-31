/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.billing.CA;

import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Static entry to {@link BillingPatientNameLoader} for the billing page of British Columbia ({@code billStatus.jsp}) and the
 * setup of its bill. Everything else receives the loader.
 *
 * @since 2026-11-09
 */
public final class BillingPatientContext {

    private BillingPatientContext() { }

    /** The name in the record of the patient. */
    public record Names(int demographicNo, String last, String first) {
        public String formatted() { return last + ", " + first; }
    }

    public static String name(HttpServletRequest request) {
        return SpringUtils.getBean(BillingPatientNameLoader.class).name(request);
    }

    public static Names names(HttpServletRequest request, String id) {
        return SpringUtils.getBean(BillingPatientNameLoader.class).names(request, id);
    }
}
