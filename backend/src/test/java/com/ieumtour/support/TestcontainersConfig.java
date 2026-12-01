package com.ieumtour.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * DB까지 거치는 시험에서 쓰는 진짜 PostgreSQL. 시험이 시작될 때 도커로 띄우고 끝나면 지운다.
 *
 * <ul>
 *   <li>시험 클래스에 {@code @Import(TestcontainersConfig.class)}를 붙이면 된다. {@code @ServiceConnection}이 접속 정보를
 *       자동으로 넣어 주므로 .env 가 없어도 돈다(CI 포함). 이 PC에서 도커가 켜져 있어야 한다.
 *   <li>표는 {@code docker compose}와 같은 방법으로 만든다: 저장소의 {@code db/} 스크립트를 DB가 처음 켜질 때 차례로 돌린다.
 *       다만 예시 데이터({@code *_sample.sql})는 넣지 않는다 — 시험은 자기 데이터({@code src/test/resources})로 돈다.
 * </ul>
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfig {

    /** docker-compose.yml 과 같은 판을 쓴다. 판을 바꾸면 두 곳을 같이 바꾼다. */
    public static final String POSTGRES_IMAGE = "postgres:18-alpine";

    /** 저장소의 db/ 폴더. 시험은 backend/ 에서 돌므로 한 단계 위다. */
    static final Path DB_SCRIPTS = Path.of("..", "db");

    /** 표 스크립트만 넣은 PostgreSQL. */
    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return withDbScripts(new PostgreSQLContainer(DockerImageName.parse(POSTGRES_IMAGE)), false);
    }

    /** db/ 의 SQL 파일을 DB가 처음 켜질 때 돌도록 컨테이너에 넣는다. {@code includeSample}이 거짓이면 예시 데이터는 뺀다. */
    public static PostgreSQLContainer withDbScripts(PostgreSQLContainer container, boolean includeSample) {
        try (Stream<Path> files = Files.list(DB_SCRIPTS)) {
            files.map(Path::getFileName)
                    .map(Path::toString)
                    .filter(name -> name.endsWith(".sql"))
                    .filter(name -> includeSample || !name.endsWith("_sample.sql"))
                    .forEach(name -> container.withCopyFileToContainer(
                            MountableFile.forHostPath(DB_SCRIPTS.resolve(name)), "/docker-entrypoint-initdb.d/" + name));
        } catch (IOException e) {
            throw new UncheckedIOException("db/ 폴더를 읽지 못했습니다: " + DB_SCRIPTS.toAbsolutePath(), e);
        }
        return container;
    }
}
