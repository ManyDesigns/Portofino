<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" isErrorPage="true" session="false"
    import="com.manydesigns.portofino.servlets.ErrorDetails,
            jakarta.servlet.RequestDispatcher,
            org.apache.commons.lang3.exception.ExceptionUtils,
            org.apache.commons.text.StringEscapeUtils,
            org.slf4j.LoggerFactory,
            java.text.MessageFormat,
            java.util.Locale,
            java.util.MissingResourceException,
            java.util.ResourceBundle"
%><%--
    Default error page (see the web-fragment of portofino-base): unlike the container's, it doesn't show the
    exception, its stack trace or the server version. Unhandled exceptions are logged with an error id that is
    shown to the user.
--%><%
    Object statusAttribute = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
    int status = statusAttribute instanceof Integer ? (Integer) statusAttribute : 500;
    //exception is the implicit object of error pages
    String errorId = null;
    if(exception != null) {
        errorId = ErrorDetails.log(LoggerFactory.getLogger("com.manydesigns.portofino.servlets.ErrorPage"),
                "Unhandled exception for " + request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI), exception);
    }
    ResourceBundle bundle;
    try {
        bundle = ResourceBundle.getBundle("com.manydesigns.portofino.servlets.ErrorPageMessages", request.getLocale(),
                ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
    } catch (MissingResourceException e) {
        bundle = ResourceBundle.getBundle("com.manydesigns.portofino.servlets.ErrorPageMessages", Locale.ROOT);
    }
    String title = bundle.containsKey("title." + status) ? bundle.getString("title." + status) : bundle.getString("title");
    String message = bundle.containsKey("message." + status) ? bundle.getString("message." + status) : bundle.getString("message");
    response.setHeader("Cache-Control", "no-store");
%><!DOCTYPE html>
<html lang="<%= StringEscapeUtils.escapeHtml4(bundle.getLocale().getLanguage().isEmpty() ? "en" : bundle.getLocale().getLanguage()) %>">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title><%= StringEscapeUtils.escapeHtml4(title) %></title>
    <style>
        body { font-family: sans-serif; margin: 3em auto; max-width: 40em; padding: 0 1em; color: #333; }
        h1 { font-size: 1.5em; }
        code { background: #eee; padding: 0.1em 0.3em; }
    </style>
</head>
<body>
<h1><%= StringEscapeUtils.escapeHtml4(title) %></h1>
<p><%= StringEscapeUtils.escapeHtml4(message) %></p>
<% if(errorId != null) { %>
<p><%= StringEscapeUtils.escapeHtml4(MessageFormat.format(bundle.getString("reference"), errorId)) %></p>
<% if(ErrorDetails.isVisible()) { %>
<p><code><%= StringEscapeUtils.escapeHtml4(ExceptionUtils.getRootCauseMessage(exception)) %></code></p>
<% } %>
<% } %>
<p><a href="<%= StringEscapeUtils.escapeHtml4(request.getContextPath()) %>/"><%= StringEscapeUtils.escapeHtml4(bundle.getString("home")) %></a></p>
</body>
</html>
