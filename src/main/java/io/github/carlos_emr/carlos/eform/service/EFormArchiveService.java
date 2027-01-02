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
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.eform.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Collection;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.eform.EFormExportZip;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.data.EForm;

/**
 * Forms of the eForm library as ZIP archives, with the pictures and scripts that they use.
 *
 * @since 2026-12-31
 */
@Service
public class EFormArchiveService {

    private final TransactionOperations transaction;

    public EFormArchiveService(PlatformTransactionManager transactions) {
        TransactionTemplate own = new TransactionTemplate(transactions);
        own.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction = own;
    }

    /** @return the name of the archive, made from the name of the form */
    public String export(int formId, OutputStream target) throws IOException {
        EForm form = new EForm(String.valueOf(formId), "1");
        try {
            new EFormExportZip().exportForms(List.of(form), target);
        } catch (IOException | RuntimeException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new IOException("An eForm could not be exported", failure);
        }
        return EFormExportZip.exportNameComponent(form.getFormName()) + ".zip";
    }

    /** @return what was left out and why; the other forms of the archive are in the library then */
    public List<String> importForms(InputStream archive) throws IOException {
        try {
            return new EFormExportZip(this::register).importForm(archive);
        } catch (IOException | RuntimeException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new IOException("An archive of eForms could not be imported", failure);
        }
    }

    private void register(Collection<EForm> forms) {
        transaction.executeWithoutResult(_ -> forms.forEach(EFormUtil::saveEForm));
    }
}
