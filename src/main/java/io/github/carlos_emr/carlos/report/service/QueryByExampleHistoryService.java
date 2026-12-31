/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.report.service;

import java.util.Date;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.ReportByExamplesDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ReportByExamples;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/** The queries that ran in Query by Example, of all users of the clinic. */
@Service
public class QueryByExampleHistoryService {

    /** A query that ran on a day ({@code yyyy-MM-dd}), with the name of who ran it. */
    public record PastQuery(String date, String query, String lastName, String firstName) {
    }

    private final ReportByExamplesDao queries;

    public QueryByExampleHistoryService(ReportByExamplesDao queries) {
        this.queries = queries;
    }

    @Transactional
    public void add(String providerNo, String query) {
        ReportByExamples entry = new ReportByExamples();
        entry.setProviderNo(providerNo);
        entry.setQuery(query);
        entry.setDate(new Date());
        queries.persist(entry);
    }

    /**
     * The queries from the start of one day to the start of another, the latest first.
     *
     * @param from the first day as {@code yyyy-MM-dd}; without a readable day there are no queries
     * @param to   the day after the last one, in the same form
     */
    @Transactional(readOnly = true)
    public List<PastQuery> between(String from, String to) {
        return queries.findReportsAndProviders(ConversionUtils.fromDateString(from), ConversionUtils.fromDateString(to))
                .stream().map(row -> pastQuery((ReportByExamples) row[0], (Provider) row[1])).toList();
    }

    private static PastQuery pastQuery(ReportByExamples entry, Provider provider) {
        return new PastQuery(ConversionUtils.toDateString(entry.getDate()), entry.getQuery(), provider.getLastName(),
                provider.getFirstName());
    }
}
