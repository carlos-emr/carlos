/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version. 
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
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

package io.github.carlos_emr.carlos.scratch;

import io.github.carlos_emr.carlos.commn.dao.ScratchPadDao;
import io.github.carlos_emr.carlos.commn.model.ScratchPad;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 create table scratch_pad (
           id int(10) not null auto_increment primary key,
           provider_no varchar(6),
           date_time datetime,
           scratch_text text
       );
 * @author jay
 */
public class ScratchData {

	/** Creates a new instance of ScratchData */
	public ScratchData() {
	}
	
	public List<ScratchPad> getAllDates(String providerNo) {
		ScratchPadDao dao = SpringUtils.getBean(ScratchPadDao.class);
		return dao.findAllDatesByProviderNo(providerNo);
	}

	/**
	 * Returns a paginated page of lightweight scratchpad version summaries (id and date only).
	 *
	 * @param providerNo String the owning provider number
	 * @param offset     int zero-based page offset
	 * @param limit      int maximum summaries to return
	 * @return List&lt;ScratchPadDao.ScratchPadVersionSummary&gt; lightweight version summaries
	 */
	public List<ScratchPadDao.ScratchPadVersionSummary> getDateSummaries(String providerNo, int offset, int limit) {
		ScratchPadDao dao = SpringUtils.getBean(ScratchPadDao.class);
		return dao.findDateSummariesByProviderNo(providerNo, offset, limit);
	}

	/**
	 * Returns one bounded page of lightweight scratchpad version summaries with an exact
	 * {@code hasMore} continuation flag.
	 *
	 * @param providerNo String the owning provider number
	 * @param offset     int zero-based page offset
	 * @param limit      int maximum summaries to return
	 * @return ScratchPadDao.ScratchPadHistoryPage page of summaries and continuation flag
	 */
	public ScratchPadDao.ScratchPadHistoryPage getDateSummaryPage(String providerNo, int offset, int limit) {
		ScratchPadDao dao = SpringUtils.getBean(ScratchPadDao.class);
		return dao.findDateSummaryPageByProviderNo(providerNo, offset, limit);
	}

	public Map<String, String> getLatest(String providerNo) {
		ScratchPadDao dao = SpringUtils.getBean(ScratchPadDao.class);
		ScratchPad scratchPad = dao.findByProviderNo(providerNo);
		if (scratchPad == null) return null;

		Map<String, String> retval = new HashMap<String, String>();
		retval.put("id", scratchPad.getId().toString());
		retval.put("text", scratchPad.getText());
		retval.put("date", ConversionUtils.toDateString(scratchPad.getDateTime()));
		return retval;
	}

	public String insert2(String providerNo, String text) {
		ScratchPad scratchPad = new ScratchPad();
		scratchPad.setProviderNo(providerNo);
		scratchPad.setText(text);
		scratchPad.setDateTime(new Date());

		ScratchPadDao dao = SpringUtils.getBean(ScratchPadDao.class);
		dao.persist(scratchPad);
		return scratchPad.getId().toString();
	}

	public String insert(String providerNo, String text) {
		return insert2(providerNo, text);
	}

}
