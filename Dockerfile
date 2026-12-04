FROM --platform=$BUILDPLATFORM quay.io/quarkus/ubi10-quarkus-mandrel-builder-image:jdk-25 AS builder

USER root
WORKDIR /project
COPY .. .

RUN sed -i 's/\r$//' ./gradlew && chmod +x ./gradlew

RUN chown -R 1001:0 /project

USER 1001

RUN ./gradlew build --no-daemon \
    -Dquarkus.native.enabled=true \
    -Dquarkus.package.jar.enabled=false \
    -Dquarkus.native.native-image-xmx=7g \
    -Dquarkus.native.additional-build-args=-J-XX:ActiveProcessorCount=2 \
    -x test -x integrationTest


FROM registry.access.redhat.com/ubi10/ubi-minimal:latest

WORKDIR /work/
RUN mkdir -p /work/logs \
    && chown -R 1001:root /work \
    && chmod -R "g+rwX" /work

COPY --chown=1001:root --from=builder /project/build/*-runner /work/application
RUN chmod +x /work/application

EXPOSE 8080
USER 1001
ENTRYPOINT ["./application", "-Dquarkus.http.host=0.0.0.0"]