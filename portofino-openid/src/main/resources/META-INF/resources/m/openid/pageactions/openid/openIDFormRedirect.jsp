<%@ page contentType="text/html;charset=UTF-8" language="java"
         pageEncoding="UTF-8"
%><%@ taglib prefix="c" uri="jakarta.tags.core"
%><!DOCTYPE html>
<html>
<head>
    <title>OpenID Authentication - redirecting to your Provider</title>
</head>
<body onload="document.forms['openIDForm'].submit();">
    <jsp:useBean id="actionBean" scope="request" type="com.manydesigns.portofino.pageactions.openid.OpenIdLoginAction "/>
    <form name="openIDForm" action="<c:out value="${actionBean.openIdDestinationUrl}"/>" method="post" accept-charset="utf-8">
        <c:forEach var="param" items="${actionBean.openIdParameterMap}">
            <input type="hidden" name="<c:out value="${param.key}"/>" value="<c:out value="${param.value}"/>"/>
        </c:forEach>
        <button type="submit">Redirection to the selected OpenID provider should happen automatically. If not, click on this button.</button>
    </form>
</body>
</html>
