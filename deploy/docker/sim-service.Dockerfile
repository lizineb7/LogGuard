# Builds ONE simulated service (auth-service, api-service or web-service) and runs it on WildFly.
# Build context = repository root.
# Build arguments:
#   WILDFLY_TAG  pinned WildFly image tag (Compose passes the value from deploy/.env;
#                the default below must stay equal to it)
#   MODULE       Maven module folder, e.g. simulated-services/auth-service
ARG WILDFLY_TAG=34.0.1.Final-jdk17

# ---- Stage 1: compile the WAR with Maven and Java 17 ----
FROM maven:3.9-eclipse-temurin-17 AS build
ARG MODULE
WORKDIR /src
COPY . .
# -pl: build only this module; -am: also build what it needs (parent poms, common).
# The cache mount keeps downloaded dependencies between builds, so rebuilds are fast.
RUN --mount=type=cache,target=/root/.m2 mvn -q -B -pl ${MODULE} -am package -DskipTests

# ---- Stage 2: run the WAR on WildFly (default standalone.xml: light, no messaging) ----
FROM quay.io/wildfly/wildfly:${WILDFLY_TAG}
ARG MODULE
# Deployed as ROOT.war, so the context root is "/" (e.g. /api/login, not /auth-service/api/login).
COPY --from=build --chown=jboss:jboss /src/${MODULE}/target/*.war /opt/jboss/wildfly/standalone/deployments/ROOT.war
# Setting JAVA_OPTS replaces WildFly's defaults, which is why preferIPv4Stack is repeated.
ENV JAVA_OPTS="-Xms64m -Xmx256m -Djava.net.preferIPv4Stack=true"
EXPOSE 8080
CMD ["/opt/jboss/wildfly/bin/standalone.sh", "-b", "0.0.0.0"]
