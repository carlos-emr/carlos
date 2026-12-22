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
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.commn.exception.AccessDeniedException;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * What every operation has in common: declared inputs, privileges, and what a failure becomes. A read never turns a
 * refusal or a failed query into an empty list. A write throws instead, so that the save it belongs to is rolled back.
 */
abstract class ClinicalOperation implements FormOperation {
    final Contract contract;
    private final SecurityInfoManager security;

    ClinicalOperation(Contract contract, SecurityInfoManager security) {
        this.contract = contract;
        this.security = security;
    }

    /** Rows without missing values, already limited and ordered. */
    abstract List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure;

    @Override
    public final OperationResult execute(OperationContext context, Map<String, Object> input) throws OperationFailure {
        contract.check(input);
        if (kind() == Kind.WRITE) {
            requireSave(context);
            var missing = missing(context);
            if (missing != null) throw new SecurityException("missing required sec object (" + missing + ")");
            return OperationResult.ok(run(context, new Input(input)));
        }
        if (missing(context) != null) return denied();
        try {
            return OperationResult.ok(run(context, new Input(input)));
        } catch (SecurityException | AccessDeniedException _) {
            return denied();
        } catch (RuntimeException failure) {
            // The text of the exception can name the patient, so only its class is logged.
            MiscUtils.getLogger().error("Form operation {} failed: {}", id(), failure.getClass().getName());
            return new OperationResult(OperationResult.State.FAILED, List.of(), null);
        }
    }

    private static OperationResult denied() {
        return new OperationResult(OperationResult.State.DENIED, List.of(), null);
    }

    /** First security object that the user does not have for this patient, or null. */
    private String missing(OperationContext context) {
        if (context.user() == null) return "_form";
        for (var needed : privileges()) {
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
    public final boolean rows() {
        return contract.rows();
    }

    @Override
    public final List<Privilege> privileges() {
        return contract.privileges();
    }
}
