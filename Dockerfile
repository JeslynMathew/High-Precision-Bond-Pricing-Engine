# Production image. Base images are pinned to an exact JDK/JRE patch release; the project itself has
# ZERO third-party dependencies, so there is no lockfile to drift. Tests run during the build: a failing
# invariant fails the image build.
FROM eclipse-temurin:21.0.5_11-jdk-jammy AS build
WORKDIR /app
COPY scripts ./scripts
COPY src ./src
COPY tests ./tests
RUN sh scripts/build.sh && sh scripts/test.sh

FROM eclipse-temurin:21.0.5_11-jre-jammy
WORKDIR /app
COPY --from=build /app/build/yubi-pricing.jar ./yubi-pricing.jar
COPY data ./data
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/yubi-pricing.jar"]
# default: end-to-end demo on the sample data. Override with:  docker run -p 8080:8080 yubi-bond serve
CMD ["demo", "data/sample_bonds.csv", "20000"]
