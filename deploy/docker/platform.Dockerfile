# Builds the LogGuard platform image: ONE WildFly with the full profile (it includes the JMS broker)
# hosting two WARs:
#   ingestion.war  -> context /ingestion  (receives logs, puts them on the JMS queue)
#   ROOT.war       -> context /           (processing engine, REST API and UI)
# Build context = repository root.
ARG WILDFLY_TAG=34.0.1.Final-jdk17

# ---- Stage 1: compile both WARs with Maven and Java 17 ----
# processing-engine also builds the React UI: Maven downloads Node.js (kept in the .m2 cache) and runs npm
# (packages kept in the .npm cache), so rebuilds do not download them again.
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.m2 --mount=type=cache,target=/root/.npm     mvn -q -B -pl ingestion-service,processing-engine -am package -DskipTests

# ---- Stage 2: configure WildFly, then add the WARs ----
FROM quay.io/wildfly/wildfly:${WILDFLY_TAG}

# Student B (datasource): PostgreSQL JDBC driver, used by "module add" in configure.cli.
# --chmod is needed: a downloaded file is otherwise readable by root only, and the CLI runs as user jboss.
ADD --chmod=644 https://jdbc.postgresql.org/download/postgresql-42.7.4.jar /tmp/postgresql.jar

# Run configure.cli now (offline, embedded server), so the server starts already configured.
# The rm deletes what that offline run leaves behind: Docker cannot rename the "current" history folder
# created in an image layer, which would make the real start fail.
COPY deploy/wildfly/configure.cli /tmp/configure.cli
RUN /opt/jboss/wildfly/bin/jboss-cli.sh --file=/tmp/configure.cli \
 && rm -rf /opt/jboss/wildfly/standalone/configuration/standalone_xml_history/current \
           /opt/jboss/wildfly/standalone/data \
           /opt/jboss/wildfly/standalone/log \
           /opt/jboss/wildfly/standalone/tmp

COPY --from=build --chown=jboss:jboss /src/ingestion-service/target/ingestion.war /opt/jboss/wildfly/standalone/deployments/
COPY --from=build --chown=jboss:jboss /src/processing-engine/target/ROOT.war /opt/jboss/wildfly/standalone/deployments/

EXPOSE 8080 5514/udp
CMD ["/opt/jboss/wildfly/bin/standalone.sh", "-c", "standalone-full.xml", "-b", "0.0.0.0"]
