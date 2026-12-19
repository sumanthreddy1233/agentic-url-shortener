FROM eclipse-temurin:21-jre
ARG MODULE
COPY ${MODULE}/target/${MODULE}-*.jar /app.jar
USER 10001
ENTRYPOINT ["java","-jar","/app.jar"]
