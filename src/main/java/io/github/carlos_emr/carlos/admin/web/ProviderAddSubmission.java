/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.web;

import java.io.IOException;
import java.util.Map;
import java.util.TreeMap;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.codec.digest.DigestUtils;

/**
 * Lets one rendering of the Add a Provider Record form add one provider. With automatic provider
 * numbers nothing else stops a second click: it is given a number of its own.
 *
 * <p>The page that answers the post also writes the provider. {@link ProviderAddARecordController}
 * therefore runs that page itself for a claimed submission ({@link #render}) and closes the claim
 * once it has run. The page reports when its transaction is about to commit
 * ({@link #storageStarted}) and when every write is done ({@link #saved}); both do nothing for a
 * request without a claim.</p>
 *
 * @since 2026-12-25
 */
public final class ProviderAddSubmission {

    /** Struts result of a repeat whose rendering already saved: the first save's own result page. */
    static final String SAVED_RESULT = "providerSaved";

    /** The page; also the {@code success} result of {@code admin/ProviderAddARecord}. */
    static final String VIEW = "/WEB-INF/jsp/admin/provideraddarecord.jsp";

    private static final String CLAIM_ATTRIBUTE = ProviderAddSubmission.class.getName() + ".claim";
    private static final ObjectMapper JSON = new ObjectMapper();

    private ProviderAddSubmission() { }

    static void render(HttpServletRequest request, HttpServletResponse response, FormSubmissionGuard.Claim claim)
            throws ServletException, IOException {
        request.setAttribute(CLAIM_ATTRIBUTE, claim);
        try {
            request.getRequestDispatcher(VIEW).forward(request, response);
        } finally {
            request.removeAttribute(CLAIM_ATTRIBUTE);
        }
    }

    /**
     * Called by the page inside the transaction that stores the provider, before it commits. A
     * post that never gets here (the number is in use, say) leaves its form free to be sent again.
     *
     * @param request the page's request
     */
    public static void storageStarted(HttpServletRequest request) {
        if (request.getAttribute(CLAIM_ATTRIBUTE) instanceof FormSubmissionGuard.Claim claim) {
            claim.storageStarted();
        }
    }

    /**
     * Called by the page after its last write. The sites and the billing centre are stored after
     * the provider, so a post that stops between them is not reported as complete to its repeat.
     *
     * @param request the page's request
     */
    public static void saved(HttpServletRequest request) {
        if (request.getAttribute(CLAIM_ATTRIBUTE) instanceof FormSubmissionGuard.Claim claim) {
            claim.saved(digest(request));
        }
    }

    /**
     * @param request a post of the form
     * @return a digest of what was entered; two posts add the same provider exactly when it is equal
     */
    static String digest(HttpServletRequest request) {
        Map<String, String[]> entered = new TreeMap<>(request.getParameterMap());
        entered.remove(FormSubmissionGuard.PARAMETER);
        entered.remove("CSRF-TOKEN");
        try {
            return DigestUtils.sha256Hex(JSON.writeValueAsBytes(entered));
        } catch (JsonProcessingException impossible) {
            throw new IllegalStateException("Posted text is always representable", impossible);
        }
    }
}
