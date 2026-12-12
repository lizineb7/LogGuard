<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%-- Login form (GET /login), shown again with an error after a failed POST /login. --%>
<%@ include file="header.jspf" %>
  <div class="card" style="max-width:380px; margin:0 auto">
    <h1>Log in</h1>
    <c:if test="${not empty error}"><p class="error"><c:out value="${error}"/></p></c:if>
    <form action="${ctx}/login" method="post">
      <label for="user">User name</label>
      <input type="text" id="user" name="user" value="<c:out value='${user}'/>" autocomplete="username" required>
      <label for="password">Password</label>
      <input type="password" id="password" name="password" autocomplete="current-password" required>
      <p><button class="btn" type="submit">Log in</button></p>
    </form>
    <p class="muted">Demo accounts: admin / secret, alice / alice123, bob / bob123.</p>
  </div>
<%@ include file="footer.jspf" %>
