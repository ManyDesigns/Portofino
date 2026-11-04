<%@ page import="com.manydesigns.portofino.pageactions.AbstractPageAction" %><%@
    page import="com.manydesigns.portofino.servlets.ErrorDetails" %><%@
    page contentType="text/html;charset=UTF-8" language="java" pageEncoding="UTF-8" %><%@
    taglib prefix="c" uri="jakarta.tags.core"%><%@
    taglib prefix="stripes" uri="http://stripes.sourceforge.net/stripes-dynattr.tld"%><%@
    taglib prefix="mde" uri="/manydesigns-elements"%><%@
    taglib prefix="fmt" uri="jakarta.tags.fmt" %><%--
--%><stripes:layout-render name="/theme/templates/default/normal.jsp">
    <jsp:useBean id="actionBean" scope="request" type="com.manydesigns.portofino.pageactions.AbstractPageAction"/>
    <stripes:layout-component name="pageTitle">
        <c:out value="${actionBean.pageInstance.page.title}"/>
    </stripes:layout-component>
    <stripes:layout-component name="pageBody">
        <%
            Object exception = request.getAttribute(AbstractPageAction.PORTOFINO_PAGEACTION_EXCEPTION);
            Object errorId = request.getAttribute(ErrorDetails.ERROR_ID_ATTRIBUTE);
            if(exception instanceof Throwable) {
                //Only the error id, unless error.details.visible is set
                pageContext.setAttribute("exceptionString",
                        ErrorDetails.describe(errorId != null ? errorId.toString() : "", (Throwable) exception));
            } else {
                pageContext.setAttribute("exceptionString", "unknown");
            }
        %>
        <div class="alert alert-danger">
            <button data-dismiss="alert" class="close" type="button">&times;</button>
            <ul class="errorMessages">
                <li>
                    <fmt:message key="this.page.has.thrown.an.exception.during.execution">
                        <fmt:param value="${mde:escapeHtml(exceptionString)}" />
                    </fmt:message>
                </li>
            </ul>
        </div>
    </stripes:layout-component>
</stripes:layout-render>
