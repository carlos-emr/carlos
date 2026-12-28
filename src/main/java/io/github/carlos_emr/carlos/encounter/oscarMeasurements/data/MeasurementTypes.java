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
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;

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

    private static final MeasurementTypes INSTANCE = new MeasurementTypes();

    private record Catalog(Map<String, EctMeasurementTypesBean> byId,
                           Map<String, EctMeasurementTypesBean> byType, boolean stale) { }

    // Readers see one complete catalog while a reload builds its replacement.
    private final AtomicReference<Catalog> catalog = new AtomicReference<>();

    // Serializes refreshes of this catalog only.
    private final ReentrantLock reloadLock = new ReentrantLock();
    private Long retryAfterNanos; // Guarded by reloadLock.

    /**
     * Creates a new instance of MeasurementTypes
     */
    private MeasurementTypes() {
    }

    /**
     * Prepare the catalog for a handler that can read a single row instead.
     * Once published, the catalog stays available even during a failed refresh.
     */
    public boolean shouldUseDirectLookup() {
        return currentCatalog(true) == null;
    }

    public EctMeasurementTypesBean getByType(String type) {
        return currentCatalog(false).byType().get(type);
    }

    /** A missed lookup may be a newly saved type if the last refresh failed. */
    public boolean isStale() {
        return currentCatalog(false).stale();
    }

    public EctMeasurementTypesBean getById(String type) {
        return currentCatalog(false).byId().get(type);
    }

    /** Returns the shared registry. Post-write refreshes need no preliminary database read. */
    public static MeasurementTypes getInstance() {
        return INSTANCE;
    }

    /**
     * Load on the first lookup. Explicit catalog reads may retry immediately.
     * Once initialized, readers never queue behind a refresh.
     */
    private Catalog currentCatalog(boolean allowDirectLookup) {
        Catalog current = catalog.get();
        if (current != null) {
            // A failed post-write refresh must not leave every entry on per-row
            // database reads forever. Only one reader retries, and none queue.
            if (current.stale() && reloadLock.tryLock()) {
                try {
                    if (catalog.get() == current && !retryPending()) {
                        refresh();
                    }
                    return catalog.get();
                } finally {
                    reloadLock.unlock();
                }
            }
            return current;
        }
        reloadLock.lock();
        try {
            current = catalog.get();
            if (current == null) {
                // A waiting chart must observe a failed load by the preceding reader.
                if (allowDirectLookup && retryPending()) {
                    return null;
                }
                current = reload();
            }
            return current;
        } finally {
            reloadLock.unlock();
        }
    }

    /**
     * Rebuilds the catalog from the database and publishes it in one step. Refreshes run one at a
     * time; if one fails, readers keep the previous complete catalog.
     */
    public void reInit() {
        reloadLock.lock();
        try {
            refresh();
        } finally {
            reloadLock.unlock();
        }
    }

    private void refresh() {
        try {
            reload();
        } catch (RuntimeException failure) {
            Catalog previous = catalog.get();
            if (previous != null && !previous.stale()) {
                catalog.set(new Catalog(previous.byId(), previous.byType(), true));
            }
            log.warn("Unable to refresh measurement types ({})", failure.getClass().getSimpleName());
        }
    }

    private Catalog reload() {
        try {
            Catalog replacement = loadCatalog();
            catalog.set(replacement);
            retryAfterNanos = null;
            return replacement;
        } catch (RuntimeException failure) {
            retryAfterNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            throw failure;
        }
    }

    private boolean retryPending() {
        return retryAfterNanos != null && System.nanoTime() - retryAfterNanos < 0;
    }

    private static Catalog loadCatalog() {
        Map<String, EctMeasurementTypesBean> byId = new HashMap<>();
        Map<String, EctMeasurementTypesBean> byType = new HashMap<>();
        MeasurementTypeDao mtDao = SpringUtils.getBean(MeasurementTypeDao.class);
        ValidationsDao vDao = SpringUtils.getBean(ValidationsDao.class);

        List<MeasurementType> allTypes = mtDao.findAll();
        Map<Integer, String> validationNamesById = new HashMap<>();
        for (Validations validation : vDao.findAll()) {
            if (validation != null && validation.getId() != null) {
                validationNamesById.put(validation.getId(), validation.getName());
            }
        }

        for (MeasurementType t : allTypes) {
            EctMeasurementTypesBean ret = new EctMeasurementTypesBean(t.getId(), t.getType(), t.getTypeDisplayName(), t.getTypeDescription(), t.getMeasuringInstruction(), t.getValidation());

            String validationName = validationNamesById.get(ConversionUtils.fromIntString(t.getValidation()));
            if (validationName != null) {
                ret.setValidationName(validationName);
            }
            byId.put(t.getId().toString(), ret);
            // The DAO sorts by type only. Match the single-type lookup for
            // codes with multiple instructions, regardless of the order of ties.
            byType.merge(t.getType(), ret, (first, next) -> first.getId() > next.getId() ? first : next);
        }
        return new Catalog(Collections.unmodifiableMap(byId), Collections.unmodifiableMap(byType), false);
    }
}
