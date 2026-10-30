<%@ page contentType="text/html;charset=UTF-8" language="java"
         pageEncoding="UTF-8"
%><%@ taglib prefix="c" uri="jakarta.tags.core"
%><%@ taglib prefix="stripes" uri="http://stripes.sourceforge.net/stripes-dynattr.tld"
%><%@ taglib prefix="mde" uri="/manydesigns-elements"
%><%@ taglib prefix="fmt" uri="jakarta.tags.fmt" %>
<stripes:layout-render name="/theme/templates/dialog/modal.jsp">
    <jsp:useBean id="actionBean" scope="request" type="com.manydesigns.portofino.actions.user.LoginAction"/>
    <stripes:layout-component name="pageTitle">
        <fmt:message key='mfa.title' />
    </stripes:layout-component>
    <stripes:layout-component name="pageBody">
        <fmt:message key='mfa.code.sent'>
            <fmt:param value="${mde:escapeHtml(actionBean.mfaHint)}" />
        </fmt:message>
        <stripes:form action="${actionBean.context.actionPath}" method="post" class="spacingTop">
            <div class="form-group">
                <input type="text" name="mfaCode" id="mfaCode" class="form-control" autocomplete="one-time-code"
                       inputmode="numeric" maxlength="12" placeholder="<fmt:message key='mfa.code'/>" />
            </div>
            <div class="marginTop20px">
                <button type="submit" name="verifyMfa" class="btn btn-primary"><fmt:message key='mfa.verify'/></button>
                <button type="submit" name="resendMfa" class="btn btn-default"><fmt:message key='mfa.resend'/></button>
                <button type="submit" name="cancel" class="btn btn-default"><fmt:message key='cancel'/></button>
            </div>
            <input type="hidden" name="returnUrl" value="<c:out value="${actionBean.returnUrl}"/>"/>
        </stripes:form>
        <script type="text/javascript">
            $('#mfaCode').focus();
        </script>
    </stripes:layout-component>
</stripes:layout-render>
