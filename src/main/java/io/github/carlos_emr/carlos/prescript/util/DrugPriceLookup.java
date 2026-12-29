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


package io.github.carlos_emr.carlos.prescript.util;

import io.github.carlos_emr.carlos.utility.LogSafe;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Iterator;
import java.util.Map;
import java.util.HashMap;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicReference;


import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlDocument;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import org.xml.sax.SAXException;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlTreeParser;
import io.github.carlos_emr.carlos.commn.dao.ResourceStorageDao;
import io.github.carlos_emr.carlos.commn.model.ResourceStorage;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import io.github.carlos_emr.CarlosProperties;


/**
 * Utility class that parses an ODB formulary XML file and caches a DIN-to-unit-price mapping.
 * <p>
 * Supports loading formulary data from three sources in order of precedence:
 * <ol>
 *   <li>File path specified in the {@code odb_formulary_file} CarlosProperties key</li>
 *   <li>Active {@link ResourceStorage} record of type {@link ResourceStorage#LU_CODES}</li>
 *   <li>Bundled classpath resource {@code oscar/oscarRx/data_extract_20250730.xml}</li>
 * </ol>
 * The map is populated lazily on first use via double-checked locking and
 * published as complete immutable snapshots through an atomic reference.
 *
 * @since 2026-03-22
 */
public class DrugPriceLookup {

	private static Logger log = MiscUtils.getLogger();

	static final AtomicReference<Map<String, String>> costLookup = new AtomicReference<>(Collections.emptyMap());
	private static final Object RELOAD_LOCK = new Object();
	static volatile boolean loaded = false;

	/** Utility class — not instantiable. */
	private DrugPriceLookup() {
	}

	/**
	 * Returns the unit price string for the given DIN, or {@code null} if the DIN is
	 * {@code null} or not present in the formulary.
	 * <p>
	 * Triggers lazy loading of the formulary data on the first call.
	 *
	 * @param din String the Drug Identification Number to look up
	 * @return String the unit price as a raw string (e.g. {@code "12.50"}), or {@code null}
	 *         if {@code din} is {@code null} or not found in the formulary
	 * @since 2026-03-22
	 */
	static public String getPriceInfoForDin(String din) {
		if (din == null) {
			log.debug("din null returning null");
			return null;
		}
		loadCostLookupInformation();
		Map<String, String> prices = costLookup.get();
		log.debug("current lookup for din {} yields {}", din, prices.get(din));
		return prices.get(din);
	}

	/**
	 * Reloads formulary data and atomically replaces the complete price cache.
	 * <p>
	 * This method holds the class-level monitor while building a replacement. Readers
	 * retain the previous complete snapshot, including when a reload cannot be parsed.
	 *
	 * @since 2026-03-22
	 */
	static public void reLoadLookupInformation() {
		loadCostLookupInformation(true);
	}

	/**
	 * Opens the ODB formulary from the first source that is available. {@link LimitedUseLookup} reads the
	 * same file, so prices and limited use codes always come from one source.
	 * <p>
	 * Resolution order:
	 * <ol>
	 *   <li>{@code odb_formulary_file} property → file system path; a file that is missing or cannot be
	 *       opened is logged and the next source is used, so a wrong path never leaves prescribers
	 *       without prices and limited use codes</li>
	 *   <li>Active {@link ResourceStorage#LU_CODES} record → byte array</li>
	 *   <li>Classpath resource {@code oscar/oscarRx/data_extract_20250730.xml}</li>
	 * </ol>
	 *
	 * @param resourceStorageDao ResourceStorageDao the DAO used to look up database-stored formulary data
	 * @return InputStream an open stream positioned at the beginning of the XML formulary,
	 *         or {@code null} if no source is available
	 * @since 2026-03-22
	 */
	// FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
	@SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived from trusted configuration/constant/DB value, not user-controllable input")
	static InputStream resolveOdbInputStream(ResourceStorageDao resourceStorageDao) {
		String fileName = CarlosProperties.getInstance().getProperty("odb_formulary_file");
		if (fileName != null && !fileName.isEmpty()) {
			try {
				InputStream configured = new BufferedInputStream(new FileInputStream( // NOSONAR java:S2095 - returned; the caller closes it
						PathValidationUtils.validateConfiguredFile(fileName, "odb_formulary_file")));
				log.info("loading odb file from property");
				return configured;
			} catch (SecurityException | IOException e) {
				log.warn("odb_formulary_file {} cannot be opened ({}); using the stored or bundled formulary instead",
						LogSafe.sanitize(fileName, 1024), e.getClass().getSimpleName());
			}
		}

		ResourceStorage resourceStorage = resourceStorageDao.findActive(ResourceStorage.LU_CODES);
		if (resourceStorage != null) {
			byte[] contents = resourceStorage.getFileContents();
			if (contents != null) {
				log.info("loading odb file from resource storage id {}", resourceStorage.getId());
				return new ByteArrayInputStream(contents);
			}
			log.warn("Active LU_CODES resource {} has no file contents; falling back to bundled formulary",
					resourceStorage.getId());
		}

		String dosing = "oscar/oscarRx/data_extract_20250730.xml";
		log.info("loading odb file from internal resource {}", dosing);
		return DrugPriceLookup.class.getClassLoader().getResourceAsStream(dosing);
	}

	static private void loadCostLookupInformation() {
		loadCostLookupInformation(false);
	}

	static private void loadCostLookupInformation(boolean force) {
		log.debug("current price lookup size {}", costLookup.get().size());
		if (force || !loaded) {
			synchronized (RELOAD_LOCK) {
				if (force || !loaded) {
					ResourceStorageDao resourceStorageDao = SpringUtils.getBean(ResourceStorageDao.class);
					try (InputStream is = resolveOdbInputStream(resourceStorageDao)) {

						if (is == null) {
							log.error("Drug price formulary resource could not be resolved; retaining the previous price cache");
							return;
						}

						/*
						 * Parses xml file.
						 * Simplified structure is
						 * extract > formulary > pcg2 > pcg6 > genericName > pcgGroup > pcg9 > drug > individualPrice
						 * we want the drug.id (its din) and link it to drug.individualPrice its formulary cost per unit
						 */
						XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();
						XmlDocument doc = parser.parse(is);
						XmlElement root = doc.getRootElement();
						XmlElement formulary = root.getChild("formulary");
						if (formulary == null) {
							log.error("Drug price XML is missing <formulary>; retaining the previous price cache");
							return;
						}
						Map<String, String> replacement = new HashMap<>();
						Iterator<XmlElement> drugs = formulary.getDescendants("drug").iterator();

						while (drugs.hasNext()) {
							XmlElement drug = drugs.next();
							if (drug.getAttribute("id") == null) {
								continue;
							}
							String din = drug.getAttribute("id").getValue();
							String cost = drug.getChildText("individualPrice");
							if (din != null && cost != null) {
								replacement.put(din, cost);
							}
						}

						costLookup.set(Collections.unmodifiableMap(replacement));
						log.debug("Drug Prices loaded=true size: {}", replacement.size());
						loaded = true;

					} catch (SAXException | IOException e) {
						MiscUtils.getLogger().error("Error", e);
					}
				}
			}
		}

	}
}
