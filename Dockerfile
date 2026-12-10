# Java servislerinin ortak imajı (ADR-0013): derleme Maven aşamasında, çalışma yalnızca JRE ile. Hangi modülün jar'ı
# alınacağı MODULE ile verilir; derleme aşaması bütün servislerde aynıdır, Docker bir kez çalıştırır.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -Dmaven.test.skip=true package

FROM eclipse-temurin:21-jre
ARG MODULE
WORKDIR /app
COPY --from=build /src/${MODULE}/target/${MODULE}-0.1.0-SNAPSHOT.jar app.jar
# Servis yönetici (root) olmayan bir kullanıcıyla çalışır
USER 10001
# Dizüstü belleğini korumak için JVM sınırı; kayıtlar ve zaman damgaları UTC
ENTRYPOINT ["java", "-Xmx256m", "-Duser.timezone=UTC", "-jar", "/app/app.jar"]
