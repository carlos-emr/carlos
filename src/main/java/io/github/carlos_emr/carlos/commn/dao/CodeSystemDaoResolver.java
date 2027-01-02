/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.Map;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.model.AbstractCodeSystemModel;

/** Finds the code table of a diagnosis coding system, such as {@code icd9}. */
@Service
public class CodeSystemDaoResolver {
    private final Map<Class<?>, AbstractCodeSystemDao<?>> codeTables;

    public CodeSystemDaoResolver(Icd9Dao icd9, Icd10Dao icd10, IchppccodeDao ichppccode, DiagnosticCodeDao msp,
            SnomedCoreDao snomedCore) {
        codeTables = Map.of(Icd9Dao.class, icd9, Icd10Dao.class, icd10, IchppccodeDao.class, ichppccode,
                DiagnosticCodeDao.class, msp, SnomedCoreDao.class, snomedCore);
    }

    /**
     * @param codingSystem the name of an {@link AbstractCodeSystemDao.codingSystem}, in its exact spelling
     * @throws IllegalArgumentException for a coding system that CARLOS does not know
     */
    public AbstractCodeSystemDao<AbstractCodeSystemModel<?>> resolve(String codingSystem) {
        return resolve(AbstractCodeSystemDao.getDaoName(AbstractCodeSystemDao.codingSystem.valueOf(codingSystem)));
    }

    /** @param daoType the interface of one of the code tables */
    @SuppressWarnings("unchecked") // every code table holds some AbstractCodeSystemModel
    public AbstractCodeSystemDao<AbstractCodeSystemModel<?>> resolve(Class<?> daoType) {
        return (AbstractCodeSystemDao<AbstractCodeSystemModel<?>>) codeTables.get(daoType);
    }
}
