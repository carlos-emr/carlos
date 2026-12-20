/**
 * Copyright (c) 2013-2015. Department of Computer Science, University of Victoria. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * Department of Computer Science
 * LeadLab
 * University of Victoria
 * Victoria, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.webserv.rest.to;

import io.github.carlos_emr.carlos.webserv.rest.to.model.DrugTo1;

import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlElementWrapper;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlSeeAlso;
import java.util.List;

@XmlRootElement
@XmlSeeAlso(DrugTo1.class)
public class DrugSearchResponse extends AbstractSearchResponse<DrugTo1> {

    private static final long serialVersionUID = 1L;

    private String cdsSourceFields;

    /** Authorized chart route for retained source medication data in an opt-in native medication list. */
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public String getCdsSourceFields() { return cdsSourceFields; }
    public void setCdsSourceFields(String path) { cdsSourceFields = path; }

    public DrugSearchResponse() {
        // super();
    }

    public DrugSearchResponse(List<DrugTo1> drugTo1List) {
        super.setContent(drugTo1List);
    }

    @Override
    @XmlElement(name = "drug", type = DrugTo1.class)
    @XmlElementWrapper(name = "content")
    public List<DrugTo1> getContent() {
        return super.getContent();
    }
}
