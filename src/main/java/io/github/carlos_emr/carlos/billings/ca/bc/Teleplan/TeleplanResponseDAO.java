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


package io.github.carlos_emr.carlos.billings.ca.bc.Teleplan;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanResponseLogDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanResponseLog;

/**
 * @author jay
 */
public class TeleplanResponseDAO {

    private final TeleplanResponseLogDao dao;

    /**
     * Creates a new Teleplan response DAO wrapper backed by the supplied log DAO.
     *
     * @param dao TeleplanResponseLogDao used to persist broker responses
     */
    public TeleplanResponseDAO(TeleplanResponseLogDao dao) {
        this.dao = dao;
    }

    public void save(TeleplanResponse tr) {
        TeleplanResponseLog t = new TeleplanResponseLog();
        t.setTransactionNo(tr.getTransactionNo());
        t.setResult(tr.getResult());
        t.setFilename(tr.getFilename());
        t.setMsgs(tr.getMsgs());
        t.setRealFilename(tr.getRealFilename());
        dao.persistInOwnTransaction(t);

    }
}
