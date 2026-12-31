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

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.ReportItemDao;
import io.github.carlos_emr.carlos.commn.model.ReportItem;

/** The configured reports. A deleted report stays stored with its fields and can be restored. */
@Service
public class ReportListService {

    private static final int DELETED = 0;
    private static final int ACTIVE = 1;

    private final ReportItemDao reports;

    public ReportListService(ReportItemDao reports) {
        this.reports = reports;
    }

    public List<ReportItem> active() {
        return reports.findByStatus(ACTIVE);
    }

    public List<ReportItem> deleted() {
        return reports.findByStatus(DELETED);
    }

    @Transactional
    public void add(String name) {
        ReportItem report = new ReportItem();
        report.setReportName(name);
        report.setStatus(ACTIVE);
        reports.persist(report);
    }

    @Transactional
    public void delete(int id) {
        reports.updateStatus(id, DELETED);
    }

    @Transactional
    public void restore(int id) {
        reports.updateStatus(id, ACTIVE);
    }
}
