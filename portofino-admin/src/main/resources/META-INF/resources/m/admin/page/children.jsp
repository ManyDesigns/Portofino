<%@ page contentType="text/html;charset=UTF-8" language="java"
         pageEncoding="UTF-8"
%><%@ page import="org.apache.commons.text.StringEscapeUtils"
%><%@ taglib prefix="c" uri="jakarta.tags.core"
%><%@ taglib prefix="stripes" uri="http://stripes.sourceforge.net/stripes-dynattr.tld"
%><%@ taglib prefix="mde" uri="/manydesigns-elements"
%><%@ taglib tagdir="/WEB-INF/tags" prefix="portofino"
%><%@ taglib prefix="fmt" uri="jakarta.tags.fmt"
%><jsp:useBean id="actionBean" scope="request"
               type="com.manydesigns.portofino.actions.admin.page.PageAdminAction"
/><stripes:layout-render name="/theme/templates/${actionBean.pageTemplate}/modal.jsp">
    <stripes:layout-component name="contentHeader">
        <mde:sessionMessages />
    </stripes:layout-component>
    <stripes:layout-component name="pageTitle">
        <fmt:message key="page.children.for._">
            <fmt:param value="<%= StringEscapeUtils.escapeHtml4(actionBean.getPage().getTitle()) %>" />
        </fmt:message>
    </stripes:layout-component>
    <stripes:layout-component name="pageBody">
        <stripes:form action="/actions/admin/page" method="post" enctype="multipart/form-data">
            <%@include file="children-tables.jsp"%>
            <div class="form-group">
                <portofino:buttons list="page-children-edit" />
            </div>
        </stripes:form>
    </stripes:layout-component>
</stripes:layout-render>
