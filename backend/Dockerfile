# --- Etapa 1: build (compila o projeto com Maven) ---
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app

# copia só o pom.xml primeiro, pra aproveitar cache de dependências
# (se o pom não mudar, o Docker não baixa tudo de novo a cada build)
COPY pom.xml .
RUN mvn dependency:go-offline -B

COPY src ./src
RUN mvn clean package -DskipTests -B

# --- Etapa 2: runtime (imagem final, só com o Java pra rodar o jar) ---
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

# Sem isso o processo roda como root dentro do container (padrão da imagem
# base) — desnecessário aqui, já que a aplicação só escuta uma porta >1024
# e não precisa de nenhum privilégio de sistema. Scanners de segurança
# (Trivy, Snyk etc.) sinalizam container rodando como root por padrão.
# fontconfig + fontes: o PDFBox usa o Java2D para desenhar as páginas das provas do ENEM como
# imagem (ProvaPdfLeitor), e na imagem Alpine o Java2D precisa delas para fontes não embutidas.
RUN apk add --no-cache fontconfig ttf-dejavu

RUN addgroup -S askia && adduser -S askia -G askia
USER askia

COPY --from=build /app/target/*.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]