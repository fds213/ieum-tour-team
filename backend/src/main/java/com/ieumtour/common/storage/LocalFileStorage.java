package com.ieumtour.common.storage;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 그림을 서버 디스크의 폴더 하나에 저장한다. 폴더는 {@code .env}의 {@code FILE_STORAGE_DIR}(없으면 사용자 폴더 아래
 * {@code ieum-tour/uploads})이고, 없으면 처음 저장할 때 만든다.
 *
 * <p>저장 이름은 언제나 {@code UUID.확장자}다. 읽기·지우기도 이 꼴의 이름만 받아, {@code ../} 같은 이름으로 폴더 밖 파일에
 * 닿지 못하게 한다. 폴더 안의 심볼릭 링크도 따라가지 않는다.
 */
@Component
public class LocalFileStorage implements FileStorage {

    /** 저장 이름의 꼴 — UUID(소문자) + 허용한 확장자 */
    private static final Pattern NAME = Pattern.compile(
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png|webp)");

    /** 형식을 가리는 데 읽는 앞 바이트 수 */
    private static final int HEAD = 12;

    private final Path root;

    /** {@code .env}에 {@code FILE_STORAGE_DIR=}처럼 빈 값을 두어도 서버를 켠 폴더에 쌓이지 않게 기본 폴더를 쓴다. */
    public LocalFileStorage(@Value("${ieum.file-storage.dir:}") String dir) {
        Path path = StringUtils.hasText(dir) ? Path.of(dir) : Path.of(System.getProperty("user.home"), "ieum-tour", "uploads");
        this.root = path.toAbsolutePath().normalize();
    }

    /**
     * 확장자와 앞 바이트로 형식을 확인하고 새 UUID 이름으로 저장한다. 쓰다 실패하면 반쯤 쓴 파일을 지운다. 받은 스트림은
     * 거절할 때도 닫는다(Windows는 열린 임시 파일을 지우지 못한다).
     */
    @Override
    public String save(InputStream content, String originalFilename) {
        try (content) {
            byte[] head = content.readNBytes(HEAD);
            ImageType type = ImageType.detect(head)
                    .filter(detected -> ImageType.fromFilename(originalFilename).filter(detected::equals).isPresent())
                    .orElseThrow(() -> new BusinessException(CommonErrorCode.INVALID_IMAGE));
            String name = UUID.randomUUID() + "." + type.extension();
            Path target = root.resolve(name);
            try {
                Files.createDirectories(root);
                // 같은 이름이 있으면 덮지 않고 실패한다(UUID라 겹칠 일은 없다).
                Files.copy(new SequenceInputStream(new ByteArrayInputStream(head), content), target);
                return name;
            } catch (IOException e) {
                deleteQuietly(target);
                throw e;
            }
        } catch (IOException e) {
            throw new UncheckedIOException("그림을 저장하지 못했습니다.", e);
        }
    }

    /** 저장 이름의 파일을 읽는다. */
    @Override
    public Optional<Resource> read(String name) {
        return pathOf(name).filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)).map(FileSystemResource::new);
    }

    /** 저장 이름의 파일을 지운다. */
    @Override
    public void delete(String name) {
        pathOf(name).ifPresent(path -> {
            try {
                Files.deleteIfExists(path);
            } catch (IOException e) {
                throw new UncheckedIOException("그림을 지우지 못했습니다.", e);
            }
        });
    }

    /** {@code /files/{이름}} — {@code common/controller/FileController}가 내려 준다. */
    @Override
    public String url(String name) {
        return "/files/" + name;
    }

    /** 저장 이름의 꼴이고 정리한 경로가 폴더 바로 안이면 그 경로, 아니면 빈 값(이름 검사에 더해 한 번 더 막는다). */
    private Optional<Path> pathOf(String name) {
        if (name == null || !NAME.matcher(name).matches()) {
            return Optional.empty();
        }
        Path path = root.resolve(name).normalize();
        if (!path.startsWith(root) || !root.equals(path.getParent())) {
            return Optional.empty();
        }
        return Optional.of(path);
    }

    /** 실패 뒤 정리 — 지우다 또 실패해도 원래 오류를 덮지 않는다. */
    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // 원래 오류를 던진다
        }
    }
}
