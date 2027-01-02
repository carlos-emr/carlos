// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.commn.web;

import java.io.Serializable;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import org.springframework.web.util.WebUtils;

import jakarta.servlet.http.HttpSession;

/**
 * The referral doctors whose labels a user wants to print. The list is kept in the session, and more than one window can
 * change it: a stored list is never changed but replaced, and each has a number.
 */
final class ReferralLabelChecklist {

    /** Bounds the work of one print. */
    static final int MAX_LABELS_PER_BATCH = 200;
    static final String REVISION_HEADER = "X-Carlos-Checklist-Revision";
    private static final String SELECTION = "billingReferralAdminCheckList";

    private final HttpSession session;

    private ReferralLabelChecklist(HttpSession session) {
        this.session = session;
    }

    static ReferralLabelChecklist of(HttpSession session) {
        return new ReferralLabelChecklist(session);
    }

    /** What the page shows of a doctor. */
    public record Label(int id, String formattedName) implements Serializable {
    }

    record Selection(long revision, List<Label> labels) implements Serializable {

        List<Integer> doctors() {
            return labels.stream().map(Label::id).toList();
        }
    }

    enum Answer { CHANGED, OUTDATED, FULL }

    /** @param selection is the list after the change, or the one that stays because of a refusal */
    record Result(Answer answer, Selection selection) {
    }

    Selection selection() {
        return session.getAttribute(SELECTION) instanceof Selection stored ? stored : new Selection(0, List.of());
    }

    Result clear(long revision) {
        return change(revision, _ -> List.of());
    }

    Result remove(long revision, int doctor) {
        return change(revision, labels -> labels.stream().filter(label -> label.id() != doctor).toList());
    }

    Result add(long revision, Label added) {
        return change(revision, labels -> labels.stream().anyMatch(label -> label.id() == added.id())
                ? labels : Stream.concat(labels.stream(), Stream.of(added)).toList());
    }

    /** The number grows also when nothing changes, because an older request may still arrive. */
    private Result change(long revision, UnaryOperator<List<Label>> change) {
        synchronized (WebUtils.getSessionMutex(session)) {
            Selection stored = selection();
            if (stored.revision() != revision) {
                return new Result(Answer.OUTDATED, stored);
            }
            List<Label> labels = change.apply(stored.labels());
            if (labels.size() > MAX_LABELS_PER_BATCH) {
                return new Result(Answer.FULL, stored);
            }
            Selection changed = new Selection(revision + 1, labels);
            session.setAttribute(SELECTION, changed);
            return new Result(Answer.CHANGED, changed);
        }
    }
}
