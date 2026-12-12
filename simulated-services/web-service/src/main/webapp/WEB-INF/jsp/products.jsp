<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%-- Product list, used by /products and by /search (then "q" is set). --%>
<%@ include file="header.jspf" %>
  <c:choose>
    <c:when test="${q != null}">
      <h1>Search: "<c:out value="${q}"/>"</h1>
      <p class="muted">${products.size()} product(s) found.</p>
    </c:when>
    <c:otherwise>
      <h1>Products</h1>
    </c:otherwise>
  </c:choose>
  <div class="grid">
    <c:forEach var="p" items="${products}">
      <div class="card">
        <h3><a href="${ctx}/product?id=${p.id}"><c:out value="${p.name}"/></a></h3>
        <p><c:out value="${p.description}"/></p>
        <p class="price"><c:out value="${p.priceLabel}"/></p>
      </div>
    </c:forEach>
  </div>
<%@ include file="footer.jspf" %>
