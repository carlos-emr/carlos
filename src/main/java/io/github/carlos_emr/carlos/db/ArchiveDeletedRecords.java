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


package io.github.carlos_emr.carlos.db;

import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.TableModificationDao;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.commn.model.TableModification;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlDocument;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlFormat;
import io.github.carlos_emr.carlos.util.Textualizer;
import java.util.Map;

/**
 * This class is used to archive deleted or updated rows that won't be used again.
 * <p>
 * <p>
 * CREATE TABLE `table_modification` (
 * `id` int(10) NOT NULL auto_increment primary key,
 * `demographic_no` int(10) NOT NULL default '0',
 * `provider_no` varchar(6) NOT NULL default '',
 * `modification_date` datetime default NULL,
 * `modification_type` varchar(20) default NULL,
 * `table_name` varchar(255) default NULL,
 * `row_id` varchar(20) default NULL,
 * `resultSet` text,
 * KEY `table_modification_demographic_no` (`demographic_no`),
 * KEY `table_modification_provider_no` (`provider_no`),
 * KEY `table_modification_modification_type` (`modification_type`(10))
 * );
 *
 * @author Jay Gallagher
 */
public class ArchiveDeletedRecords {
    static String DELETE = "delete";
    static String UPDATE = "update";

    private final TableModificationDao tableModificationDao;

    /**
     * Creates a new instance of ArchiveDeletedRecords backed by the supplied DAO.
     *
     * @param tableModificationDao TableModificationDao DAO used to persist archive rows
     */
    public ArchiveDeletedRecords(TableModificationDao tableModificationDao) {
        this.tableModificationDao = tableModificationDao;
    }

    private String getStringXmlFromResultSet(ProviderLabRoutingModel record) throws Exception {
        XmlElement entry = new XmlElement("entry");
        for (Map.Entry<String, String> field : new Textualizer().toMap(record).entrySet()) {
            XmlElement child = new XmlElement(field.getKey());
            String value = field.getValue();
            if (value != null && !value.isEmpty()) child.setText(value);
            entry.addContent(child);
        }
        XmlDocument doc = new XmlDocument(new XmlElement("result").addContent(entry));
        return doc.toXml(XmlFormat.raw());
    }

    /**
     * Archives each record to the modified-records table ahead of deletion.
     *
     * @return the number of rows archived, or {@code -1} if archival failed. Previously this always
     *         returned {@code 0} and swallowed the exception, so callers could not tell a successful
     *         archive from a failed one and deleted records without a reliable audit archive. Callers
     *         MUST check this result before proceeding to delete.
     */
    public int recordRowsToBeDeleted(List<ProviderLabRoutingModel> records, String provNo, String table) {
        int archived = 0;
        try {
            for (ProviderLabRoutingModel record : records) {
                String xmlStr = getStringXmlFromResultSet(record);
                addRowsToModifiedTable(null, provNo, ArchiveDeletedRecords.DELETE, table, null, xmlStr);
                archived++;
            }
        } catch (Exception e) {
            MiscUtils.getLogger().error("Failed to archive rows before deletion (archived {} of {})",
                    archived, records.size(), e);
            return -1;
        }
        return archived;
    }

    private void addRowsToModifiedTable(String demoNo, String provNo, String modType, String table, String rowId, String resultSet) {
        TableModification tm = new TableModification();
        tm.setDemographicNo(demoNo != null ? Integer.parseInt(demoNo) : null);
        tm.setProviderNo(provNo);
        tm.setModificationType(modType);
        tm.setTableName(table);
        tm.setRowId(rowId);
        tm.setResultSet(resultSet);

        tableModificationDao.persist(tm);

        MiscUtils.getLogger().debug("Added rows to modified table: " + tm);
    }

}
