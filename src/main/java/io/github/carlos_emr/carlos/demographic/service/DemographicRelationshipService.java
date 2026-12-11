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
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Writes legacy demographic relationships and their reciprocal rows as one chart operation. */
@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class DemographicRelationshipService {

    public enum Result { SAVED, MISSING_PATIENT, CONFLICT }

    /** The relationship settings posted by the legacy contact form. */
    public record Details(String relation, boolean sdm, boolean emergency, String notes, Integer facility) {}

    private final SecurityInfoManager security;
    private final DemographicDao patients;
    private final RelationshipsDao relationships;
    private final CtlRelationshipsDao relationshipTypes;

    public DemographicRelationshipService(SecurityInfoManager security, DemographicDao patients,
            RelationshipsDao relationships, CtlRelationshipsDao relationshipTypes) {
        this.security = security;
        this.patients = patients;
        this.relationships = relationships;
        this.relationshipTypes = relationshipTypes;
    }

    /** Creates the relationship or acknowledges a retry with the same fields and facility. */
    public Result add(LoggedInInfo actor, int owner, int related, Details details) {
        requireWrite(actor, owner);
        requireWrite(actor, related);
        if (!lockPatients(owner, related)) return Result.MISSING_PATIENT;

        String role = normalize(details.relation());
        Relationships forward = newRelationship(actor, owner, related, details.relation(), details);
        List<Relationships> existing = matching(owner, related, details.facility(), List.of(role), null);
        if (!existing.isEmpty()) {
            return existing.size() == 1 && sameDetails(existing.getFirst(), forward) ? Result.SAVED : Result.CONFLICT;
        }

        String inverse = configuredInverse(relationshipTypes.findByValue(details.relation()), sex(patients.getDemographicById(owner)));
        boolean distinctInverse = inverse != null && !inverse.isBlank() && (owner != related || !role.equals(normalize(inverse)));
        if (distinctInverse && !matching(related, owner, details.facility(), List.of(normalize(inverse)), null).isEmpty()) {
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

    /** Archives the owned relationship and its matching inverse after authorizing both charts. */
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
        String originSex = sex(patients.getDemographicById(owner));
        List<String> inverseRoles = inverseRoles(stored.getRelation(), originSex);
        List<Relationships> inverses = matching(related, owner, stored.getFacilityId(), inverseRoles, id).stream()
                .filter(candidate -> sameDetails(candidate, stored) && Objects.equals(candidate.getCreator(), stored.getCreator()))
                .toList();
        if (inverses.size() > 1) return Result.CONFLICT;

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

    private List<Relationships> matching(int owner, int related, Integer facility, List<String> roles, Integer excluded) {
        if (roles.isEmpty()) return List.of();
        return relationships.findByDemographicNumber(owner).stream()
                .filter(row -> row.getDemographicNo() == owner && row.getRelationDemographicNo() == related
                        && Objects.equals(row.getFacilityId(), facility) && !Objects.equals(row.getId(), excluded)
                        && roles.contains(normalize(row.getRelation())))
                .toList();
    }

    private List<String> inverseRoles(String relation, String originSex) {
        var configured = relation == null ? null : relationshipTypes.findByValue(relation);
        if (configured != null) {
            String role = normalize(configuredInverse(configured, originSex));
            return role.isEmpty() ? List.of() : List.of(role);
        }
        // Older installations used gender-neutral labels in the absence of a configured type.
        return switch (normalize(relation)) {
            case "child", "son", "daughter" -> legacyRoles(originSex, "father", "mother", "parent");
            case "spouse", "husband", "wife" -> legacyRoles(originSex, "husband", "wife", "spouse");
            case "sibling", "brother", "sister" -> legacyRoles(originSex, "brother", "sister", "sibling");
            case "parent", "father", "mother" -> legacyRoles(originSex, "son", "daughter", "child");
            case "partner" -> List.of("partner");
            default -> List.of();
        };
    }

    private static String configuredInverse(CtlRelationships configured, String sex) {
        if (configured == null) return null;
        return switch (sex) {
            case "M" -> configured.getMaleInverse();
            case "F" -> configured.getFemaleInverse();
            default -> null;
        };
    }

    private static List<String> legacyRoles(String sex, String male, String female, String neutral) {
        return switch (sex) {
            case "M" -> List.of(male, neutral);
            case "F" -> List.of(female, neutral);
            default -> List.of(neutral);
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
        row.setCreationDate(new Date());
        return row;
    }
}
