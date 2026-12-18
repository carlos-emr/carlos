<%@ taglib prefix="c" uri="jakarta.tags.core" %>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin,_admin.email" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin&type=_admin.email");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<!DOCTYPE html>

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>

    <title><fmt:message key="admin.manageEmails.title"/></title>
    <meta name="viewport" content="width=device-width,initial-scale=1.0">
    <c:set var="ctx" value="${ pageContext.request.contextPath }" scope="page"/>
    <link href="${ctx}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" type="text/css"/>
    <link href="${ctx}/library/jquery/jquery-ui-1.14.2.min.css" rel="stylesheet" type="text/css"/>
    <link href="${ctx}/library/flatpickr/flatpickr.min.css" rel="stylesheet" type="text/css"/>
    <link href="${ctx}/css/fontawesome-all.min.css" rel="stylesheet">

    <script type="text/javascript" src="${ctx}/library/jquery/jquery-3.7.1.min.js"></script>
    <script type="text/javascript" src="${ctx}/library/jquery/jquery.validate-1.21.0.min.js"></script>
    <script type="text/javascript" src="${ctx}/library/jquery/jquery-ui-1.14.2.min.js"></script>
    <script type="text/javascript" src="${ctx}/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>
    <script type="text/javascript" src="${ctx}/library/flatpickr/flatpickr.min.js"></script>
    <script src="${carlos:forHtmlAttribute(ctx)}/share/javascript/email-compose-popup.js"></script>
    <fmt:message key="email.compose.msg.copyFailed" var="emailCopyFailed"/>

    <style type="text/css">
        .search-email-menu {
            box-shadow: 0 2px 4px rgba(0, 0, 0, 0.1);
            overflow: hidden;
        }

        .email-status-card {
            box-shadow: 0 1px 2px rgba(0, 0, 0, 0.1);
            overflow: hidden;
        }

        .email-status-card table {
            margin-bottom: 0px;
        }

        .email-status-card table th,
        .email-status-card table td {
            padding: 0px;
        }

        /* Keep a gap after each card label: translated labels such as "Consentement" are longer. */
        .email-status-card .email-info-table th {
            padding-right: 0.75rem;
            white-space: nowrap;
        }

        .email-info-table th {
            width: 100px;
            font-weight: bold;
            color: #495057;
        }


        .email-info-table td {
            color: #6c757d;
        }

        .email-status-card .vertical-status-divider {
            border-left: 3px solid #008631;
        }

        .email-status-card .vertical-status-divider-resolved {
            border-left: 3px solid #008631 !important;
        }

        /* SUCCESS cards match their neutral "accepted" tag: grey, not the green of RESOLVED (#3834). */
        .email-status-card .vertical-status-divider-success {
            border-left: 3px solid #6c757d !important;
        }

        .email-status-card .vertical-status-divider-failed,
        .email-status-card .vertical-status-divider-blocked {
            border-left: 3px solid #c30010 !important;
        }

        .email-status-card .vertical-status-divider-pending {
            border-left: 3px solid #b58105 !important;
        }

        .email-status-card .vertical-status-divider-outbox {
            border-left: 3px solid #0747a1 !important;
        }

        .email-status-card .action-menu {
            float: right;
        }

        .email-status-card .status-and-date {
            float: left;
            display: flex;
            align-items: baseline;
            margin-top: 13px;
        }

        .email-status-card .status-tag {
            padding: 4px 6px;
            font-size: 11px;
            font-weight: 700;
            background-color: #cefad0;
            border-radius: 4px;
            color: #008631;
            margin-right: 5px;
            cursor: pointer;
            user-select: none;
        }

        .email-status-card .status-tag-resolved {
            background-color: #cefad0 !important;
            color: #008631 !important;
        }

        /* SUCCESS: accepted by the mail server, not proof of delivery (#3834), so neutral, not green. */
        .email-status-card .status-tag-accepted {
            background-color: #e9ecef !important;
            color: #343a40 !important;
        }

        .email-status-card .status-tag-failed,
        .email-status-card .status-tag-blocked {
            background-color: #ffe1e1 !important;
            color: #c30010 !important;
        }

        .email-status-card .status-tag-pending {
            background-color: #fff3cd !important;
            color: #664d03 !important;
        }

        .email-status-card .status-tag-outbox {
            background-color: #bbdffb !important;
            color: #0747a1 !important;
        }

        .email-status-card .status-tag-resolved:hover {
            background-color: #abf7b1 !important;
        }

        .email-status-card .status-tag-accepted:hover {
            background-color: #dee2e6 !important;
        }

        .email-status-card .status-tag-failed:hover,
        .email-status-card .status-tag-blocked:hover {
            background-color: #ffcbd1 !important;
        }

        .email-status-card .status-tag-pending:hover {
            background-color: #ffe69c !important;
        }

        .email-status-card .status-tag-outbox:hover {
            background-color: #90cbf9 !important;
        }

        .email-status-card .date-time {
            font-size: 13px;
            font-weight: 600;
        }

        .popover {
            max-width: 600px !important;
        }
    </style>

    <script type="text/javascript">
        const manageEmailsNoData = "<fmt:message key='admin.manageEmails.noData'/>";
        const manageEmailsFetchFailed = "<fmt:message key='admin.manageEmails.fetchFailed'/>";
        const manageEmailsResolveConfirm = "<fmt:message key='admin.manageEmails.resolveConfirm'/>";
        const manageEmailsResolved = "<fmt:message key='admin.manageEmails.resolved'/>";
        const manageEmailsResolveError = "<fmt:message key='admin.manageEmails.resolveError'/>";
        const manageEmailsServerError = "<fmt:message key='admin.manageEmails.serverError'/>";

        $(document).ready(function () {
            var searchDemoUrl = "${ctx}/demographic/SearchDemographic";
            $("#autocompletedemo").autocomplete({
                source: function (req, res) {
                    $.ajax({
                        url: searchDemoUrl,
                        type: 'POST',
                        data: { jqueryJSON: 'true', activeOnly: 'true', term: req.term },
                        success: function (data) { res(data); },
                        error: function () { res([]); }
                    });
                },
                minLength: 2,

                change: function (event, ui) {
                    if (!ui.item) {
                        $("#demographic_no").val("");
                    }
                },
                focus: function (event, ui) {
                    $("#autocompletedemo").val(ui.item.label);
                    return false;
                },
                select: function (event, ui) {
                    $("#autocompletedemo").val(ui.item.label);
                    $("#demographic_no").val(ui.item.value);
                    return false;
                }
            });

            $("#emailSearchForm").submit(function (event) {
                event.preventDefault();

                const searchData = $(this).serialize();
                const url = $(this).attr("action");

                const post = $.post(url, searchData);
                post.done(function (resultdata) {
                    HideSpin();
                    if (resultdata && resultdata.trim() !== "") {
                        $("#results").empty().append(resultdata);
                        document.querySelectorAll('#results [data-bs-toggle="popover"]').forEach(function(el) { new bootstrap.Popover(el); });
                    } else {
                        $("#results").empty().append("<p>" + manageEmailsNoData + "</p>");
                    }
                });

                post.fail(function (jqXHR, textStatus, errorThrown) {
                    HideSpin();
                    alert(manageEmailsFetchFailed);
                });

                return false;
            });
        });

        function resolve(emailLogId) {
            const answer = confirm(manageEmailsResolveConfirm);
            if (!answer) {
                return false;
            }

            ShowSpin(true);

            const url = $("#emailSearchForm").attr("action");
            const data = "method=setResolved&logId=" + emailLogId;

            $.ajax({
                url: url,
                method: 'POST',
                data: data,
                dataType: 'json',
                success: function (data, status, xhr) {
                    if (xhr.status !== 204) {
                        HideSpin();
                        alert(manageEmailsServerError);
                        return;
                    }
                    const statusElement = document.getElementById('emailStatus' + emailLogId);
                    const popover = bootstrap.Popover.getInstance(statusElement);
                    if (popover) {
                        popover.dispose();
                    }
                    statusElement.removeAttribute('data-bs-toggle');
                    statusElement.removeAttribute('data-bs-trigger');
                    statusElement.removeAttribute('data-bs-content');
                    $(statusElement).removeClass('status-tag-failed status-tag-pending').addClass('status-tag-resolved');
                    $('#cardBody' + emailLogId).removeClass('vertical-status-divider-failed vertical-status-divider-pending').addClass('vertical-status-divider-resolved');
                    $("#btnResolve" + emailLogId).remove();
                    $(statusElement).text(manageEmailsResolved);
                    HideSpin();
                },
                error: function (xhr, status, error) {
                    HideSpin();
                    if (xhr.responseJSON) {
                        alert(xhr.responseJSON.errorMessage);
                    } else {
                        alert(manageEmailsServerError);
                    }
                }
            });
        }

        function resend(emailLogId) {
            const url = $("#emailSearchForm").attr("action");
            const data = "method=resendEmail&logId=" + emailLogId;
            openEmailCompose(url + "?" + data, 1100, 1000, "${carlos:forJavaScript(emailCopyFailed)}");
        }

        function resetForm() {
            $("#emailSearchForm").trigger("reset");
            $("#results").empty();
            return false;
        }
    </script>

<body>
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
<jsp:include page="/WEB-INF/jsp/includes/spinner.jspf" flush="true"/>

<div id="bodyrow" class="container-fluid">
    <div id="bodycolumn" class="col-sm-12">

        <form id="emailSearchForm" action="${ctx}/admin/ManageEmails" onsubmit="ShowSpin(true);">

            <input type="hidden" name="method" value="fetchEmails"/>
            <fieldset class="search-email-menu border px-3 pb-3">
                <legend class="float-none w-auto p-2"><fmt:message key="admin.manageEmails.searchLegend"/></legend>
                <div class="row">
                    <div class="col-sm-3 mb-3">
                        <label for="dateBegin"><fmt:message key="admin.manageEmails.from"/></label>
                        <div class="input-group">
                            <input class="form-control" type="text" pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$"
                                   placeholder="<fmt:message key='admin.manageEmails.datePlaceholder'/>" id="dateBegin" name="dateBegin" required/>
                            <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                        </div>
                    </div>
                    <div class="col-sm-3 mb-3">
                        <label for="dateEnd"><fmt:message key="admin.manageEmails.to"/></label>
                        <div class="input-group">
                            <input class="form-control" type="text" pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$"
                                   placeholder="<fmt:message key='admin.manageEmails.datePlaceholder'/>" id="dateEnd" name="dateEnd" required/>
                            <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                        </div>
                    </div>
                    <div class="col-sm-6 mb-3">
                        <label for="autocompletedemo"><fmt:message key="admin.manageEmails.patientName"/></label>
                        <input class="form-control" type="text" placeholder="<fmt:message key='admin.manageEmails.patientPlaceholder'/>" id="autocompletedemo"/>
                        <input type="hidden" id="demographic_no" name="demographic_no" value="">
                    </div>
                </div>
                <div class="row mt-3">
                    <div class="col-sm-8 mb-3">
                        <label for="senderEmailAddress"><fmt:message key="admin.manageEmails.sender"/></label>
                        <select class="form-select" name="senderEmailAddress" id="senderEmailAddress">
                            <option value="-1"><fmt:message key="admin.manageEmails.all"/></option>
                            <c:forEach items="${ senderAccountList }" var="senderAccount">
                                <option value="${ senderAccount.senderEmail }">
                                    ${carlos:forHtml(senderAccount.senderFirstName)} ${carlos:forHtml(senderAccount.senderLastName)} (${carlos:forHtml(senderAccount.senderEmail)})
                                </option>
                            </c:forEach>
                        </select>
                    </div>
                    <div class="col-sm-4 mb-3">
                        <label for="emailStatus"><fmt:message key="admin.manageEmails.status"/></label>
                        <select class="form-select" name="emailStatus" id="emailStatus">
                            <option value="-1"><fmt:message key="admin.manageEmails.all"/></option>
                            <c:forEach items="${ emailStatusList }" var="status">
                                <%-- Worded from the bundle like the status tags; the option value stays the
                                     enum name. SUCCESS reads "accepted by mail server": the mail server
                                     accepted the message, which is not delivery (issue #3834). --%>
                                <fmt:message key="${status.messageKey}" var="statusLabel"/>
                                <option value="${ status }">
                                    ${carlos:forHtml(statusLabel)}
                                </option>
                            </c:forEach>
                        </select>
                    </div>
                </div>
                <%-- #5887: the reminder job's emails can be listed on their own. --%>
                <div class="row">
                    <div class="col-sm-4 mb-3">
                        <label for="emailType"><fmt:message key="admin.manageEmails.type"/></label>
                        <select class="form-select" name="emailType" id="emailType">
                            <option value="-1"><fmt:message key="admin.manageEmails.all"/></option>
                            <option value="${ emailReminderType }"><fmt:message key="admin.manageEmails.type.appointmentReminder"/></option>
                        </select>
                    </div>
                </div>
                <div class="row mt-3">
                    <div class="col-sm-12">
                        <button type="submit" id="btnFetch" class="btn btn-primary btn-md" value="<fmt:message key='admin.manageEmails.fetch'/>">
                            <span class="btn-label"><i class="fa-solid fa-magnifying-glass"></i></span>
                            <fmt:message key="admin.manageEmails.fetch"/>
                        </button>
                        <button class="btn btn-secondary btn-md" value="<fmt:message key='global.reset'/>" type="reset"
                                onclick="return resetForm();">
                            <span class="btn-label"><i class="fa-solid fa-repeat"></i></span>
                            <fmt:message key="global.reset"/>
                        </button>
                    </div>
                </div>
            </fieldset>

        </form>

        <div class="row">
            <div class="col-sm-12">
                <div id="results" class="mt-2">
                    <!-- container -->
                </div>
            </div>
        </div>
    </div>    <!-- body column -->
</div> <!-- body row -->

<script language="javascript">
    flatpickr("#dateBegin", {dateFormat: "Y-m-d", allowInput: true});
    flatpickr("#dateEnd", {dateFormat: "Y-m-d", allowInput: true});
</script>
</body>
