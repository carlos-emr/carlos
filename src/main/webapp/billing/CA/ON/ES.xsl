<?xml version="1.0" encoding="UTF-8"?>
<!--
  Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
  SPDX-License-Identifier: GPL-2.0-or-later

  Clean-room XSLT 1.0 stylesheet rendering Ontario MOH Enrolment Summary (ES) XML reports.
-->
<xsl:stylesheet version="1.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform">
    <xsl:output method="html" encoding="UTF-8" indent="yes"/>

    <xsl:template match="/">
        <article class="moh-report moh-report-es">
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
                        <xsl:if test="normalize-space(REPORT/REPORT-DTL/REPORT-AS-OF-DATE) != ''">
                            <dt>As Of Date</dt>
                            <dd><xsl:value-of select="REPORT/REPORT-DTL/REPORT-AS-OF-DATE"/></dd>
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

                            <xsl:if test="MEMBER-DTL or TOTAL-DTL">
                                <table class="moh-report-table">
                                    <thead>
                                        <tr>
                                            <th scope="col">Member Type</th>
                                            <th scope="col" class="moh-report-numeric">Total</th>
                                        </tr>
                                    </thead>
                                    <tbody>
                                        <xsl:for-each select="MEMBER-DTL">
                                            <tr>
                                                <td><xsl:value-of select="MEMBER-TYPE"/></td>
                                                <td class="moh-report-numeric"><xsl:value-of select="MEMBER-TYPE-TOTAL"/></td>
                                            </tr>
                                        </xsl:for-each>
                                    </tbody>
                                    <xsl:if test="TOTAL-DTL">
                                        <tfoot>
                                            <tr>
                                                <th scope="row">Total Enrolment</th>
                                                <td class="moh-report-numeric">
                                                    <xsl:value-of select="TOTAL-DTL/MEMBER-TOTAL"/>
                                                </td>
                                            </tr>
                                        </tfoot>
                                    </xsl:if>
                                </table>
                            </xsl:if>
                        </section>
                    </xsl:for-each>
                </section>
            </xsl:for-each>
        </article>
    </xsl:template>
</xsl:stylesheet>
