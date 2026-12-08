package com.ieumtour.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.ieumtour.common.storage.FileStorage;
import com.ieumtour.support.TestcontainersConfig;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 올린 그림 주소({@code GET /files/{이름}})와 올리기 크기 상한(413)을 내장 서버를 실제로 띄워 HTTP로 본다 — MockMvc는
 * 파일 크기 상한을 거치지 않는다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfig.class)
class FileApiTest {

    @TempDir
    static Path dir;

    final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    int port;

    @Autowired
    FileStorage fileStorage;

    @Autowired
    JsonMapper jsonMapper;

    /** 시험이 쓰는 그림 폴더를 임시 폴더로 바꾼다. */
    @DynamicPropertySource
    static void storageDir(DynamicPropertyRegistry registry) {
        registry.add("ieum.file-storage.dir", () -> dir.toString());
    }

    @Test
    @DisplayName("저장한 그림은 로그인 없이 형식·캐시 머리글과 함께 받는다")
    void readSavedImage() throws Exception {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D, 1, 2, 3};
        String name = fileStorage.save(new ByteArrayInputStream(png), "바다.png");

        HttpResponse<byte[]> response = http.send(
                HttpRequest.newBuilder(uri(fileStorage.url(name))).GET().build(), HttpResponse.BodyHandlers.ofByteArray());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo(png);
        assertThat(response.headers().firstValue("Content-Type")).contains("image/png");
        assertThat(response.headers().firstValue("X-Content-Type-Options")).contains("nosniff");
        assertThat(response.headers().firstValue("Content-Disposition")).contains("inline");
        assertThat(response.headers().firstValue("Cache-Control")).hasValueSatisfying(value ->
                assertThat(value).contains("max-age=31536000", "public", "immutable"));
        // 누구나 같이 담아 두는 응답이라 사람마다 다른 쿠키(XSRF-TOKEN 등)를 붙이지 않는다
        assertThat(response.headers().allValues("Set-Cookie")).isEmpty();
    }

    @Test
    @DisplayName("HEAD 로 물어도 쿠키를 붙이지 않는다")
    void headWithoutCookie() throws Exception {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D, 1, 2, 3};
        String name = fileStorage.save(new ByteArrayInputStream(png), "바다.png");

        HttpResponse<Void> response = http.send(
                HttpRequest.newBuilder(uri(fileStorage.url(name))).method("HEAD", HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.discarding());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().allValues("Set-Cookie")).isEmpty();
    }

    @Test
    @DisplayName("없는 그림·저장 이름이 아닌 주소·허용하지 않은 형식은 404 NOT_FOUND")
    void notFound() throws Exception {
        Files.writeString(dir.resolve("0b9f1c2e-0000-4000-8000-000000000000.svg"), "<svg/>");
        Files.writeString(dir.resolve("notes.png"), "x");

        for (String target : new String[] {
                "/files/0b9f1c2e-0000-4000-8000-000000000001.png",
                "/files/0b9f1c2e-0000-4000-8000-000000000000.svg",
                "/files/notes.png",
                "/files/noextension",
                "/files/0B9F1C2E-0000-4000-8000-000000000000.PNG"}) {
            HttpResponse<String> response = http.send(
                    HttpRequest.newBuilder(uri(target)).GET().build(), HttpResponse.BodyHandlers.ofString());

            assertThat(response.statusCode()).as(target).isEqualTo(404);
            JsonNode body = jsonMapper.readTree(response.body());
            assertThat(body.path("error").path("code").asString()).as(target).isEqualTo("NOT_FOUND");
        }
    }

    @Test
    @DisplayName("주소로 폴더 밖 파일을 부르면 받지 못한다")
    void pathTraversal() throws Exception {
        Files.writeString(dir.getParent().resolve("ieum-secret.txt"), "비밀");
        for (String target : new String[] {"/files/..%2Fieum-secret.txt", "/files/%2e%2e/ieum-secret.txt", "/files/../ieum-secret.txt"}) {
            HttpResponse<String> response = http.send(
                    HttpRequest.newBuilder(uri(target)).GET().build(), HttpResponse.BodyHandlers.ofString());

            assertThat(response.statusCode()).as(target).isNotEqualTo(200);
            assertThat(response.body()).as(target).doesNotContain("비밀");
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {11, 15, 60})
    @DisplayName("10MB를 넘는 파일·50MB를 넘는 요청을 올리면 연결이 끊기지 않고 413 FILE_TOO_LARGE")
    void tooLarge(int megabytes) throws Exception {
        String csrf = csrfToken();
        String boundary = "----ieum-boundary";
        byte[] head = ("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"big.png\"\r\n"
                + "Content-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] tail = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] body = new byte[head.length + megabytes * 1024 * 1024 + tail.length];
        System.arraycopy(head, 0, body, 0, head.length);
        System.arraycopy(tail, 0, body, body.length - tail.length, tail.length);

        // 올리기 주소는 영역이 만든다. 여는 파일은 주소를 고르기 전에 나뉘므로 아무 주소로 보내도 크기 상한에 먼저 걸린다.
        HttpResponse<String> response = http.send(
                HttpRequest.newBuilder(uri("/files/upload-size-check"))
                        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                        .header("Cookie", "XSRF-TOKEN=" + csrf)
                        .header("X-XSRF-TOKEN", csrf)
                        .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                        .build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(413);
        JsonNode json = jsonMapper.readTree(response.body());
        assertThat(json.path("error").path("code").asString()).isEqualTo("FILE_TOO_LARGE");
    }

    /** 첫 GET에서 받은 XSRF-TOKEN 쿠키 값. */
    private String csrfToken() throws IOException, InterruptedException {
        HttpResponse<String> response = http.send(
                HttpRequest.newBuilder(uri("/api/ping")).GET().build(), HttpResponse.BodyHandlers.ofString());
        Pattern cookie = Pattern.compile("XSRF-TOKEN=([^;]+)");
        return response.headers().allValues("Set-Cookie").stream()
                .map(cookie::matcher)
                .filter(Matcher::find)
                .map(matcher -> matcher.group(1))
                .findFirst()
                .orElseThrow();
    }

    /** 이 시험 서버의 주소. */
    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
