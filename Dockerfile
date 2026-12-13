# syntax=docker/dockerfile:1
FROM maven:3.9.11-eclipse-temurin-21@sha256:6fdc855a6ed81d288ca7ca37ac6ff5e9308b612485c0801d70b25a858c83d237 AS toolchain
WORKDIR /workspace

FROM toolchain AS build
COPY . .
# Keep the runtime JARs outside the BuildKit cache, including the forked test runner.
RUN --mount=type=cache,target=/root/.m2/repository,sharing=locked \
    mvn --batch-mode --no-transfer-progress clean verify && \
    mkdir -p /out/lib && \
    cp core/target/minibuild-core-*.jar \
       resolver/target/minibuild-resolver-*.jar \
       engine/target/minibuild-engine-*.jar \
       bootstrap/target/minibuild-bootstrap-*.jar \
       cli/target/minibuild-cli-*.jar \
       /root/.m2/repository/org/junit/platform/junit-platform-console-standalone/1.11.4/junit-platform-console-standalone-1.11.4.jar \
       /out/lib/

# The sample declares two versions using metadata-only fixture JARs.
RUN set -eu; \
    for version in 1.0 2.0; do \
        dir="samples/local/demo/text/$version"; \
        jar --create --file "$dir/text-$version.jar" -C "$dir" dependencies.json; \
    done

# MiniBuild calls JavaCompiler and launches a second JVM for JUnit.
FROM eclipse-temurin:21-jdk-jammy@sha256:d8f38a1b0dd10ea48bfdd161614157d29ef6154ca86371446dcd54cadcda8faf AS cli
COPY --from=build /out/lib/ /opt/minibuild/lib/
COPY --from=build /workspace/samples/ /opt/minibuild/samples/
WORKDIR /workspace
ENV HOME=/tmp
USER 1000:1000
RUN java -cp '/opt/minibuild/lib/*' org.example.minibuild.cli.MiniBuild inspect \
    /opt/minibuild/samples/four-module/minibuild.json /opt/minibuild/samples/local highest-version
ENTRYPOINT ["java", "-cp", "/opt/minibuild/lib/*", "org.example.minibuild.cli.MiniBuild"]
CMD ["inspect", "/opt/minibuild/samples/four-module/minibuild.json", "/opt/minibuild/samples/local", "nearest-wins"]
