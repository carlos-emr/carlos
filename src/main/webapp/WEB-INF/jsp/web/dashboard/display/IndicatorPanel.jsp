<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>


<%@ taglib uri="carlos" prefix="carlos" %>

<div class="indicatorPanelContainer">

    <div class="row indicatorHeading">
        <div class="col-md-12">
            ${carlos:forHtml(indicatorPanel.name)}
        </div>
    </div>

    <!-- indicator panel results body - the graph and numbers -->
    <div class="row indicatorData">
        <div class="col-md-12">

            <input type="hidden" id="graphPlots_${carlos:forHtmlAttribute(indicatorPanel.id)}" value="${carlos:forHtmlAttribute(indicatorPanel.stringArrayPlots)}"/>
            <input type="hidden" id="graphLabels_${carlos:forHtmlAttribute(indicatorPanel.id)}"
                   value="${carlos:forHtmlAttribute(indicatorPanel.stringArrayTooltips)}"/>
            <div class="indicatorGraph" id="graphContainer_${carlos:forHtmlAttribute(indicatorPanel.id)}">
                <canvas id="graphCanvas_${carlos:forHtmlAttribute(indicatorPanel.id)}" role="img" aria-label="${carlos:forHtmlAttribute(indicatorPanel.name)} chart"></canvas>
            </div>
        </div>
    </div>

    <div class="row indicatorFooter">
        <div class="col-md-12 text-end">
            <div class="dropdown d-inline-block">
            <button type="button" class="btn btn-link p-0 dropdown-toggle" data-bs-toggle="dropdown"
                    aria-haspopup="true" aria-expanded="false">
                options
            </button>

            <ul class="dropdown-menu float-end text-start">
                <li>
                    <button type="button" class="dropdown-item" data-bs-toggle="modal"
                            data-bs-target="#indicatorInfo_${carlos:forHtmlAttribute(indicatorPanel.id)}">
                        Indicator Info
                    </button>
                </li>
                <li>
                    <button type="button" class="dropdown-item indicatorDrilldownBtn" id="getDrilldown_${carlos:forHtmlAttribute(indicatorPanel.id)}">
                        Drill Down
                    </button>
                </li>
            </ul>

            </div><!-- /.dropdown -->
        </div>
    </div>


    <!-- modal panel for displaying this indicators details -->
    <div id="indicatorInfo_${carlos:forHtmlAttribute(indicatorPanel.id)}" class="modal fade" tabindex="-1" aria-labelledby="indicatorTitle_${carlos:forHtmlAttribute(indicatorPanel.id)}">
        <div class="modal-dialog">

            <div class="modal-content">
                <div class="modal-header">
                    <h4 class="modal-title" id="indicatorTitle_${carlos:forHtmlAttribute(indicatorPanel.id)}">
                        ${carlos:forHtml(indicatorPanel.name)}
                    </h4>
                    <button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button>
                </div>

                <div class="modal-body">

                    <h4>Category</h4>
                    <p>${carlos:forHtml(indicatorPanel.category)}</p>
                    <h4>Sub Category</h4>
                    <p>${carlos:forHtml(indicatorPanel.subCategory)}</p>
                    <h4>Definition</h4>
                    <p>${carlos:forHtml(indicatorPanel.definition)}</p>
                    <h4>Indicator Framework</h4>
                    <p>${carlos:forHtml(indicatorPanel.framework)}</p>
                    <h4>Indicator Framework Version</h4>
                    <p>${carlos:forHtml(indicatorPanel.frameworkVersion)}</p>
                    <h4>Notes</h4>
                    <p>${carlos:forHtml(indicatorPanel.notes)}</p>
                    <h4>Query</h4>
                    <p>${carlos:forHtml(indicatorPanel.queryString)}</p>

                </div>

                <div class="modal-footer">
                    <button type="button" class="btn btn-secondary" data-bs-dismiss="modal">
                        Close
                    </button>
                </div>
            </div>
            <!-- end modal content -->
        </div>
    </div>
    <!--  end indicator modal  -->
</div>
														

