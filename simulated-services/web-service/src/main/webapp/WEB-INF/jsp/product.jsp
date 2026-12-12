<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%-- One product (/product?id=...), or "not found" when ProductServlet did not set "product". --%>
<%@ include file="header.jspf" %>
  <c:choose>
    <c:when test="${not empty product}">
      <div class="card">
        <h1><c:out value="${product.name}"/></h1>
        <p><c:out value="${product.description}"/></p>
        <p class="price"><c:out value="${product.priceLabel}"/></p>
        <p class="muted">Product #${product.id}</p>
      </div>
    </c:when>
    <c:otherwise>
      <div class="card">
        <h1>Product not found</h1>
        <p>This product does not exist. <a href="${ctx}/products">Back to the products</a></p>
      </div>
    </c:otherwise>
  </c:choose>
<%@ include file="footer.jspf" %>
