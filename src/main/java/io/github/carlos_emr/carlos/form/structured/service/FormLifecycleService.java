/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
package io.github.carlos_emr.carlos.form.structured.service;

import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.LegacyPatchService.Edit;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Server-side policy for one form instance. All IDs and capabilities come from the
 * authorized adapter. Only an opaque editor ID and explicit edits cross the browser boundary.
 */
public final class FormLifecycleService {
    public enum Backend { LEGACY, V2 }
    public enum Operation { READ, CREATE, SAVE, CONTINUE_HISTORY, AUTOSAVE, PUBLISH, DISCARD }
    public enum Status { PUBLISHED, HISTORICAL, DRAFT, DISCARDED }

    /** The instance is reserved by the server on open, without writing a chart row. */
    public record Scope(String clinic, int patient, String form, String edition, String digest,
                        Backend backend, UUID instance) {
        public Scope {
            require(patient > 0 && present(clinic) && present(form) && present(edition) && present(digest)
                    && backend != null && instance != null, Failure.INVALID_CONTEXT);
        }
        @Override public String toString() { return "Scope[redacted]"; }
    }

    public record Actor(long securityId, String provider, String site, Integer appointment) {
        public Actor {
            require(securityId > 0 && present(provider) && present(site)
                    && (appointment == null || appointment > 0), Failure.INVALID_CONTEXT);
        }
        @Override public String toString() { return "Actor[redacted]"; }
    }

    public record Context(Scope scope, Actor actor) {
        public Context {
            require(scope != null && actor != null, Failure.INVALID_CONTEXT);
        }
        @Override public String toString() { return "Context[redacted]"; }
    }

    /**
     * The revision sequence is local to the instance, separate from native row IDs.
     * parent identifies the actual edit source. base is the published revision against
     * which the source was opened. Either can be zero for an unpublished first record.
     */
    public record Revision(Context context, long number, long parent, long base, Status status,
                           String demographicVersion, LegacyFormValues values) {
        public Revision {
            require(context != null && status != null && values != null && present(demographicVersion)
                    && number > 0 && parent >= 0 && parent < number && base >= 0 && base < number,
                    Failure.INVALID_REVISION);
            if (status == Status.HISTORICAL) {
                require(context.scope().backend() == Backend.LEGACY && parent > 0 && base > 0 && base != parent,
                        Failure.INVALID_REVISION);
            }
            if (status == Status.DRAFT || status == Status.DISCARDED) {
                require(context.scope().backend() == Backend.V2, Failure.INVALID_REVISION);
            }
        }
        @Override public String toString() { return "Revision[redacted]"; }
    }

    public record Receipt(UUID requestId, String fingerprint, long revision, Status status, Operation operation) {
        public Receipt {
            require(requestId != null && status != null && operation != null && revision > 0 && present(fingerprint),
                    Failure.INVALID_REVISION);
        }

        @Override public String toString() { return "Receipt[redacted]"; }
    }

    public enum Failure {
        INVALID_CONTEXT, INVALID_REVISION, DENIED, UNAVAILABLE, STALE, PREFILL_CHANGED,
        DRAFT_EXISTS, WRONG_OPERATION, REQUEST_REUSED, INCOMPLETE_WRITE
    }

    public static final class Rejected extends IllegalStateException {
        private static final long serialVersionUID = 1L;
        private final Failure reason;

        private Rejected(Failure reason) {
            super(reason.name());
            this.reason = reason;
        }

        public Failure reason() { return reason; }
    }

    private static boolean present(String value) {
        return value != null && !value.isBlank();
    }

    private static void require(boolean condition, Failure failure) {
        if (!condition) throw new Rejected(failure);
    }

    public interface Repository {
        /** Recheck context, serialize first saves too, commit only on successful return. */
        <T> T locked(Context context, Function<Session, T> work);
    }

    /**
     * Bound to the authorized context for one transaction. Read and lock exactly this
     * instance. Unique receipts are scoped to securityId across all instances.
     */
    public interface Session {
        /**
         * @param operation Operation requested by the current actor
         * @return boolean indicating permission in this locked context
         */
        boolean allowed(Operation operation);
        /** @return String identifying the demographic version used for the initial prefill */
        String demographicVersion();
        /** @return long identifying the latest append of any status, or zero before the first append */
        long lastRevision();
        /** @return long identifying the published chart revision, or zero when none is published */
        long chartRevision();
        /**
         * @return long identifying this actor's draft, or zero when absent. Scope includes
         *         provider, site and nullable appointment.
         */
        long draftRevision();
        /**
         * @param revision long positive revision number within this instance
         * @return Revision for that exact number, or null if unavailable. Zero never denotes a row.
         */
        Revision load(long revision);
        /**
         * @param requestId UUID of the submitted operation
         * @return Optional&lt;Receipt&gt; for this security ID and request across all instances,
         *         empty if unused. The caller must verify context and command before replay.
         */
        Optional<Receipt> receipt(UUID requestId);

        /**
         * Persist revision and receipt together. Advance last for every status. Advance
         * chart only for PUBLISHED. Point only this owner's draft at DRAFT. Clear that
         * pointer on PUBLISHED or DISCARDED. HISTORICAL must never enter a native
         * latest-by-ID query. The adapter must provide a linked historical store.
         * @param revision Revision appended under the current lock
         * @param receipt Receipt persisted atomically for this append
         */
        void append(Revision revision, Receipt receipt);
    }

    @FunctionalInterface
    public interface Validator {
        void validate(LegacyFormValues before, LegacyFormValues after, boolean firstSave,
                      boolean confirmedIncomplete);
    }

    public enum Source { INITIAL, CURRENT, HISTORY, DRAFT }

    /**
     * Private server storage format. Never accept a browser-supplied Opening or snapshot.
     * The digest detects mismatched snapshots. It does not authenticate either input.
     */
    public record Opening(UUID id, Context context, Source source, long selected, long base, long last,
                          String demographicVersion, String snapshotDigest) {
        public Opening {
            require(id != null && context != null && source != null && selected >= 0 && base >= 0
                    && selected <= last && base <= last && present(demographicVersion)
                    && present(snapshotDigest), Failure.INVALID_CONTEXT);
            require(switch (source) {
                case INITIAL -> last == 0;
                case CURRENT -> selected > 0 && selected == base;
                case HISTORY -> context.scope().backend() == Backend.LEGACY && selected > 0
                        && base > 0 && selected != base;
                case DRAFT -> context.scope().backend() == Backend.V2 && selected > base;
            }, Failure.INVALID_CONTEXT);
        }

        @Override public String toString() { return "Opening[redacted]"; }
    }

    /**
     * Keep opening() and values() together in a protected, expiring server-side store
     * under id(), scoped to the authorized user and tab. Only id() may reach the browser.
     */
    public static final class Editor {
        private final Opening opening;
        private final LegacyFormValues values;

        private Editor(Context context, Source source, long selected, long base, long last,
                       String demographicVersion, LegacyFormValues values) {
            this(new Opening(UUID.randomUUID(), context, source, selected, base, last, demographicVersion,
                    SubmissionFingerprint.snapshot(values)), values);
        }

        private Editor(Opening opening, LegacyFormValues values) {
            this.opening = opening;
            this.values = values;
        }

        public UUID id() { return opening.id(); }
        public Opening opening() { return opening; }
        public LegacyFormValues values() { return values; }

        @Override public String toString() { return "Editor[redacted]"; }
    }

    /**
     * Recover a pending editor after restart from trusted persistence ONLY. The caller
     * must reauthorize, check expiry and resolve the opaque editor ID in the server store.
     * Never reconstruct these arguments from request values or refreshed demographics.
     */
    public static Editor restore(Opening opening, LegacyFormValues trustedSnapshot) {
        require(opening != null && trustedSnapshot != null
                && opening.snapshotDigest().equals(SubmissionFingerprint.snapshot(trustedSnapshot)),
                Failure.INVALID_CONTEXT);
        return new Editor(opening, trustedSnapshot);
    }

    private final Repository repository;
    private final LegacyPatchService patches;
    private final Validator validator;

    /** Rebuild the adapter's edit permissions and validator for each authorized request. */
    public FormLifecycleService(Repository repository, LegacyPatchService patches, Validator validator) {
        this.repository = Objects.requireNonNull(repository);
        this.patches = Objects.requireNonNull(patches);
        this.validator = Objects.requireNonNull(validator);
    }

    /**
     * The supplier reads the authorized chart inside the same snapshot as the version.
     * Include persisted prefills and blank column bindings only. Hints and display-only
     * calculations are added afterwards by the assembler and never passed to this method.
     */
    public Editor openNew(Context context, Supplier<LegacyFormValues> persistedPrefills) {
        return repository.locked(context, session -> {
            authorize(session, Operation.CREATE);
            require(session.lastRevision() == 0 && session.chartRevision() == 0 && session.draftRevision() == 0,
                    Failure.STALE);
            String version = session.demographicVersion();
            require(present(version), Failure.INVALID_CONTEXT);
            var snapshot = persistedPrefills.get();
            require(snapshot != null, Failure.INVALID_CONTEXT);
            require(Objects.equals(version, session.demographicVersion()), Failure.PREFILL_CHANGED);
            return new Editor(context, Source.INITIAL, 0, 0, 0, version, snapshot);
        });
    }

    /** Explicit history, reports and exports cannot see private draft or discard snapshots. */
    public LegacyFormValues read(Context context, long revision) {
        return repository.locked(context, session -> {
            authorize(session, Operation.READ);
            return load(session, context, revision, false).values();
        });
    }

    public Editor openCurrent(Context context) {
        return open(context, Source.CURRENT, 0);
    }

    /** A distinct, intentional operation on an older revision. Never inferred from a stale tab. */
    public Editor openHistorical(Context context, long revision) {
        return open(context, Source.HISTORY, revision);
    }

    /** A stale draft stays available to its owner for review and explicit discard. */
    public Editor resumeDraft(Context context) {
        return open(context, Source.DRAFT, 0);
    }

    private Editor open(Context context, Source source, long revision) {
        return repository.locked(context, session -> {
            authorize(session, Operation.READ);
            long chart = session.chartRevision();
            long selected = switch (source) {
                case CURRENT -> chart;
                case DRAFT -> {
                    require(context.scope().backend() == Backend.V2, Failure.WRONG_OPERATION);
                    yield session.draftRevision();
                }
                case HISTORY -> {
                    require(context.scope().backend() == Backend.LEGACY && revision != chart && chart > 0,
                            Failure.WRONG_OPERATION);
                    yield revision;
                }
                case INITIAL -> throw new Rejected(Failure.WRONG_OPERATION);
            };
            var row = load(session, context, selected, source == Source.DRAFT);
            if (source == Source.CURRENT) require(row.status() == Status.PUBLISHED, Failure.INVALID_REVISION);
            long base = source == Source.DRAFT ? row.base() : chart;
            return new Editor(context, source, selected, base, session.lastRevision(),
                    row.demographicVersion(), row.values());
        });
    }

    private static Revision load(Session session, Context context, long number, boolean draft) {
        require(number > 0 && number <= session.lastRevision(), Failure.UNAVAILABLE);
        var row = session.load(number);
        require(row != null && row.number() == number && row.context().scope().equals(context.scope()),
                Failure.UNAVAILABLE);
        boolean visible = draft
                ? row.status() == Status.DRAFT && row.context().actor().equals(context.actor())
                : row.status() == Status.PUBLISHED || row.status() == Status.HISTORICAL;
        require(visible, Failure.UNAVAILABLE);
        return row;
    }

    private static void authorize(Session session, Operation operation) {
        require(session.allowed(Operation.READ)
                && (operation == Operation.READ || session.allowed(operation)), Failure.DENIED);
    }

    /**
     * The repository locks before receipt lookup and returns only after commit. A matching
     * receipt is replayed before checking mutable version pointers or chart demographics.
     * This also covers a first save that committed before the response was lost.
     */
    public Receipt submit(Context context, Editor editor, UUID requestId, Operation operation,
                          List<? extends Edit> edits, boolean confirmedIncomplete) {
        require(editor != null, Failure.INVALID_CONTEXT);
        var opening = editor.opening();
        require(opening.context().equals(context), Failure.DENIED);
        require(requestId != null && operation != null && edits != null, Failure.INVALID_CONTEXT);
        var intent = List.copyOf(edits);
        var status = destination(opening, operation);
        return repository.locked(context, session -> {
            authorize(session, operation);
            if (opening.base() == 0 && operation != Operation.DISCARD) {
                require(session.allowed(Operation.CREATE), Failure.DENIED);
            }
            var fingerprint = SubmissionFingerprint.of(opening, operation, intent, confirmedIncomplete);
            var prior = session.receipt(requestId);
            if (prior.isPresent()) {
                var receipt = prior.get();
                verifyReplay(session, receipt, requestId, fingerprint, status, operation, opening);
                return receipt;
            }
            long selected = checkSource(session, editor, operation);
            var candidate = editor.values;
            if (operation == Operation.DISCARD) {
                require(intent.isEmpty() && !confirmedIncomplete, Failure.WRONG_OPERATION);
            } else {
                candidate = patches.apply(editor.values, Long.toString(selected),
                        Long.toString(opening.selected()), intent);
                validator.validate(editor.values, candidate, opening.base() == 0, confirmedIncomplete);
            }
            long next = Math.incrementExact(session.lastRevision());
            var revision = new Revision(context, next, opening.selected(), opening.base(), status,
                    opening.demographicVersion(), candidate);
            var receipt = new Receipt(requestId, fingerprint, next, status, operation);
            long expectedChart = status == Status.PUBLISHED ? next : session.chartRevision();
            long expectedDraft = status == Status.DRAFT ? next : 0;
            session.append(revision, receipt);
            // Read through the same transaction after flushing. A partial write must roll back.
            require(session.lastRevision() == next && session.chartRevision() == expectedChart
                    && session.draftRevision() == expectedDraft && revision.equals(session.load(next))
                    && session.receipt(requestId).filter(receipt::equals).isPresent(), Failure.INCOMPLETE_WRITE);
            return receipt;
        });
    }

    private static void verifyReplay(Session session, Receipt receipt, UUID requestId, String fingerprint,
                                     Status status, Operation operation, Opening opening) {
        require(receipt.requestId().equals(requestId) && receipt.fingerprint().equals(fingerprint)
                && receipt.status() == status && receipt.operation() == operation, Failure.REQUEST_REUSED);
        var committed = session.load(receipt.revision());
        require(committed != null && committed.context().equals(opening.context())
                && committed.number() == receipt.revision() && committed.status() == status
                && committed.parent() == opening.selected() && committed.base() == opening.base()
                && committed.demographicVersion().equals(opening.demographicVersion()),
                Failure.INCOMPLETE_WRITE);
    }

    private static Status destination(Opening opening, Operation operation) {
        if (opening.source() == Source.HISTORY) {
            require(operation == Operation.CONTINUE_HISTORY, Failure.WRONG_OPERATION);
            return Status.HISTORICAL;
        }
        if (opening.context().scope().backend() == Backend.LEGACY) {
            require(operation == Operation.SAVE || operation == Operation.AUTOSAVE, Failure.WRONG_OPERATION);
            return Status.PUBLISHED;
        }
        return switch (operation) {
            case AUTOSAVE -> Status.DRAFT;
            case PUBLISH -> Status.PUBLISHED;
            case DISCARD -> {
                require(opening.source() == Source.DRAFT, Failure.WRONG_OPERATION);
                yield Status.DISCARDED;
            }
            default -> throw new Rejected(Failure.WRONG_OPERATION);
        };
    }

    private static long checkSource(Session session, Editor editor, Operation operation) {
        var opening = editor.opening();
        if (opening.source() == Source.DRAFT) {
            require(session.draftRevision() == opening.selected(), Failure.STALE);
        } else {
            require(session.draftRevision() == 0, Failure.DRAFT_EXISTS);
        }
        if (operation != Operation.DISCARD) {
            require(session.chartRevision() == opening.base(), Failure.STALE);
            if (opening.base() == 0) {
                require(opening.demographicVersion().equals(session.demographicVersion()), Failure.PREFILL_CHANGED);
            }
        }
        if (opening.source() == Source.INITIAL || opening.source() == Source.HISTORY) {
            require(session.lastRevision() == opening.last(), Failure.STALE);
        }
        if (opening.source() != Source.INITIAL) {
            var row = load(session, opening.context(), opening.selected(), opening.source() == Source.DRAFT);
            require(row.values().equals(editor.values)
                    && row.demographicVersion().equals(opening.demographicVersion())
                    && (opening.source() != Source.DRAFT || row.base() == opening.base()), Failure.STALE);
            return row.number();
        }
        return 0;
    }
}
