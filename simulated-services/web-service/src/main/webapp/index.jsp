<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%-- Home page (welcome file of "/"). --%>
<% request.setAttribute("pageTitle", "Home"); %>
<%@ include file="/WEB-INF/jsp/header.jspf" %>
  <div class="card">
    <h1>Welcome to the LogGuard Demo Shop</h1>
    <p>A small shop used to produce realistic traffic for the LogGuard monitoring platform.</p>
    <p>
      <a class="btn" href="${ctx}/products">Browse the products</a>
      <c:if test="${empty sessionScope.user}"><a class="btn" href="${ctx}/login">Log in</a></c:if>
    </p>
    <p class="muted">Demo accounts: admin / secret, alice / alice123, bob / bob123.</p>
  </div>
<%@ include file="/WEB-INF/jsp/footer.jspf" %>
