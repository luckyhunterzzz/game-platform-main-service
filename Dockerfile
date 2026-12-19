FROM eclipse-temurin:21-jdk-jammy AS build
WORKDIR /app

COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN chmod +x mvnw

RUN --mount=type=cache,target=/root/.m2 ./mvnw -B dependency:go-offline

COPY src src
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -DskipTests package

FROM eclipse-temurin:21-jre-noble
WORKDIR /app

ENV TESSDATA_PREFIX=/usr/share/tesseract-ocr/5/tessdata

RUN apt-get update \
    && apt-get install -y --no-install-recommends \
        curl tesseract-ocr tesseract-ocr-eng tesseract-ocr-rus tesseract-ocr-jpn \
    && rm -rf /var/lib/apt/lists/*

RUN useradd -ms /bin/bash mainuser

COPY --from=build --chown=mainuser:mainuser /app/target/game-platform-main-service-*.jar app.jar

USER mainuser

RUN --network=none --mount=type=bind,from=build,source=/app/target/test-classes,target=/ocr-check \
    java -Dloader.path=/ocr-check/ \
         -Dloader.main=com.gameplatform.mainservice.recognition.service.OcrSmokeCheck \
         -cp app.jar org.springframework.boot.loader.launch.PropertiesLauncher

ENV JAVA_OPTS="-Xms256m -Xmx512m"

EXPOSE 8082

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
