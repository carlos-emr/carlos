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
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.commn.exception.AccessDeniedException;
import io.github.carlos_emr.carlos.form.engine.contract.Contract;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * What every operation has in common: declared inputs, privileges, and what a failure becomes. A read never turns a
 * refusal or a failed query into an empty list. A write throws instead, so that the save it belongs to is rolled back.
 */
abstract class ClinicalOperation implements FormOperation {
    /** Output of every row when others exist that the user may not read. */
    static final String WITHHELD = "withheld";

    final Contract contract;
    private final SecurityInfoManager security;

    ClinicalOperation(Contract contract, SecurityInfoManager security) {
        this.contract = contract;
        this.security = security;
    }

    /** Rows without missing values, already limited and ordered. */
    abstract List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure;

    /** What a write did otherwise than the form says, or null. */
    OperationResult.Remark remark(Input input, List<Map<String, Object>> rows) {
        return null;
    }

    /** See {@link FormOperation#leftBehind}. */
    OperationResult.Remark earlierEntry(OperationContext context, Input before, Input now) {
        return null;
    }

    @Override
    public final OperationResult.Remark leftBehind(OperationContext context, Map<String, Object> before, Map<String, Object> now) {
        return earlierEntry(context, new Input(before), now == null ? null : new Input(now));
    }

    /** What the rows of a read do not say about the chart. */
    List<OperationResult.Remark> unshown(OperationContext context, Input input, List<Map<String, Object>> rows) throws OperationFailure {
        return isComplete(rows) ? List.of() : List.of(OperationResult.Remark.of("withheld"));
    }

    private static boolean isComplete(List<Map<String, Object>> rows) {
        return rows.stream().noneMatch(row -> Boolean.TRUE.equals(row.get(WITHHELD)));
    }

    /** What a plot says instead of {@link #unshown} when it is drawn without the withheld entries, see {@link OperationResult#incomplete}. Null when nobody draws them. */
    OperationResult.Remark withheld() {
        return null;
    }

    /** The chart has entries, and the user may see none of them. */
    private static final class NoneReadable extends SecurityException {
        private NoneReadable() {
            super("missing required sec object (_eChart)");
        }
    }

    static void check(Contract contract, Map<String, Object> input) throws OperationFailure {
        var missing = contract.unanswered(input);
        if (missing.isPresent()) throw OperationFailure.unanswered(missing.get());
    }

    @Override
    public final OperationResult execute(OperationContext context, Map<String, Object> input) throws OperationFailure {
        check(contract, input);
        if (kind() == Kind.WRITE) {
            requireSave(context);
            var missing = missing(context, input);
            if (missing != null) throw new SecurityException("missing required sec object (" + missing + ")");
            var values = new Input(input);
            var rows = run(context, values);
            return OperationResult.ok(rows, Stream.ofNullable(remark(values, rows)).toList());
        }
        if (missing(context, input) != null) return denied();
        try {
            var values = new Input(input);
            var rows = run(context, values);
            return new OperationResult(OperationResult.State.OK, rows, null, unshown(context, values, rows), isComplete(rows) ? null : withheld());
        } catch (NoneReadable _) {
            return new OperationResult(OperationResult.State.DENIED, List.of(), null, withheld());
        } catch (SecurityException | AccessDeniedException _) {
            return denied();
        } catch (RuntimeException failure) {
            if (context.receipt() != null) throw failure;
            // The text of the exception can name the patient, so only its class is logged.
            MiscUtils.getLogger().error("Form operation {} failed: {}", id(), failure.getClass().getName());
            return new OperationResult(OperationResult.State.FAILED, List.of(), null);
        }
    }

    /** Rows of which others can be withheld. When the user may read none of them the answer is a refusal, because no rows would say that the chart has none. */
    static List<Map<String, Object>> readable(List<Row> readable, boolean othersWithheld) {
        if (readable.isEmpty() && othersWithheld) throw new NoneReadable();
        return readable.stream().map(row -> row.put(WITHHELD, othersWithheld ? true : null).map()).toList();
    }

    private static OperationResult denied() {
        return new OperationResult(OperationResult.State.DENIED, List.of(), null);
    }

    /** First security object that the user does not have for this patient, or null. */
    private String missing(OperationContext context, Map<String, Object> input) {
        if (context.user() == null) return "_form";
        for (var needed : privileges(context.right(), input)) {
            if (!security.hasPrivilege(context.user(), needed.object(), needed.right(), context.demographicNo())) return needed.object();
        }
        boolean chart = kind() != Kind.LOOKUP;
        return chart && !security.isAllowedAccessToPatientRecord(context.user(), context.demographicNo()) ? "_demographic" : null;
    }

    /** A write belongs to one saved revision: without its transaction and receipt it could be lost or repeated. */
    private void requireSave(OperationContext context) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly() || context.receipt() == null) {
            throw new IllegalStateException(id() + " runs only while a form is being saved");
        }
    }

    /** Records a write in the audit log as part of the same save, so that neither exists without the other. */
    static void audit(OperationContext context, String action, String content, Object id) {
        LogAction.addLogStrict(context.user().getLoggedInProviderNo(), action, content, id.toString(), context.user().getIp(),
                Integer.toString(context.demographicNo()), null);
    }

    /** For what lives outside the database, such as a cache. */
    static void afterSave(Runnable work) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                work.run();
            }
        });
    }

    @Override
    public final String id() {
        return contract.id();
    }

    @Override
    public final Kind kind() {
        return contract.kind();
    }

    @Override
    public final Map<String, Port> input() {
        return contract.input();
    }

    @Override
    public final Map<String, ValueType> output() {
        return contract.output();
    }

    @Override
    public final Set<String> numbers() {
        return contract.numbers();
    }

    @Override
    public final void checkFixed(Map<String, Object> fixed) {
        contract.checkFixed(fixed);
    }

    @Override
    public final Map<String, String> explained(Map<String, Object> fixed) {
        return contract.explained(fixed);
    }

    @Override
    public final Map<String, String> reasons(Map<String, Object> fixed) {
        return contract.reasons(fixed);
    }

    @Override
    public final boolean rows() {
        return contract.rows();
    }

    @Override
    public final boolean needsRecord() {
        return contract.needsRecord();
    }

    @Override
    public final Set<String> changes() {
        return contract.changes();
    }

    @Override
    public final List<Privilege> privileges() {
        return contract.privileges();
    }

    @Override
    public final List<Privilege> privileges(String right) {
        return contract.privileges(right);
    }

    @Override
    public final List<Privilege> privileges(String right, Map<String, Object> fixed) {
        return contract.privileges(right, fixed);
    }

    @Override
    public final boolean isDetail(String name) {
        return contract.isDetail(name);
    }
}
