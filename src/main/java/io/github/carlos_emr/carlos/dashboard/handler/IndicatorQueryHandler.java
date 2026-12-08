/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.dashboard.handler;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import io.github.carlos_emr.CarlosProperties;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.dashboard.display.beans.GraphPlot;
import io.github.carlos_emr.carlos.managers.DashboardManagerImpl;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;


/**
 * Depends on a proper convention of place-holders in the query text.
 * <p>
 * RegEx is:  "(\\$){1}(\\{){1}( )*(.)*( )*(\\}){1}"
 * ie: ${ parameter_id }
 */
public class IndicatorQueryHandler extends AbstractQueryHandler {
    private static final ObjectMapper PLOTS_MAPPER = new ObjectMapper();


    private static Logger logger = MiscUtils.getLogger();
    private List<GraphPlot[]> graphPlots;
    private static final boolean showNumbers = CarlosProperties.getInstance().getBooleanProperty("SHOW_INDICATOR_DASHBOARD_NUMBERS", "true");

    @Override
    public List<?> execute() {
        logger.info("Executing Indicator Query Thread " + Thread.currentThread().getName()
                + "[" + Thread.currentThread().getId() + "]");
        List<?> results = super.execute();
        graphPlots(results);
        return results;
    }

    @Override
    public List<?> execute(String query) {

        logger.info("Executing Indicator Query Thread " + Thread.currentThread().getName()
                + "[" + Thread.currentThread().getId() + "]");

        List<?> results = null;

        if (DashboardManagerImpl.MULTI_THREAD_ON) {
            results = super.execute(query);
        } else {
            this.setQuery(query);
            results = super.execute();
            graphPlots(results);
        }

        return results;
    }

    @Override
    public void setQuery(String query) {
        BoundQuery built = super.buildBoundQuery(query);
        super.setBoundQuery(built);
        super.setQuery(built.sql());
    }

    public List<GraphPlot[]> getGraphPlots() {
        return graphPlots;
    }

    @Override
    public String filterQueryString(String queryString) {
        return super.filterQueryString(queryString);
    }

    /**
     * Build graph data with GraphPlot objects and set them into the Indicator Bean for display.
     * Each row of graph plots is a new graph
     * Each GraphPlot column is a plot on the graph.
     * <p>
     * Not Thread Safe
     */
    private void graphPlots(List<?> results) {
        setGraphPlots(createGraphPlots(results));
    }

    public void setGraphPlots(List<GraphPlot[]> graphPlots) {
        this.graphPlots = graphPlots;
    }

    public static List<GraphPlot[]> createGraphPlots(List<?> results) {
        return createGraphPlots(results, showNumbers);
    }

    @SuppressWarnings("unchecked")
    static List<GraphPlot[]> createGraphPlots(List<?> results, boolean displayNumbers) {
        List<GraphPlot[]> graphPlotList = null;
        List<?> displayRows = displayNumbers ? results : results.stream()
                .map(row -> new java.util.LinkedHashMap<>((Map<String, Object>) row)).toList();
        if (!displayNumbers) convertCountsToPercentages(displayRows);
        for (Object row : displayRows) {
            if (graphPlotList == null) graphPlotList = new ArrayList<>();
            graphPlotList.add(createGraphPlots((Map<String, ?>) row, displayNumbers));
        }
        return graphPlotList;
    }

    @SuppressWarnings("unchecked")
    private static void convertCountsToPercentages(List<?> results) {
        BigDecimal denominator = BigDecimal.ZERO;
        for (Object row : results) {
            for (Object value : ((Map<String, ?>) row).values()) {
                denominator = denominator.add(asDecimal(value));
            }
        }
        if (denominator.signum() > 0) {
            for (Object row : results) {
                Map<String, Object> values = (Map<String, Object>) row;
                for (Map.Entry<String, Object> entry : values.entrySet()) {
                    BigDecimal numerator = asDecimal(entry.getValue());
                    entry.setValue(numerator.multiply(BigDecimal.valueOf(100))
                            .divide(denominator, MathContext.DECIMAL64));
                }
            }
        }
    }

    private static BigDecimal asDecimal(Object value) {
        if (value == null) return BigDecimal.ZERO;
        if (value instanceof Number || value instanceof String) return new BigDecimal(value.toString());
        throw new IllegalArgumentException("Unsupported indicator result type: " + value.getClass().getName());
    }

    /**
     * Value is the query result and key is the column (or result) alias
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static GraphPlot[] createGraphPlots(Map<String, ?> row, boolean displayNumbers) {

        List<GraphPlot> graphPlots = null;
        Iterator<?> it = row.keySet().iterator();

        while (it.hasNext()) {

            if (graphPlots == null) {
                graphPlots = new ArrayList<GraphPlot>();
            }

            GraphPlot graphPlot = new GraphPlot();
            String key = it.next() + "";
            Object value = null;

            if (key.equalsIgnoreCase("null")) {
                key = "";
            }

            key = key.trim();

            if (!key.isEmpty()) {
                value = row.get(key);
            } else {
                logger.warn("Null or Empty Key found for the label parameter of this graph plot.");
            }

            // Only pie charts for now - so the denom is out of 100 percent
            // unless boolean property SHOW_INDICATOR_DASHBOARD_NUMBERS=yes
            // in which case it is 1.
            graphPlot.setDenominator(displayNumbers ? 1.0 : 100.0);

            if (value instanceof String) {
                value = asDecimal(value);
            }
            if (value instanceof Number) {
                Number plot = (Number) value;
                graphPlot.setNumerator(plot.doubleValue());
            }

            graphPlot.setKey(key);
            graphPlot.setLabel(key);
            graphPlots.add(graphPlot);
        }

        GraphPlot[] graphPlotArray = new GraphPlot[graphPlots.size()];
        graphPlots.toArray(graphPlotArray);

        return graphPlotArray;
    }

    // helper utilities.

    /**
     * Serialises graph plots as a valid JSON array of series for use in HTML hidden inputs.
     * Format: [[["label1", value1], ["label2", value2]], ...]
     * Each series corresponds to one SQL result row; each element within a series is one column.
     * Using valid JSON (double-quoted strings) avoids client-side quote-replacement hacks that
     * corrupt labels containing apostrophes (e.g., "Women's Health").
     *
     * @param graphPlots list of series; each series is an array of GraphPlot objects
     * @return JSON string representation of the graph plot data
     */
    public static String plotsToStringArray(List<GraphPlot[]> graphPlots) {
        if (graphPlots == null || graphPlots.isEmpty()) {
            return "[]";
        }
        StringBuilder json = new StringBuilder("[");
        for (GraphPlot[] graphPlotArray : graphPlots) {
            json.append("[");
            for (GraphPlot graphPlot : graphPlotArray) {
                json.append("[\"");
                // Escape backslashes and double quotes so the output is always valid JSON
                String label = graphPlot.getLabel()
                        .replace("\\", "\\\\")
                        .replace("\"", "\\\"");
                json.append(label);
                json.append("\",");
                json.append(graphPlot.getNumerator());
                json.append("],");
            }
            if (graphPlotArray.length > 0) {
                json.deleteCharAt(json.length() - 1);
            }
            json.append("],");
        }
        json.deleteCharAt(json.length() - 1);
        json.append("]");
        return json.toString();
    }

    /**
     * Serializes the raw query rows as {@code {"results":[{"<label>":<value>},...]}}: one single-entry
     * object per result column, in row then column order. Valid JSON for any number of rows, with labels
     * escaped and numbers left as numbers (the shared outcomes publication reads it with a strict
     * parser, #5335). A row without columns contributes nothing.
     *
     * @param queryResultList rows as returned by the indicator query ({@code Map<String, ?>})
     * @return the JSON text
     */
    @SuppressWarnings("unchecked")
    public static String createOriginalGraphPlots(List<?> queryResultList) {
        ObjectNode root = PLOTS_MAPPER.createObjectNode();
        ArrayNode results = root.putArray("results");
        for (Object row : queryResultList) {
            Map<String, ?> theRow = (Map<String, ?>) row;
            for (Map.Entry<String, ?> column : theRow.entrySet()) {
                ObjectNode plot = results.addObject();
                plot.set(column.getKey(), PLOTS_MAPPER.valueToTree(column.getValue()));
            }
        }
        return root.toString();
    }

    public static String plotsToJson(List<GraphPlot[]> graphPlots) {
        StringBuilder json = new StringBuilder("");
        int index = 0;
        for (GraphPlot[] graphPlotArray : graphPlots) {
            json.append("{ 'results_" + index + "':[");
            for (GraphPlot graphPlot : graphPlotArray) {
                json.append("{'");
                json.append(graphPlot.getLabel());
                json.append("':");
                json.append(graphPlot.getNumerator());
                json.append("},");
            }
            json.deleteCharAt(json.length() - 1);

            json.append("]},");
            index++;
        }
        json.deleteCharAt(json.length() - 1);

        return json.toString();
    }

    public static String plotsToTooltipsStringArray(List<GraphPlot[]> graphPlots) {
        StringBuilder json = new StringBuilder("");
        for (GraphPlot[] graphPlotArray : graphPlots) {
            json.append("[");
            for (GraphPlot graphPlot : graphPlotArray) {
                json.append("'");
                json.append(graphPlot.getKey());
                json.append("'");
                json.append(",");
            }
            json.deleteCharAt(json.length() - 1);

            json.append("],");
        }
        json.deleteCharAt(json.length() - 1);
        return json.toString();
    }

    public static String plotsToJsonTooltips(List<GraphPlot[]> graphPlots) {
        StringBuilder json = new StringBuilder("");
        int index = 0;
        for (GraphPlot[] graphPlotArray : graphPlots) {
            json.append("{ 'toolTips_" + index + "':[");
            for (GraphPlot graphPlot : graphPlotArray) {
                json.append("'");
                json.append(graphPlot.getKey());
                json.append("'");
                json.append(",");
            }
            json.deleteCharAt(json.length() - 1);

            json.append("]},");
            index++;
        }
        json.deleteCharAt(json.length() - 1);
        return json.toString();
    }

}
