package com.ieumtour.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.storage.ImageType;
import com.ieumtour.common.storage.LocalFileStorage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class LocalFileStorageTest {

    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D, 1, 2, 3};

    static final byte[] JPG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10, 'J', 'F', 'I', 'F', 0, 1, 9};

    static final byte[] WEBP = {'R', 'I', 'F', 'F', 1, 2, 3, 4, 'W', 'E', 'B', 'P', 'V', 'P', '8'};

    @TempDir
    Path dir;

    @Test
    @DisplayName("저장하면 UUID.확장자 이름으로 내용 그대로 쓰고, 그 이름으로 읽고 지운다")
    void saveReadDelete() throws IOException {
        LocalFileStorage storage = new LocalFileStorage(dir.resolve("uploads").toString());

        String name = storage.save(new ByteArrayInputStream(PNG), "바다.png");

        assertThat(name).matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.png");
        assertThat(Files.readAllBytes(dir.resolve("uploads").resolve(name))).isEqualTo(PNG);
        assertThat(storage.read(name)).get().satisfies(resource -> {
            try (InputStream in = resource.getInputStream()) {
                assertThat(in.readAllBytes()).isEqualTo(PNG);
            }
        });
        assertThat(storage.url(name)).isEqualTo("/files/" + name);

        storage.delete(name);

        assertThat(dir.resolve("uploads").resolve(name)).doesNotExist();
        assertThat(storage.read(name)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"사진.jpg, jpg", "사진.JPEG, jpg", "사진.Png, png", "사진.webp, webp"})
    @DisplayName("확장자는 대소문자를 가리지 않고 .jpeg도 받으며, 저장 이름은 내용의 형식을 따른다")
    void acceptsMatchingExtension(String filename, String savedExtension) {
        LocalFileStorage storage = new LocalFileStorage(dir.toString());
        byte[] content = switch (savedExtension) {
            case "jpg" -> JPG;
            case "png" -> PNG;
            default -> WEBP;
        };

        assertThat(storage.save(new ByteArrayInputStream(content), filename)).endsWith("." + savedExtension);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "png, 그림.jpg",
            "png, 그림.svg",
            "png, 그림",
            "png, null",
            "svg, 그림.png",
            "html, 그림.png",
            "short, 그림.jpg"
    })
    @DisplayName("확장자와 내용이 다르거나 받지 않는 형식이면 400 INVALID_IMAGE이고, 아무것도 쓰지 않고 스트림은 닫는다")
    void rejectsMismatchedImage(String content, String filename) throws IOException {
        LocalFileStorage storage = new LocalFileStorage(dir.toString());
        byte[] bytes = switch (content) {
            case "png" -> PNG;
            case "svg" -> "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>".getBytes();
            case "html" -> "<html><script>alert(1)</script></html>".getBytes();
            default -> new byte[] {(byte) 0xFF, (byte) 0xD8};
        };

        boolean[] closed = {false};
        InputStream in = new ByteArrayInputStream(bytes) {
            @Override
            public void close() {
                closed[0] = true;
            }
        };

        assertThatThrownBy(() -> storage.save(in, filename))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(CommonErrorCode.INVALID_IMAGE);
        assertThat(closed[0]).as("거절해도 받은 스트림을 닫는다").isTrue();
        try (var files = Files.list(dir)) {
            assertThat(files).isEmpty();
        }
    }

    @Test
    @DisplayName("쓰다가 읽기에 실패하면 반쯤 쓴 파일을 지운다")
    void cleansUpOnFailure() throws IOException {
        LocalFileStorage storage = new LocalFileStorage(dir.toString());
        InputStream broken = new SequenceInputStream(new ByteArrayInputStream(PNG), new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("끊김");
            }
        });

        assertThatThrownBy(() -> storage.save(broken, "그림.png")).isInstanceOf(UncheckedIOException.class);
        try (var files = Files.list(dir)) {
            assertThat(files).isEmpty();
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {
            "../secret.png",
            "..%2Fsecret.png",
            "secret.png",
            "0B9F1C2E-0000-4000-8000-000000000000.png",
            "0b9f1c2e-0000-4000-8000-000000000000.PNG",
            "0b9f1c2e-0000-4000-8000-000000000000.svg",
            "0b9f1c2e-0000-4000-8000-000000000000.html",
            "0b9f1c2e-0000-4000-8000-000000000000.png/../../secret.png"
    })
    @DisplayName("저장 이름의 꼴이 아니면 폴더에 파일이 있어도 읽지도 지우지도 않는다")
    void rejectsOtherNames(String name) throws IOException {
        Path root = Files.createDirectories(dir.resolve("uploads"));
        Path outside = Files.writeString(dir.resolve("secret.png"), "밖의 파일");
        Files.writeString(root.resolve("secret.png"), "안의 파일");
        Files.writeString(root.resolve("0b9f1c2e-0000-4000-8000-000000000000.svg"), "<svg/>");
        LocalFileStorage storage = new LocalFileStorage(root.toString());

        assertThat(storage.read(name)).isEmpty();
        storage.delete(name);

        assertThat(outside).exists();
        assertThat(root.resolve("secret.png")).exists();
        assertThat(root.resolve("0b9f1c2e-0000-4000-8000-000000000000.svg")).exists();
    }

    @Test
    @DisplayName("저장 이름의 꼴이어도 폴더 밖을 가리키는 심볼릭 링크는 읽지 않는다")
    void doesNotFollowSymlink() throws IOException {
        Path root = Files.createDirectories(dir.resolve("uploads"));
        Path outside = Files.writeString(dir.resolve("secret.txt"), "밖의 파일");
        Path link = root.resolve("0b9f1c2e-0000-4000-8000-000000000000.png");
        try {
            Files.createSymbolicLink(link, outside);
        } catch (IOException | UnsupportedOperationException e) {
            // Windows는 권한이 없으면 심볼릭 링크를 만들지 못한다 — 그때는 이 시험을 건너뛴다
            assumeTrue(false, "심볼릭 링크를 만들 수 없는 환경");
        }

        assertThat(new LocalFileStorage(root.toString()).read(link.getFileName().toString())).isEmpty();
    }

    @Test
    @DisplayName("폴더를 비워 두면 사용자 폴더 아래 ieum-tour/uploads 를 쓴다")
    void blankDirUsesHome() {
        LocalFileStorage storage = new LocalFileStorage("");

        assertThat(storage).extracting("root")
                .isEqualTo(Path.of(System.getProperty("user.home"), "ieum-tour", "uploads").toAbsolutePath().normalize());
    }

    @Test
    @DisplayName("그림 앞 바이트로 JPEG·PNG·WebP를 가리고, SVG·짧은 파일은 가리지 않는다")
    void detectImageType() {
        assertThat(ImageType.detect(JPG)).contains(ImageType.JPG);
        assertThat(ImageType.detect(PNG)).contains(ImageType.PNG);
        assertThat(ImageType.detect(WEBP)).contains(ImageType.WEBP);
        assertThat(ImageType.detect(new byte[] {'R', 'I', 'F', 'F', 1, 2, 3, 4, 'W', 'A', 'V', 'E'})).isEmpty();
        assertThat(ImageType.detect("<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes())).isEmpty();
        assertThat(ImageType.detect(new byte[] {(byte) 0xFF, (byte) 0xD8})).isEmpty();
        assertThat(ImageType.detect(null)).isEmpty();
    }
}
