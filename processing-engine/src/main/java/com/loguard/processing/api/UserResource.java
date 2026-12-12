package com.loguard.processing.api;

import com.loguard.processing.entity.Role;
import com.loguard.processing.security.UserService;
import com.loguard.processing.security.UserService.UserUpdate;
import com.loguard.processing.security.UserService.UserView;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.JsonObject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.util.List;

/**
 * User management (guide 12.2), ADMIN only (checked by UserService).
 *   GET    /api/users
 *   POST   /api/users              {"username", "password", "role": "ANALYST", "enabled": true}  -> 201
 *   PUT    /api/users/{username}   {"password"?, "role"?, "enabled"?}
 *   DELETE /api/users/{username}                                                    -> 204
 */
@Path("/users")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class UserResource {

    @Inject
    UserService users;

    @GET
    public List<UserView> list() {
        return users.list();
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    public Response create(JsonObject body, @Context HttpServletRequest request) {
        ApiInput.requireBody(body);
        UserView created = users.create(
                ApiInput.optString(body, "username"),
                ApiInput.optString(body, "password"),
                ApiInput.enumOrNull(Role.class, ApiInput.optString(body, "role"), "role"),
                ApiInput.optBoolean(body, "enabled"),
                caller(request));
        return Response.status(Response.Status.CREATED).entity(created).build();
    }

    @PUT
    @Path("/{username}")
    @Consumes(MediaType.APPLICATION_JSON)
    public UserView update(@PathParam("username") String username, JsonObject body,
                           @Context HttpServletRequest request) {
        ApiInput.requireBody(body);
        UserUpdate update = new UserUpdate(
                ApiInput.optString(body, "password"),
                ApiInput.enumOrNull(Role.class, ApiInput.optString(body, "role"), "role"),
                ApiInput.optBoolean(body, "enabled"));
        return users.update(username, update, caller(request));
    }

    @DELETE
    @Path("/{username}")
    public Response delete(@PathParam("username") String username, @Context HttpServletRequest request) {
        users.delete(username, caller(request));
        return Response.noContent().build();
    }

    private static String caller(HttpServletRequest request) {
        return request.getUserPrincipal().getName();
    }
}
