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
package io.github.carlos_emr.carlos.form.structured.row;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Action;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.DateOrder;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.DoubleClick;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.ValueType;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

/** Match the complete screen and inventory to a compiled contract before any patient is loaded. */
final class NativeRowContract {
    private static final String LEGACY_EDITION = "legacy";
    private static final String PAGES = "pages";
    private static final String PENDING_CAPABILITIES = "pendingHostCapabilities";
    private static final String FORMAT = "format";
    private static final String CURRENCY_FIELDS = "currencyFields";
    private static final String INITIAL_FOCUS = "initialFocus";
    private static final String AUTHORIZES_WRITES = "authorizesWrites";
    private static final String PROFILES = "profiles";

    private NativeRowContract() {}

    static void verify(NativeRowForm form, Definition d) throws IOException {
        var bindings = d.bindings();
        require(form != null && form.id.equals(bindings.id()) && LEGACY_EDITION.equals(bindings.edition())
                && bindings.schema() == 2 && d.views().equals(form.pages())
                && form.formClass.equals(d.formClass()) && form.table.equals(d.table())
                && form.navigation().family.equals(d.family()) && bindings.visits().isEmpty() && bindings.groups().equals(form.groups())
                && bindings.resets().isEmpty() && bindings.mirrors().isEmpty(), "Unexpected native form identity");
        var expected = new HashSet<>(form.controls.keySet());
        for (var field : bindings.fields()) {
            checkField(form, field, expected);
            checkDate(form, field);
        }
        require(expected.isEmpty(), "Missing native binding");
        if (form == NativeRowForm.INVOICE) {
            require(bindings.fields().stream().anyMatch(f -> "amountBilled".equals(f.key())
                    && f.semantics().valueType() == ValueType.DECIMAL && f.semantics().integerDigits() == 0
                    && f.semantics().maxLength() == 10), "Invalid invoice amount binding");
        }
        var actions = new HashSet<>(Set.of(Action.SAVE, Action.SAVE_EXIT, Action.EXIT));
        if (form != NativeRowForm.SELF_ASSESSMENT) actions.add(Action.BROWSER_PRINT);
        require(actions.equals(Set.copyOf(bindings.actions())), "Missing or unsupported native action");
        var geometry = d.asset("assets/geometry.json");
        require(geometry != null && (form.antenatal() ? "routed" : form.navigation().mode).equals(geometry.at("/navigation/mode").asText())
                && geometry.path("navigation").has("plannerLabel") == (form == NativeRowForm.ADF_V2 || form.annual())
                && geometry.path(PAGES).size() == form.pages().size(), "Unexpected clinical screens");
        NativeAnnualWorkflow.verifyGeometry(form, geometry);
        NativeReferenceLinks.verify(form, geometry);
        NativeOrderWorkflow.verify(form, geometry, d.asset("assets/workflow.json"));
        NativeRowReferral.verify(geometry, form == NativeRowForm.LETTERHEAD);
        workflow(form, d.asset("assets/workflow.json"));
        storage(form, d.asset("assets/storage.json"));
    }

    private static void checkField(NativeRowForm form, FormBindings.Field field, Set<String> expected)
            throws IOException {
        var column = form.controls.get(field.key());
        require(column != null && expected.remove(field.key()) && column.kind() == field.kind()
                && field.page() == form.controlPages.get(field.key()) && field.readOnly() == form.readOnly(field.key())
                && java.util.Objects.equals(form.group(field.key()), field.group())
                && form.choices(field.key()).equals(field.optionValues()), "Unknown or incompatible native binding");
        if (form == NativeRowForm.LETTERHEAD && "consultTime".equals(field.key())
                || (form == NativeRowForm.MENTAL_HEALTH || form.annual() || form == NativeRowForm.CHF
                || form == NativeRowForm.INVOICE || form.growth()) && !field.readOnly() && form.dates.containsKey(field.key())) {
            var policy = field.semantics();
            require(policy.valueType() == ValueType.DATE && policy.dateOrder() == DateOrder.YEAR_FIRST
                    && policy.minYear() == 1900 && policy.maxYear() == form.maxYear() && !policy.required(),
                    "Invalid native year-first date");
        }
        if (form.antenatal() && NativeAntenatalWorkflow.height(field.key())) {
            require(field.semantics().valueType() == ValueType.DECIMAL && !field.semantics().required()
                    && field.semantics().maxLength() == 8, "Invalid antenatal fundal height binding");
        }
    }

    private static void checkDate(NativeRowForm form, FormBindings.Field field) throws IOException {
        if ((form.antenatal() || form.newborn() || form.birth() || form == NativeRowForm.HEALTH_PASSPORT
                || form == NativeRowForm.CHART_CHECKLIST
                || form == NativeRowForm.BC_INR) && form.dates.containsKey(field.key())) {
            var policy = field.semantics();
            boolean today = form.antenatal() && NativeAntenatalWorkflow.visitDate(field.key())
                    || form == NativeRowForm.CHART_CHECKLIST
                    || form == NativeRowForm.BC_INR && field.key().matches("date\\d+");
            var shortcut = today ? DoubleClick.SET_TODAY : DoubleClick.DEFAULT;
            require(policy.valueType() == ValueType.DATE && policy.dateOrder() == DateOrder.LEGACY
                    && policy.minYear() == 1900 && policy.maxYear() == form.maxYear()
                    && policy.doubleClick() == shortcut && !policy.required(),
                    "Invalid native day-first date binding");
        }
    }

    private static void workflow(NativeRowForm form, JsonNode workflow) throws IOException {
        var allowed = Set.of(FORMAT, "form", "edition", PAGES, PENDING_CAPABILITIES, "dates", "dateMaxYear",
                "timing", "providerTarget", "syncTargets", "syncTargetsByPage", "labRows", "order", "catalogues", "savedDetails",
                INITIAL_FOCUS, CURRENCY_FIELDS, "growth", "manualDates", "scores", "secondaryProvider", "observations");
        require(workflow != null && workflow.isObject()
                && workflow.propertyStream().allMatch(e -> allowed.contains(e.getKey()))
                && workflow.path(FORMAT).isInt() && workflow.path(FORMAT).intValue() == 1
                && form.id.equals(workflow.path("form").asText())
                && LEGACY_EDITION.equals(workflow.path("edition").asText())
                && workflow.path(PAGES).isArray() && workflow.path(PAGES).size() == form.pages().size()
                && workflow.path(PAGES).valueStream().allMatch(page -> page.size() == 1
                        && page.path("label").isTextual() && !page.path("label").asText().isBlank())
                && workflow.path(PENDING_CAPABILITIES).isArray()
                && workflow.path(PENDING_CAPABILITIES).isEmpty(), "Unexpected native workflow");
        NativeAnnualWorkflow.verifyWorkflow(form, workflow);
        NativeGrowthWorkflow.verify(form, workflow);
        NativeObservationWorkflow.verify(form, workflow);
        if (form == NativeRowForm.INVOICE) {
            var amounts = workflow.path(CURRENCY_FIELDS);
            require("invoiceTo".equals(workflow.path(INITIAL_FOCUS).textValue())
                    && amounts.isArray() && amounts.size() == 1 && "amountBilled".equals(amounts.path(0).textValue()),
                    "Invalid invoice rules");
        } else {
            require(!workflow.has(CURRENCY_FIELDS) && !workflow.has(INITIAL_FOCUS), "Unexpected entry rules");
        }
        NativeInrLabs.verify(workflow, form);
        NativeMentalHealth.verify(workflow, form);
        NativeAntenatalWorkflow.verify(form, workflow);
        if (form.newborn()) NativeNewbornWorkflow.verify(workflow, form);
        else if (!form.antenatal()) {
            require(!workflow.has("syncTargetsByPage"), "Unexpected multi-page chart copy");
            NativeBirthWorkflow.verify(workflow, form);
        }
        var max = workflow.path("dateMaxYear");
        require(max.isMissingNode() ? form.maxYear() == 3100 : max.isInt() && max.intValue() == form.maxYear(),
                "Unexpected native calendar range");
        var dates = workflow.path("dates");
        require((dates.isObject() || dates.isMissingNode()) && dates.size() == form.dates.size()
                && form.dates.entrySet().stream().allMatch(e -> e.getValue().equals(dates.path(e.getKey()).textValue())),
                "Unexpected native calendar rules");
    }

    private static void storage(NativeRowForm form, JsonNode spec) throws IOException {
        // No stock profile contains the optional personal-invoice table. Keep that inventory
        // intact. NativeRowStore verifies the installed table against the compiled column contract.
        if (form == NativeRowForm.INVOICE) {
            require(spec != null && form.id.equals(spec.path("id").textValue())
                    && form.table.equals(spec.at("/parent/table").textValue())
                    && spec.path(AUTHORIZES_WRITES).isBoolean() && !spec.path(AUTHORIZES_WRITES).booleanValue()
                    && "unresolved".equals(spec.path("adapter").textValue())
                    && spec.path(PROFILES).isObject() && !spec.path(PROFILES).isEmpty()
                    && spec.path(PROFILES).valueStream().allMatch(p -> p.path(form.table).isNull()),
                    "Unexpected stock invoice inventory");
            return;
        }
        storage(form.id, form.schema, spec, form);
    }

    static void visitStorage(String id, NativeRowStore.Schema schema, JsonNode spec) throws IOException {
        storage(id, schema, spec, null);
    }

    private static void storage(String id, NativeRowStore.Schema form, JsonNode spec, NativeRowForm single) throws IOException {
        require(spec != null && spec.path("schema").isInt() && spec.path("schema").intValue() == 1
                && id.equals(spec.path("id").textValue()) && LEGACY_EDITION.equals(spec.path("backend").textValue())
                && (single == NativeRowForm.GROWTH_INFANT ? "growth-0-36" : "native-row").equals(spec.path("adapter").textValue())
                && "storage-inventory".equals(spec.path("purpose").textValue())
                && spec.path(AUTHORIZES_WRITES).isBoolean() && !spec.path(AUTHORIZES_WRITES).booleanValue()
                && spec.path("related").isArray() && spec.path("related").isEmpty()
                && form.table().equals(spec.at("/parent/table").textValue())
                && form.primary().equals(spec.at("/parent/primaryKey").textValue())
                && "demographic_no".equals(spec.at("/parent/patient").textValue()), "Invalid native inventory");
        var on = spec.at("/profiles/carlos-on").path(form.table());
        var bc = spec.at("/profiles/carlos-bc").path(form.table());
        require(switch (single) {
            case null -> on.isTextual() && on.equals(bc);
            case POSITION_HAZARD, LAB_2007, LAB_2010 -> on.isTextual() && bc.isNull();
            case BCAR, BCAR2007, BCAR2012, BC_INR, CHART_CHECKLIST, BIRTH, BIRTH_2008, NEWBORN, NEWBORN_2008 -> on.isNull() && bc.isTextual();
            default -> on.isTextual() && on.equals(bc);
        }, "Unexpected provincial storage");
        var variant = spec.path("variants").path((on.isTextual() ? on : bc).textValue());
        require(form.table().equals(variant.path("name").textValue()) && "InnoDB".equals(variant.path("engine").textValue())
                && variant.path("columns").isArray(), "Incompatible native table");
        var pending = new HashSet<>(form.columns().keySet());
        for (var node : variant.path("columns")) {
            var column = form.columns().get(node.path(0).asText());
            require(node.isArray() && node.size() == 8 && column != null && pending.remove(column.name())
                    && column.type().equals(node.path(1).textValue()) && node.path(2).isBoolean()
                    && column.nullable() == node.path(2).booleanValue()
                    && form.primary().equals(column.name()) == "PRI".equals(node.path(3).textValue()),
                    "Incompatible native column");
        }
        require(pending.isEmpty(), "Incomplete native inventory");
    }

    private static void require(boolean condition, String message) throws IOException {
        if (!condition) throw new IOException(message);
    }
}
