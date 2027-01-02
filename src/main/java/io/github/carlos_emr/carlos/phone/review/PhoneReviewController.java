/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.review;

import java.io.IOException;
import java.io.Serial;
import java.io.Serializable;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.review.PhoneReviewViewModel.ListName;
import io.github.carlos_emr.carlos.phone.review.PhoneReviewViewModel.Query;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The review of phone numbers in the administration, and its only change: a list is marked as seen. */
@Controller
public class PhoneReviewController {

    private static final String ADDRESS = "/admin/phoneReview";

    private final PhoneReviewService reviews;

    public PhoneReviewController(PhoneReviewService reviews) {
        this.reviews = reviews;
    }

    @GetMapping(value = ADDRESS, params = "method!=markSeen")
    @RequiresPrivilege("_admin")
    public String show(@ModelAttribute PhoneReviewForm form, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) throws IOException {
        response.setHeader("Cache-Control", "no-store");
        Query query;
        try {
            query = form.toQuery();
        } catch (IllegalArgumentException _) {
            return refuse(response, HttpServletResponse.SC_BAD_REQUEST);
        }
        LogAction.log("read", "phone review", null, request);
        boolean write = reviews.mayChange(user);
        PhoneReviewViewModel page = reviews.page(user, query, write);
        if (query.record() != null && page.rows().isEmpty()) {
            return refuse(response, HttpServletResponse.SC_NOT_FOUND);
        }
        if (write && query.list().notes() && !query.history() && page.through() > 0) {
            HttpSession session = request.getSession(false);
            if (session != null) {
                String token = UUID.randomUUID().toString();
                session.setAttribute(query.list().marker(), new Seen(token, page.through()));
                model.addAttribute("seenToken", token);
            }
        }
        model.addAttribute("phoneReview", page);
        return "admin/phoneReview";
    }

    /** What was shown last in a list. The number stays on the server: a request never says up to where a list was seen. */
    private record Seen(String token, long through) implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
    }

    @PostMapping("/admin/phoneReviewMarkSeen")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String markSeen(@RequestParam ListName list, @RequestParam String seenToken, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        HttpSession session = request.getSession(false);
        response.setHeader("Cache-Control", "no-store");
        if (session == null || !list.notes() || !(session.getAttribute(list.marker()) instanceof Seen seen)
                || !seen.token().equals(seenToken)) {
            return refuse(response, HttpServletResponse.SC_BAD_REQUEST);
        }
        reviews.markSeen(list, seen.through());
        session.removeAttribute(list.marker());
        return "redirect:" + LocalAddress.of(ADDRESS).with("list", list.name());
    }

    private static String refuse(HttpServletResponse response, int status) throws IOException {
        response.sendError(status);
        return null;
    }
}
