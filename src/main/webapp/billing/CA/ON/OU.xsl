<?xml version="1.0" encoding="UTF-8"?>
<!--
  Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
  SPDX-License-Identifier: GPL-2.0-or-later

  Clean-room XSLT 1.0 stylesheet rendering Ontario MOH Outside-Use / Service Detail (OU) XML reports.
-->
<xsl:stylesheet version="1.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform">
    <xsl:output method="html" encoding="UTF-8" indent="yes"/>

    <xsl:template match="/">
        <article class="moh-report moh-report-ou">
            <xsl:if test="REPORT/REPORT-DTL">
                <header class="moh-report-header">
                    <h1>
                        <xsl:value-of select="REPORT/REPORT-DTL/REPORT-NAME"/>
                    </h1>
                    <dl class="moh-report-meta">
                        <xsl:if test="normalize-space(REPORT/REPORT-DTL/REPORT-ID) != ''">
                            <dt>Report ID</dt>
                            <dd><xsl:value-of select="REPORT/REPORT-DTL/REPORT-ID"/></dd>
                        </xsl:if>
                        <xsl:if test="normalize-space(REPORT/REPORT-DTL/REPORT-DATE) != ''">
                            <dt>Report Date</dt>
                            <dd><xsl:value-of select="REPORT/REPORT-DTL/REPORT-DATE"/></dd>
                        </xsl:if>
                        <xsl:if test="normalize-space(REPORT/REPORT-DTL/REPORT-PERIOD-START) != ''">
                            <dt>Period Start</dt>
                            <dd><xsl:value-of select="REPORT/REPORT-DTL/REPORT-PERIOD-START"/></dd>
                        </xsl:if>
                        <xsl:if test="normalize-space(REPORT/REPORT-DTL/REPORT-PERIOD-END) != ''">
                            <dt>Period End</dt>
                            <dd><xsl:value-of select="REPORT/REPORT-DTL/REPORT-PERIOD-END"/></dd>
                        </xsl:if>
                    </dl>
                </header>
            </xsl:if>

            <xsl:for-each select="REPORT/GROUP">
                <section class="moh-report-group">
                    <xsl:if test="GROUP-DTL">
                        <h2>Group Details</h2>
                        <dl class="moh-report-meta">
                            <xsl:if test="normalize-space(GROUP-DTL/GROUP-NAME) != ''">
                                <dt>Group Name</dt>
                                <dd><xsl:value-of select="GROUP-DTL/GROUP-NAME"/></dd>
                            </xsl:if>
                            <xsl:if test="normalize-space(GROUP-DTL/GROUP-ID) != ''">
                                <dt>Group ID</dt>
                                <dd><xsl:value-of select="GROUP-DTL/GROUP-ID"/></dd>
                            </xsl:if>
                            <xsl:if test="normalize-space(GROUP-DTL/GROUP-TYPE) != ''">
                                <dt>Group Type</dt>
                                <dd><xsl:value-of select="GROUP-DTL/GROUP-TYPE"/></dd>
                            </xsl:if>
                        </dl>
                    </xsl:if>

                    <xsl:for-each select="PROVIDER">
                        <section class="moh-report-provider">
                            <xsl:if test="PROVIDER-DTL">
                                <h3>Physician</h3>
                                <dl class="moh-report-meta">
                                    <xsl:if test="normalize-space(PROVIDER-DTL/PROVIDER-NUMBER) != ''">
                                        <dt>Provider Number</dt>
                                        <dd><xsl:value-of select="PROVIDER-DTL/PROVIDER-NUMBER"/></dd>
                                    </xsl:if>
                                    <dt>Provider Name</dt>
                                    <dd>
                                        <xsl:value-of select="PROVIDER-DTL/PROVIDER-LAST-NAME"/>
                                        <xsl:if test="normalize-space(PROVIDER-DTL/PROVIDER-FIRST-NAME) != ''">
                                            <xsl:text>, </xsl:text>
                                            <xsl:value-of select="PROVIDER-DTL/PROVIDER-FIRST-NAME"/>
                                        </xsl:if>
                                        <xsl:if test="normalize-space(PROVIDER-DTL/PROVIDER-MIDDLE-NAME) != ''">
                                            <xsl:text> </xsl:text>
                                            <xsl:value-of select="PROVIDER-DTL/PROVIDER-MIDDLE-NAME"/>
                                        </xsl:if>
                                    </dd>
                                </dl>
                            </xsl:if>

                            <xsl:if test="PATIENT/SERVICE-DTL1">
                                <table class="moh-report-table">
                                    <thead>
                                        <tr>
                                            <th scope="col">Patient</th>
                                            <th scope="col">Health Number</th>
                                            <th scope="col">Birth Date</th>
                                            <th scope="col">Sex</th>
                                            <th scope="col">Service Date</th>
                                            <th scope="col">Service Code</th>
                                            <th scope="col">Service Description</th>
                                            <th scope="col" class="moh-report-numeric">Amount</th>
                                        </tr>
                                    </thead>
                                    <tbody>
                                        <xsl:for-each select="PATIENT">
                                            <xsl:for-each select="SERVICE-DTL1">
                                                <tr>
                                                    <td>
                                                        <xsl:value-of select="../PATIENT-DTL/PATIENT-LAST-NAME"/>
                                                        <xsl:if test="normalize-space(../PATIENT-DTL/PATIENT-FIRST-NAME) != ''">
                                                            <xsl:text>, </xsl:text>
                                                            <xsl:value-of select="../PATIENT-DTL/PATIENT-FIRST-NAME"/>
                                                        </xsl:if>
                                                    </td>
                                                    <td><xsl:value-of select="../PATIENT-DTL/PATIENT-HEALTH-NUMBER"/></td>
                                                    <td><xsl:value-of select="../PATIENT-DTL/PATIENT-BIRTHDATE"/></td>
                                                    <td><xsl:value-of select="../PATIENT-DTL/PATIENT-SEX"/></td>
                                                    <td><xsl:value-of select="SERVICE-DATE"/></td>
                                                    <td><xsl:value-of select="SERVICE-CODE"/></td>
                                                    <td><xsl:value-of select="SERVICE-DESCRIPTION"/></td>
                                                    <td class="moh-report-numeric">
                                                        <xsl:if test="normalize-space(SERVICE-AMT) != ''">
                                                            <xsl:text>$</xsl:text>
                                                            <xsl:value-of select="SERVICE-AMT"/>
                                                        </xsl:if>
                                                    </td>
                                                </tr>
                                            </xsl:for-each>
                                        </xsl:for-each>
                                    </tbody>
                                </table>
                            </xsl:if>
                        </section>
                    </xsl:for-each>
                </section>
            </xsl:for-each>
        </article>
    </xsl:template>
</xsl:stylesheet>
