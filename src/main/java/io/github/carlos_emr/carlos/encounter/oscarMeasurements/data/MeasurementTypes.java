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

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.data;

import java.util.HashMap;
import java.util.Map;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * @deprecated use MeasurementTypeDao instead (2012-01-23)
 */
@Deprecated
public class MeasurementTypes {

    private static Logger log = MiscUtils.getLogger();

    // Creation and refresh use separate monitors, as the former class and instance monitors did:
    // once the first catalog is published, getInstance() never waits for a refresh's database reads.
    private static final Object INSTANCE_LOCK = new Object();
    private static final AtomicReference<MeasurementTypes> INSTANCE = new AtomicReference<>();

    private record Catalog(Map<String, EctMeasurementTypesBean> byId,
                           Map<String, EctMeasurementTypesBean> byType) { }

    // Readers see one complete catalog while a reload builds its replacement.
    private final AtomicReference<Catalog> catalog = new AtomicReference<>(
            new Catalog(Collections.emptyMap(), Collections.emptyMap()));

    // Serializes refreshes of this catalog only.
    private final Object reloadLock = new Object();

    /**
     * Creates a new instance of MeasurementTypes
     */
    private MeasurementTypes() {
    }

    public EctMeasurementTypesBean getByType(String type) {
        return catalog.get().byType().get(type);
    }

    public EctMeasurementTypesBean getById(String type) {
        return catalog.get().byId().get(type);
    }

    /**
     * Returns the shared catalog, loading it on first use. Callers that arrive during that first
     * load wait for the complete catalog; later callers never wait for a {@link #reInit()} in
     * progress and read the last complete catalog until its replacement is published.
     *
     * @return MeasurementTypes the shared catalog
     */
    public static MeasurementTypes getInstance() {
        MeasurementTypes current = INSTANCE.get();
        if (current != null) {
            return current;
        }
        synchronized (INSTANCE_LOCK) {
            current = INSTANCE.get();
            if (current == null) {
                current = new MeasurementTypes();
                current.reInit();
                INSTANCE.set(current);
            }
            return current;
        }
    }

    /**
     * Rebuilds the catalog from the database and publishes it in one step. Refreshes run one at a
     * time; if one fails, readers keep the previous complete catalog.
     */
    public void reInit() {
        synchronized (reloadLock) {
            try {
                Map<String, EctMeasurementTypesBean> byId = new HashMap<>();
                Map<String, EctMeasurementTypesBean> byType = new HashMap<>();
                MeasurementTypeDao mtDao = SpringUtils.getBean(MeasurementTypeDao.class);
                ValidationsDao vDao = SpringUtils.getBean(ValidationsDao.class);

                java.util.List<MeasurementType> allTypes = mtDao.findAll();
                Map<Integer, String> validationNamesById = new HashMap<>();
                java.util.List<Validations> allValidations = vDao.findAll();
                if (allValidations != null) {
                    for (Validations v : allValidations) {
                        if (v != null && v.getId() != null) {
                            validationNamesById.put(v.getId(), v.getName());
                        }
                    }
                }

                for (MeasurementType t : allTypes) {
                    EctMeasurementTypesBean ret = new EctMeasurementTypesBean(t.getId(), t.getType(), t.getTypeDisplayName(), t.getTypeDescription(), t.getMeasuringInstruction(), t.getValidation());

                    String validationName = validationNamesById.get(ConversionUtils.fromIntString(t.getValidation()));
                    if (validationName != null) {
                        ret.setValidationName(validationName);
                    }
                    byId.put(t.getId().toString(), ret);
                    byType.put(t.getType(), ret);

                }
                catalog.set(new Catalog(Collections.unmodifiableMap(byId), Collections.unmodifiableMap(byType)));
            } catch (Exception e) {
                log.warn("Unable to refresh measurement types ({})", e.getClass().getSimpleName());
            }
        }
    }
}
