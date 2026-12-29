/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2009DAO;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2017Dao;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2020Dao;
import io.github.carlos_emr.carlos.form.model.FormRourke2017;
import io.github.carlos_emr.carlos.form.model.FormRourke2020;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.sql.SQLException;
import java.util.Objects;
import java.util.Properties;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Appends a visit to a stored Rourke table through its DAO, for the tests of the visit history rules. */
@FunctionalInterface
public interface RourkeVisitWriter {

    int saveFormRecord(Properties posted) throws SQLException;

    static RourkeVisitWriter edition(int year) {
        return switch (year) {
            case 2009 -> RourkeVisitWriter::append2009;
            case 2017 -> posted -> {
                var draft = new FormRourke2017(posted);
                draft.createBooleanValueMapFromFormProperties(posted);
                return SpringUtils.getBean(Rourke2017Dao.class).appendRevision(draft, posted);
            };
            case 2020 -> posted -> {
                LegacyRourkeRevision.check2020Fields(posted);
                var draft = new FormRourke2020(posted);
                draft.createBooleanValueMapFromFormProperties(posted);
                return SpringUtils.getBean(Rourke2020Dao.class).appendRevision(draft, posted);
            };
            default -> throw new IllegalArgumentException("No stored edition " + year);
        };
    }

    private static int append2009(Properties posted) throws SQLException {
        var transaction = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class));
        try {
            return Objects.requireNonNull(transaction.execute(_ -> {
                try {
                    return SpringUtils.getBean(Rourke2009DAO.class).appendVisit(posted);
                } catch (SQLException failure) {
                    throw new IllegalStateException(failure);
                }
            }));
        } catch (RuntimeException failure) {
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof SQLException sql) throw sql;
            }
            throw failure;
        }
    }
}
