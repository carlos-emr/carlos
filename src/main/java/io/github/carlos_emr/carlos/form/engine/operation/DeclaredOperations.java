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

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * Names and types of all operations, link targets and facts, without the application around them. A package can be verified
 * against them on the command line. The running application uses the same declarations, so the two cannot differ.
 */
public final class DeclaredOperations {
    static final List<Contract> CONTRACTS = List.of(
            MeasurementLatestOperation.CONTRACT, MeasurementHistoryOperation.CONTRACT, MeasurementTypeOperation.CONTRACT,
            MeasurementAppendOperation.CONTRACT, MedicationListOperation.CONTRACT, MedicationReviewOperation.CONTRACT, WrittenRepeatsOperation.CONTRACT, AllergyListOperation.CONTRACT, IssueListOperation.CONTRACT, NoteByIssueOperation.CONTRACT,
            PreventionListOperation.CONTRACT, PreventionAppendOperation.CONTRACT, PreventionRetireOperation.CONTRACT, EpisodeCurrentOperation.CONTRACT,
            EpisodeListOperation.CONTRACT, EpisodeAdvanceOperation.CONTRACT, LabResultsOperation.CONTRACT, LinkedReportOperation.CONTRACT, RequisitionLinkOperation.CONTRACT, BillingEmployersOperation.CONTRACT, BillingClaimsOperation.CONTRACT,
            BillingServicesOperation.CONTRACT, ClaimReportOperation.CONTRACT, ProviderDirectoryOperation.CONTRACT, SpecialistDirectoryOperation.CONTRACT,
            LetterheadOperation.CONTRACT, CodeSearchOperation.CONTRACT, PresetAnswersOperation.CONTRACT, CareTeamOperation.CONTRACT,
            EncounterAppendOperation.CONTRACT, FormEarlierOperation.CONTRACT, FormRecordedOperation.CONTRACT,
            OrderingPractitionerOperation.CONTRACT);

    private DeclaredOperations() { }

    /** Catalogue that answers what exists. Its operations and addresses cannot be used. */
    public static OperationCatalogue catalogue() {
        var operations = new TreeMap<String, FormOperation>();
        CONTRACTS.forEach(contract -> operations.put(contract.id(), contract));
        return new OperationCatalogue() {
            @Override
            public Optional<FormOperation> find(String id) {
                return Optional.ofNullable(operations.get(id));
            }

            @Override
            public Set<String> ids() {
                return operations.keySet();
            }

            @Override
            public Map<String, FormOperation.Port> link(String target) {
                return DeclaredOperations.link(target);
            }

            @Override
            public Optional<String> url(String target, Map<String, Object> parameters, OperationContext context) {
                throw new UnsupportedOperationException("Addresses exist only in the application");
            }
        };
    }

    /** Facts that answer their type. They cannot be read. */
    public static FactSource facts() {
        return new FactSource() {
            @Override
            public ValueType type(String name) {
                return ChartFacts.declared(name);
            }

            @Override
            public boolean isNumber(String name) {
                return ChartFacts.declaredNumber(name);
            }

            @Override
            public Map<String, Object> read(OperationContext context, Set<String> names) {
                throw new UnsupportedOperationException("Facts exist only in the application");
            }
        };
    }

    static Map<String, FormOperation.Port> link(String target) {
        var known = Links.TARGETS.get(target);
        return known == null ? null : known.parameters();
    }
}
