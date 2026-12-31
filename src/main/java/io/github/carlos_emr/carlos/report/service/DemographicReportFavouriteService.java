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

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import io.github.carlos_emr.carlos.commn.dao.DemographicQueryFavouritesDao;
import io.github.carlos_emr.carlos.commn.model.DemographicQueryFavourite;
import io.github.carlos_emr.carlos.messenger.docxfer.util.MsgCommxml;
import io.github.carlos_emr.carlos.report.pageUtil.RptDemographicReport2Form;

/** The saved queries of the demographic report, which the prevention reports use as well: a form under a name. */
@Service
public class DemographicReportFavouriteService {

    /** The value of {@link DemographicQueryFavourite#getArchived()} for a query that is offered. */
    private static final String OFFERED = "1";
    private static final String DELETED = "0";

    private final DemographicQueryFavouritesDao favourites;

    public DemographicReportFavouriteService(DemographicQueryFavouritesDao favourites) {
        this.favourites = favourites;
    }

    /** A saved query in the list. */
    public record Favourite(Integer id, String name) { }

    public List<Favourite> all() {
        return favourites.findByArchived(OFFERED).stream()
                .map(saved -> new Favourite(saved.getId(), saved.getQueryName())).toList();
    }

    /** The form as it was saved. The way of counting the age, the order and the limit are not saved with it. */
    public Optional<RptDemographicReport2Form> load(Integer id) {
        return Optional.ofNullable(favourites.find(id)).map(DemographicReportFavouriteService::form);
    }

    /** @throws IllegalArgumentException if the form cannot be used for a report */
    @Transactional
    public void save(RptDemographicReport2Form form) {
        DemographicReportLoader.requireReadable(form);
        DemographicQueryFavourite saved = new DemographicQueryFavourite();
        saved.setSelects(xml(form.getSelect()));
        saved.setAge(form.getAge());
        saved.setStartYear(form.getStartYear());
        saved.setEndYear(form.getEndYear());
        saved.setFirstName(StringUtils.trim(form.getFirstName()));
        saved.setLastName(StringUtils.trim(form.getLastName()));
        saved.setRosterStatus(xml(form.getRosterStatus()));
        saved.setSex(StringUtils.trim(form.getSex()));
        saved.setProviderNo(xml(form.getProviderNo()));
        saved.setPatientStatus(xml(form.getPatientStatus()));
        saved.setQueryName(form.getQueryName());
        saved.setDemoIds(form.getDemoIds());
        saved.setArchived(OFFERED);
        favourites.persist(saved);
    }

    /** Takes the queries out of the list. A number that does not exist is passed over. */
    @Transactional
    public void delete(Collection<Integer> ids) {
        for (Integer id : ids) {
            DemographicQueryFavourite saved = favourites.find(id);
            if (saved != null) {
                saved.setArchived(DELETED);
                favourites.merge(saved);
            }
        }
    }

    private static RptDemographicReport2Form form(DemographicQueryFavourite saved) {
        RptDemographicReport2Form form = new RptDemographicReport2Form();
        form.setSelect(values(saved.getSelects()));
        form.setAge(StringUtils.defaultIfEmpty(saved.getAge(), null));
        form.setStartYear(StringUtils.defaultIfEmpty(saved.getStartYear(), null));
        form.setEndYear(StringUtils.defaultIfEmpty(saved.getEndYear(), null));
        form.setFirstName(StringUtils.defaultIfEmpty(saved.getFirstName(), null));
        form.setLastName(StringUtils.defaultIfEmpty(saved.getLastName(), null));
        form.setRosterStatus(values(saved.getRosterStatus()));
        form.setSex(StringUtils.defaultIfEmpty(saved.getSex(), null));
        form.setProviderNo(values(saved.getProviderNo()));
        form.setPatientStatus(values(saved.getPatientStatus()));
        form.setDemoIds(StringUtils.defaultIfEmpty(saved.getDemoIds(), null));
        return form;
    }

    /** {@code <root><item value="…"/>…</root>}, or an empty text if nothing was chosen. */
    private static String xml(String[] values) {
        if (values == null) {
            return "";
        }
        Document document = MsgCommxml.newDocument();
        Element root = MsgCommxml.addNode(document, "root");
        for (String value : values) {
            Element item = document.createElement("item");
            item.setAttribute("value", value);
            root.appendChild(item);
        }
        return MsgCommxml.toXML(root);
    }

    private static String[] values(String xml) {
        if (StringUtils.isEmpty(xml)) {
            return null;
        }
        NodeList items = MsgCommxml.parseXML(xml).getDocumentElement().getChildNodes();
        return IntStream.range(0, items.getLength()).mapToObj(items::item).filter(Element.class::isInstance)
                .map(item -> ((Element) item).getAttribute("value")).toArray(String[]::new);
    }
}
