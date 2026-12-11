/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.demographic.service;

import io.github.carlos_emr.carlos.commn.dao.CtlRelationshipsDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.RelationshipsDao;
import io.github.carlos_emr.carlos.commn.model.CtlRelationships;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Relationships;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes legacy demographic relationships and their reciprocal rows as one chart operation.
 *
 * @since 2026-12-11
 */
@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class DemographicRelationshipService {

    /** The result of a relationship mutation after the caller's access has been checked. */
    public enum Result {
        /** The change was applied or the same add request had already succeeded. */
        SAVED,
        /** A patient in the relationship no longer exists. */
        MISSING_PATIENT,
        /** A duplicate add identifies the selected row but cannot establish its required inverse. */
        INCOMPLETE_PAIR,
        /** Stored relationships changed or prevent an unambiguous write. */
        CONFLICT
    }

    /**
     * The relationship settings posted by the legacy contact form.
     *
     * @param relation the selected relationship type
     * @param sdm whether the contact is a substitute decision-maker
     * @param emergency whether the contact is an emergency contact
     * @param notes the relationship notes
     * @param facility the current facility identifier, or null for an unassigned facility
     */
    public record Details(String relation, boolean sdm, boolean emergency, String notes, Integer facility) {}

    private final SecurityInfoManager security;
    private final DemographicDao patients;
    private final RelationshipsDao relationships;
    private final CtlRelationshipsDao relationshipTypes;

    /**
     * Creates the service with the chart access policy and relationship DAOs.
     *
     * @param security the patient-specific access policy
     * @param patients the patient DAO used to lock both charts
     * @param relationships the stored relationships
     * @param relationshipTypes the configured inverse relationship types
     */
    public DemographicRelationshipService(SecurityInfoManager security, DemographicDao patients,
            RelationshipsDao relationships, CtlRelationshipsDao relationshipTypes) {
        this.security = security;
        this.patients = patients;
        this.relationships = relationships;
        this.relationshipTypes = relationshipTypes;
    }

    /**
     * Creates the relationship and its configured inverse, or acknowledges an exact retry.
     *
     * @param actor the authenticated user
     * @param owner patient ID for the source chart
     * @param related patient ID for the contact chart
     * @param details relationship values applied to the pair
     * @return the operation result for the locked patient charts
     * @throws SecurityException when the actor cannot write to either chart
     */
    public Result add(LoggedInInfo actor, int owner, int related, Details details) {
        requireWrite(actor, owner);
        requireWrite(actor, related);
        if (!lockPatients(owner, related)) return Result.MISSING_PATIENT;

        String role = normalize(details.relation());
        Relationships forward = newRelationship(actor, owner, related, details.relation(), details);
        List<Relationships> existing = rowsBetween(owner, related, details.facility(), null).stream()
                .filter(row -> role.equals(normalize(row.getRelation())))
                .toList();
        String inverse = configuredInverse(relationshipTypes.findByValue(details.relation()), sex(patients.getDemographicById(owner)));
        boolean distinctInverse = inverse != null && !inverse.isBlank() && (owner != related || !role.equals(normalize(inverse)));
        if (!existing.isEmpty()) {
            if (existing.size() != 1 || !sameDetails(existing.getFirst(), forward)) return Result.CONFLICT;
            Relationships stored = existing.getFirst();
            List<Relationships> inverses = findInverses(stored);
            if ((distinctInverse || !inverses.isEmpty()) && !isMutualInverse(stored, inverses)) {
                return Result.INCOMPLETE_PAIR;
            }
            return Result.SAVED;
        }
        if (distinctInverse && rowsBetween(related, owner, details.facility(), null).stream()
                .anyMatch(row -> normalize(inverse).equals(normalize(row.getRelation())))) {
            return Result.CONFLICT;
        }
        relationships.persist(forward);
        if (distinctInverse) {
            Relationships reciprocal = newRelationship(actor, related, owner, inverse, details);
            reciprocal.setCreationDate(forward.getCreationDate());
            relationships.persist(reciprocal);
        }
        return Result.SAVED;
    }

    /**
     * Archives the owned relationship and its identifiable inverse in the same facility.
     *
     * @param actor the authenticated user
     * @param owner patient ID for the chart whose row was selected
     * @param id identifier of the relationship selected on that chart
     * @return the operation result for the locked patient charts
     * @throws SecurityException when the selected row belongs elsewhere or either chart denies write access
     */
    public Result delete(LoggedInInfo actor, int owner, int id) {
        requireWrite(actor, owner);
        Relationships observed = relationships.findActive(id);
        if (observed == null || observed.getDemographicNo() != owner || observed.getRelationDemographicNo() <= 0) {
            throw new SecurityException("Relationship does not belong to the requested patient");
        }
        int related = observed.getRelationDemographicNo();
        requireWrite(actor, related);
        if (!lockPatients(owner, related)) return Result.MISSING_PATIENT;

        Relationships stored = relationships.findActive(id);
        if (stored == null || stored.getDemographicNo() != owner || stored.getRelationDemographicNo() != related) {
            return Result.CONFLICT;
        }
        List<Relationships> inverses = findInverses(stored);
        if (!inverses.isEmpty() && !isMutualInverse(stored, inverses)) return Result.CONFLICT;

        stored.setDeleted(true);
        relationships.merge(stored);
        for (Relationships inverse : inverses) {
            inverse.setDeleted(true);
            relationships.merge(inverse);
        }
        LogAction.addLogStrict(actor, LogConst.DELETE, LogConst.CON_DEMOGRAPHIC_RELATION, Integer.toString(id),
                Integer.toString(owner), null);
        return Result.SAVED;
    }

    private boolean lockPatients(int owner, int related) {
        return patients.lockForMerge(Math.min(owner, related))
                && (owner == related || patients.lockForMerge(Math.max(owner, related)));
    }

    private void requireWrite(LoggedInInfo actor, int patient) {
        PatientRecordAccess.require(security, actor, Integer.toString(patient), "_demographic", "w");
    }

    private List<Relationships> rowsBetween(int owner, int related, Integer facility, Integer excluded) {
        return relationships.findByDemographicNumber(owner).stream()
                .filter(row -> row.getDemographicNo() == owner && row.getRelationDemographicNo() == related
                        && Objects.equals(row.getFacilityId(), facility) && !Objects.equals(row.getId(), excluded))
                .toList();
    }

    private boolean isMutualInverse(Relationships row, List<Relationships> candidates) {
        if (candidates.size() != 1) return false;
        List<Relationships> reverse = findInverses(candidates.getFirst());
        return reverse.size() == 1 && row.getId().equals(reverse.getFirst().getId());
    }

    private List<Relationships> findInverses(Relationships row) {
        List<Relationships> candidates = rowsBetween(row.getRelationDemographicNo(), row.getDemographicNo(),
                row.getFacilityId(), row.getId()).stream()
                .filter(candidate -> sameDetails(candidate, row) && Objects.equals(candidate.getCreator(), row.getCreator()))
                // A generated inverse follows the source row. Both configured roles are possible
                // because the sex recorded on a patient chart can be corrected later.
                .filter(candidate -> candidate.getId() < row.getId()
                        ? matchesInverseRole(candidate.getRelation(), row.getRelation())
                        : matchesInverseRole(row.getRelation(), candidate.getRelation()))
                .toList();
        if (candidates.size() < 2 || row.getCreator() == null || row.getCreationDate() == null) return candidates;

        // Use a shared timestamp to distinguish equally compatible rows. Legacy writes
        // could be delayed, so a difference never disqualifies a sole compatible inverse.
        List<Relationships> sameTimestamp = candidates.stream()
                .filter(candidate -> row.getCreationDate().equals(candidate.getCreationDate()))
                .toList();
        return sameTimestamp.isEmpty() ? candidates : sameTimestamp;
    }

    private boolean matchesInverseRole(String relation, String counterpart) {
        String role = normalize(counterpart);
        if (role.isEmpty()) return false;
        var configured = relation == null ? null : relationshipTypes.findByValue(relation);
        if (configured != null) {
            return role.equals(normalize(configured.getMaleInverse()))
                    || role.equals(normalize(configured.getFemaleInverse()));
        }
        // Older installations used gender-neutral labels in the absence of a configured type.
        List<String> legacyRoles = switch (normalize(relation)) {
            case "child", "son", "daughter" -> List.of("father", "mother", "parent");
            case "spouse", "husband", "wife" -> List.of("husband", "wife", "spouse");
            case "sibling", "brother", "sister" -> List.of("brother", "sister", "sibling");
            case "parent", "father", "mother" -> List.of("son", "daughter", "child");
            case "partner" -> List.of("partner");
            default -> List.of();
        };
        return legacyRoles.contains(role);
    }

    private static String configuredInverse(CtlRelationships configured, String sex) {
        if (configured == null) return null;
        return switch (sex) {
            case "M" -> configured.getMaleInverse();
            case "F" -> configured.getFemaleInverse();
            default -> null;
        };
    }

    private static String sex(Demographic patient) {
        return patient == null || patient.getSex() == null ? "" : patient.getSex().toUpperCase(Locale.ROOT);
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean sameDetails(Relationships existing, Relationships proposed) {
        return ConversionUtils.fromBoolString(existing.getSubDecisionMaker()) == ConversionUtils.fromBoolString(proposed.getSubDecisionMaker())
                && ConversionUtils.fromBoolString(existing.getEmergencyContact()) == ConversionUtils.fromBoolString(proposed.getEmergencyContact())
                && Objects.equals(Objects.toString(existing.getNotes(), ""), Objects.toString(proposed.getNotes(), ""));
    }

    private static Relationships newRelationship(LoggedInInfo actor, int owner, int related, String relation, Details details) {
        var row = new Relationships();
        row.setDemographicNo(owner);
        row.setRelationDemographicNo(related);
        row.setRelation(relation);
        row.setSubDecisionMaker(ConversionUtils.toBoolString(details.sdm()));
        row.setEmergencyContact(ConversionUtils.toBoolString(details.emergency()));
        row.setNotes(details.notes());
        row.setFacilityId(details.facility());
        row.setCreator(actor.getLoggedInProviderNo());
        row.setCreationDate(Date.from(Instant.now()));
        return row;
    }
}
