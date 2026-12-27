/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.lifecycle.Opening.KeptDraft;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.DraftStore;
import io.github.carlos_emr.carlos.form.engine.store.DraftStore.Draft;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Private unsaved work of one user. It is offered when the form is opened again and never applied without being asked for. */
@Service
public class DraftService {
    private final DraftStore drafts;
    private final RecordLoader records;
    private final MessageComposer messages;
    private final Clock clock;

    @Autowired
    public DraftService(DraftStore drafts, RecordLoader records, MessageComposer messages) {
        this(drafts, records, messages, Clock.systemDefaultZone());
    }

    DraftService(DraftStore drafts, RecordLoader records, MessageComposer messages, Clock clock) {
        this.drafts = drafts;
        this.records = records;
        this.messages = messages;
        this.clock = clock;
    }

    /**
     * @param base revision from which the draft was started, null for a new record
     * @param patch what can still be used of it, empty when that is nothing. It is offered all the same: only the clinician
     *        throws unsaved work away
     * @param isPartly something of it is left out of the patch
     * @param notice what is different, null when it continues exactly the opened record
     */
    record Offer(RecordRef base, AnswerPatch patch, LocalDateTime saved, boolean isPartly, String notice) { }

    /**
     * A null patch explicitly discards all drafts of the editor. An empty patch clears only the editable changes. The new draft takes the place of every other
     * one of the window: of an older one that it went on with, and of one that a confirmed repeat has left. Its answers are in
     * the new one, or saved, or taken back, and would be offered again. The draft of another window of the same user is neither
     * replaced nor removed.
     *
     * @return the drafts of this window from now on
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public List<KeptDraft> keep(LoggedInInfo user, Editor editor, AnswerPatch patch) throws FormRefusal {
        Opening opening = editor.opening();
        FormPlan plan = opening.plan();
        RecordRef base = opening.record() == null ? null : opening.record().ref();
        if (patch == null) {
            discard(drafts, editor);
            return List.of();
        }
        // The database keeps microseconds. A replacement needs a new token even within one clock tick.
        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
        for (KeptDraft own : opening.drafts()) {
            if (!own.kept().isBefore(now)) now = own.kept().plus(1, ChronoUnit.MICROS);
        }
        if (patch.isEmpty()) return clearEditable(editor, null, now);
        if ("off".equals(plan.behaviour().lifecycle().autosave())) throw new FormRefusal(Code.INVALID, messages.engine(opening.language(), "refusal.invalid"));
        records.requireUsable(plan, user, opening.language());
        // A late draft must not come back after its answers were saved.
        if (editor.superseded()) throw new FormRefusal(Code.STALE, messages.engine(opening.language(), "refusal.stale"));
        boolean known = patch.values().keySet().stream().allMatch(item -> plan.questions().containsKey(item) && plan.questions().get(item).group() == null)
                && patch.rows().entrySet().stream().allMatch(entry -> plan.groups().containsKey(entry.getKey())
                && entry.getValue().stream().allMatch(row -> plan.groups().get(entry.getKey()).items().containsAll(row.values().keySet())));
        if (!known) throw new FormRefusal(Code.INVALID, messages.engine(opening.language(), "refusal.invalid"));
        KeptDraft before = opening.drafts().stream().filter(own -> Objects.equals(own.base(), base)).findFirst().orElse(null);
        String fingerprint = opening.record() == null ? null : opening.record().fingerprint();
        String manifest = plan.manifest();
        AnswerPatch storedPatch = patch;
        boolean stillPartly = false;
        if (before != null && before.isPartly()) {
            Draft existing = existingDraft(editor, before);
            storedPatch = preserveExcluded(opening, existing, patch);
            stillPartly = !storedPatch.equals(usable(opening, existing, storedPatch));
            if (stillPartly) {
                fingerprint = existing.fingerprint();
                manifest = existing.manifest();
            }
        }
        // A reopened editor owns only the newest draft. Leave just the excluded answers on older revisions
        // and keep the current edits strictly newer so that reopening offers them first.
        var own = clearEditable(editor, before, now);
        if (!own.isEmpty()) now = now.plus(1, ChronoUnit.MICROS);
        var draft = new Draft(base, fingerprint, manifest, opening.day(), now, storedPatch);
        if (!drafts.keep(editor.securityNo(), editor.providerNo(), opening.demographicNo(), plan.id(), draft, before == null ? null : before.kept())) {
            throw otherDraft(opening);
        }
        own.add(new KeptDraft(base, now, stillPartly));
        return own;
    }

    /** Clear only what could be restored. The draft being replaced is merged separately. */
    private List<KeptDraft> clearEditable(Editor editor, KeptDraft replacing, LocalDateTime now) throws FormRefusal {
        Opening opening = editor.opening();
        var remaining = new ArrayList<KeptDraft>();
        for (KeptDraft own : opening.drafts()) {
            if (own.equals(replacing)) continue;
            if (!own.isPartly()) {
                discard(drafts, editor, own);
                continue;
            }
            Draft existing = existingDraft(editor, own);
            AnswerPatch excluded = preserveExcluded(opening, existing, AnswerPatch.NONE);
            if (excluded.equals(existing.patch())) {
                remaining.add(own);
                continue;
            }
            if (excluded.isEmpty()) {
                discard(drafts, editor, own);
                continue;
            }
            var updated = new Draft(own.base(), existing.fingerprint(), existing.manifest(), existing.openingDay(), now, excluded);
            if (!drafts.keep(editor.securityNo(), editor.providerNo(), opening.demographicNo(), opening.plan().id(), updated, own.kept())) {
                throw otherDraft(opening);
            }
            remaining.add(new KeptDraft(own.base(), now, true));
        }
        return remaining;
    }

    private Draft existingDraft(Editor editor, KeptDraft own) throws FormRefusal {
        Opening opening = editor.opening();
        return drafts.find(editor.securityNo(), opening.demographicNo(), opening.plan().id()).stream()
                .filter(candidate -> Objects.equals(candidate.base(), own.base()) && candidate.kept().equals(own.kept()))
                .findFirst().orElseThrow(() -> otherDraft(opening));
    }

    private FormRefusal otherDraft(Opening opening) {
        return new FormRefusal(Code.CONFLICT, messages.engine(opening.language(), "refusal.otherDraft"));
    }

    /** Keeps excluded values and rows of an existing partial draft alongside new edits until replaced or saved/discarded. */
    private AnswerPatch preserveExcluded(Opening opening, Draft draft, AnswerPatch current) throws FormRefusal {
        AnswerPatch existing = draft.patch();
        AnswerPatch usableBefore = usable(opening, draft, existing);
        var values = new LinkedHashMap<String, Answer>();
        existing.values().forEach((item, answer) -> {
            if (!usableBefore.values().containsKey(item)) values.put(item, answer);
        });
        values.putAll(current.values());
        var rows = new LinkedHashMap<String, List<Answers.Row>>();
        existing.rows().forEach((group, list) -> {
            if (!usableBefore.rows().containsKey(group)) rows.put(group, list);
        });
        // A group patch replaces all rows. The editor never received the excluded rows,
        // so even matching row keys cannot establish which answers it meant to replace.
        if (current.rows().keySet().stream().anyMatch(rows::containsKey)
                || current.values().keySet().stream().anyMatch(opening.unavailable()::contains)) {
            throw new FormRefusal(Code.CONFLICT, messages.engine(opening.language(), "refusal.draftOverlap"));
        }
        rows.putAll(current.rows());
        return new AnswerPatch(values, rows);
    }

    /** Removes the drafts of one window, after its answers were saved or thrown away. */
    static void discard(DraftStore drafts, Editor editor) {
        editor.opening().drafts().forEach(own -> discard(drafts, editor, own));
    }

    private static void discard(DraftStore drafts, Editor editor, KeptDraft own) {
        Opening opening = editor.opening();
        drafts.discard(editor.securityNo(), opening.demographicNo(), opening.plan().id(), own.base(), own.kept());
    }

    /**
     * Removes the drafts of one window after a repeated request found its answers saved. While nobody knew whether they are, the
     * clinician can have gone on and the page can have kept a newer draft. It then holds answers that no record has, and stays
     * until the page has said what is still unsaved.
     *
     * @return the drafts that this window still has
     */
    static List<KeptDraft> discardSaved(DraftStore drafts, Editor editor, SaveRequest request) {
        Opening opening = editor.opening();
        var saved = new HashMap<>(request.patch().values());
        // Of a chart value that was taken over, the request has only the name.
        request.refreshItems().forEach(item -> saved.putIfAbsent(item, opening.refresh().get(item)));
        var left = new ArrayList<KeptDraft>();
        for (Draft draft : drafts.find(editor.securityNo(), opening.demographicNo(), opening.plan().id())) {
            KeptDraft kept = opening.drafts().stream().filter(own -> Objects.equals(own.base(), draft.base()) && own.kept().equals(draft.kept())).findFirst().orElse(null);
            if (kept == null) continue;
            AnswerPatch expected = kept.isPartly() ? usable(opening, draft, draft.patch()) : draft.patch();
            boolean isSaved = saved.entrySet().containsAll(expected.values().entrySet())
                    && request.patch().rows().entrySet().containsAll(expected.rows().entrySet());
            if (isSaved) discard(drafts, editor, kept);
            else left.add(kept);
        }
        return left;
    }

    /** The newest draft of this user that belongs to the opened record, or to an earlier revision of it. */
    Offer offer(int securityNo, FormPlan plan, String language, int demographicNo, StoredRecord record, Set<String> unavailable) {
        RecordRef opened = record == null ? null : record.ref();
        for (Draft draft : drafts.find(securityNo, demographicNo, plan.id())) {
            boolean own = Objects.equals(draft.base(), opened);
            if (!own && !isEarlier(plan, demographicNo, draft.base(), record)) continue;
            boolean exact = own && sameVersion(plan, record, draft);
            // Site mappings and unreadable answers can change even when the release and record are unchanged.
            AnswerPatch usable = usable(plan, draft.patch(), own, exact, unavailable);
            boolean partly = !usable.equals(draft.patch());
            String warning = exact && !partly ? null : notice(plan, language, draft, usable, exact);
            return new Offer(draft.base(), usable, draft.kept(), partly, warning);
        }
        return null;
    }

    /** The page does not show what is left out, and the save of the rest removes it. So the sentence names each question of it. */
    private String notice(FormPlan plan, String language, Draft draft, AnswerPatch usable, boolean exact) {
        List<String> leftOut = Stream.concat(draft.patch().values().keySet().stream().filter(item -> !usable.values().containsKey(item)),
                draft.patch().rows().keySet().stream().filter(group -> !usable.rows().containsKey(group))).toList();
        List<String> named = leftOut.stream().filter(item -> plan.questions().containsKey(item) || plan.groups().containsKey(item)).toList();
        if (exact) {
            return messages.engine(language, "notice.draftUnavailable", draft.kept().toLocalDate(), messages.eachQuestion(plan, language, named));
        }
        boolean isUnusable = usable.isEmpty();
        String fits = isUnusable ? "notice.draftUnusable" : leftOut.isEmpty() ? "notice.draftOlder" : "notice.draftPartly";
        var sentences = new ArrayList<String>();
        sentences.add(messages.engine(language, fits, draft.kept().toLocalDate()));
        if (!named.isEmpty()) {
            sentences.add(messages.engine(language, isUnusable ? "notice.draftHolds" : "notice.draftLeftOut", messages.eachQuestion(plan, language, named)));
        }
        if (named.size() < leftOut.size()) sentences.add(messages.engine(language, "notice.draftGone"));
        return String.join(" ", sentences);
    }

    /** Page of its first change in the order of the form, null when the form has no pages. */
    static String page(FormPlan plan, AnswerPatch patch) {
        return plan.questions().values().stream().filter(question -> patch.values().containsKey(question.linkId())
                || question.group() != null && patch.rows().containsKey(question.group())).map(Question::page).filter(Objects::nonNull).findFirst().orElse(null);
    }

    private boolean isEarlier(FormPlan plan, int demographicNo, RecordRef base, StoredRecord record) {
        if (record == null) return false;
        if (base == null) return plan.registration().longitudinal();
        return base.source().equals(record.ref().source()) && record.ref().equals(records.backend(plan).newest(plan, demographicNo, base));
    }

    private static boolean sameVersion(FormPlan plan, StoredRecord record, Draft draft) {
        return draft.manifest().equals(plan.manifest()) && (record == null || record.fingerprint().equals(draft.fingerprint()));
    }

    private static AnswerPatch usable(Opening opening, Draft draft, AnswerPatch patch) {
        StoredRecord record = opening.record();
        boolean own = Objects.equals(draft.base(), record == null ? null : record.ref());
        return usable(opening.plan(), patch, own, own && sameVersion(opening.plan(), record, draft), opening.unavailable());
    }

    /** Changes that still mean the same. Rows of another revision can have other neighbours, so they are not carried over. */
    private static AnswerPatch usable(FormPlan plan, AnswerPatch patch, boolean sameRecord, boolean exact, Set<String> unavailable) {
        // On the very same release and record the clinician can resume even an unfinished answer.
        if (exact && unavailable.isEmpty()) return patch;
        var values = new LinkedHashMap<>(patch.values());
        values.entrySet().removeIf(entry -> unavailable.contains(entry.getKey()) || !exact && !fits(plan, entry.getKey(), null, entry.getValue()));
        var rows = new LinkedHashMap<String, List<Answers.Row>>();
        if (sameRecord) {
            patch.rows().forEach((group, list) -> {
                if (plan.groups().containsKey(group) && list.stream().allMatch(row -> row.values().entrySet().stream()
                        .allMatch(entry -> !unavailable.contains(entry.getKey()) && (exact || fits(plan, entry.getKey(), group, entry.getValue()))))) {
                    rows.put(group, list);
                }
            });
        }
        return new AnswerPatch(values, rows);
    }

    private static boolean fits(FormPlan plan, String item, String group, Answer answer) {
        Question question = plan.questions().get(item);
        if (question == null || !Objects.equals(question.group(), group) || AnswerValues.broken(question, AnswerValues.written(question, null, answer)) != null) return false;
        // A command can have changed a read-only answer together with one that was typed, such as the day of a new weight.
        return !question.readOnly() || PlanIndex.of(plan).commandTargets().contains(item);
    }
}
