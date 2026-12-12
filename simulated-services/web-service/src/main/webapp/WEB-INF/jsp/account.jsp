<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%-- Protected page (AuthFilter): only reachable with a logged-in session. --%>
<%@ include file="header.jspf" %>
  <div class="card">
    <h1>Welcome, <c:out value="${sessionScope.user}"/></h1>
    <p>You are logged in. This page is protected: without a session, the visit is logged as ACCESS_DENIED
       and you are sent to the login page.</p>
    <p><a class="btn" href="${ctx}/products">Continue shopping</a></p>
  </div>
<%@ include file="footer.jspf" %>
