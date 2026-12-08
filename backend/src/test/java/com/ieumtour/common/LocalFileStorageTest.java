package com.ieumtour.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.ieumtour.common.storage.ImageType;
import com.ieumtour.common.storage.LocalFileStorage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class LocalFileStorageTest {

    @TempDir
    Path dir;

    @Test
    @DisplayName("저장하면 UUID.확장자 이름으로 폴더에 쓰고, 그 이름으로 읽고 지운다")
    void saveReadDelete() throws IOException {
        LocalFileStorage storage = new LocalFileStorage(dir.resolve("uploads").toString());
        byte[] bytes = {1, 2, 3};

        String name = storage.save(new ByteArrayInputStream(bytes), ImageType.PNG);

        assertThat(name).matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.png");
        assertThat(Files.readAllBytes(dir.resolve("uploads").resolve(name))).isEqualTo(bytes);
        assertThat(storage.read(name)).get().satisfies(resource -> {
            try (InputStream in = resource.getInputStream()) {
                assertThat(in.readAllBytes()).isEqualTo(bytes);
            }
        });
        assertThat(storage.url(name)).isEqualTo("/files/" + name);

        storage.delete(name);

        assertThat(dir.resolve("uploads").resolve(name)).doesNotExist();
        assertThat(storage.read(name)).isEmpty();
    }

    @Test
    @DisplayName("두 번 저장하면 이름이 다르다")
    void newNameEachTime() {
        LocalFileStorage storage = new LocalFileStorage(dir.toString());

        String first = storage.save(new ByteArrayInputStream(new byte[] {1}), ImageType.JPG);
        String second = storage.save(new ByteArrayInputStream(new byte[] {1}), ImageType.JPG);

        assertThat(first).isNotEqualTo(second).endsWith(".jpg");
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
    @DisplayName("폴더를 비워 두면 서버를 켠 폴더 아래 uploads 를 쓴다")
    void blankDirUsesUploads() {
        LocalFileStorage storage = new LocalFileStorage("");

        assertThat(storage).extracting("root").isEqualTo(Path.of("uploads").toAbsolutePath().normalize());
    }

    @Test
    @DisplayName("그림 앞 바이트로 JPEG·PNG·WebP를 가리고, SVG·짧은 파일은 가리지 않는다")
    void detectImageType() {
        assertThat(ImageType.detect(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0})).contains(ImageType.JPG);
        assertThat(ImageType.detect(new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A})).contains(ImageType.PNG);
        assertThat(ImageType.detect(new byte[] {'R', 'I', 'F', 'F', 1, 2, 3, 4, 'W', 'E', 'B', 'P'})).contains(ImageType.WEBP);
        assertThat(ImageType.detect(new byte[] {'R', 'I', 'F', 'F', 1, 2, 3, 4, 'W', 'A', 'V', 'E'})).isEmpty();
        assertThat(ImageType.detect("<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes())).isEmpty();
        assertThat(ImageType.detect(new byte[] {(byte) 0xFF, (byte) 0xD8})).isEmpty();
        assertThat(ImageType.detect(null)).isEmpty();
    }
}
