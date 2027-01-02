/* Copyright (c) 2026 CARLOS Contributors. GPL version 3 or later. */
package io.github.carlos_emr.carlos.fax.core;

import io.github.carlos_emr.carlos.fax.util.PdfCoverPageCreator;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;

/** Native fields posted by both fax cover forms, including rows returned for correction. */
public final class FaxCoverForm {
    private FaxCoverForm() {}

    public static List<FaxRecipient> nativeCopies(HttpServletRequest request) {
        String[] names = request.getParameterValues("additionalRecipient_name");
        String[] numbers = request.getParameterValues("additionalRecipient_fax");
        int count = Math.max(names == null ? 0 : names.length, numbers == null ? 0 : numbers.length);
        var copies = new ArrayList<FaxRecipient>(count);
        for (int i = 0; i < count; i++) {
            String name = names != null && i < names.length ? names[i] : "";
            String number = numbers != null && i < numbers.length ? numbers[i] : "";
            if (!name.isBlank() || !number.isBlank()) copies.add(new FaxRecipient(name, number));
        }
        return copies;
    }

    public static String providerRefusal(HttpServletRequest request) {
        return LocaleUtils.getMessage(LocaleUtils.resolveBundleLocale(request), "coverPage.msg.providerCannotDial");
    }

    /** @return what to tell the sender when the cover page cannot show the whole note, or null when it can */
    public static String noteRefusal(HttpServletRequest request, String note) {
        return new PdfCoverPageCreator(note).noteFits() ? null
                : LocaleUtils.getMessage(LocaleUtils.resolveBundleLocale(request), "coverPage.msg.noteTooLong");
    }

    /** Only called after the controller verifies access to the source record and preview. */
    public static String correction(HttpServletRequest request, String message, String name, String fax,
                                    String sender, List<FaxRecipient> copies) {
        request.setAttribute("faxCorrection", message);
        request.setAttribute("professionalSpecialistName", name);
        request.setAttribute("fax", fax);
        request.setAttribute("faxAccount", sender);
        request.setAttribute("correctionCopies", copies);
        return "preview";
    }
}
