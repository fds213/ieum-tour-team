package com.ieumtour.common.storage;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import org.springframework.http.MediaType;

/**
 * 올릴 수 있는 그림 형식(docs/api/README.md 3.7). 저장 이름의 확장자와 내려 줄 때의 형식을 정한다.
 *
 * <p>SVG는 넣지 않는다 — 안에 스크립트를 담을 수 있어, 우리 주소에서 열면 고객 브라우저에서 실행될 수 있다.
 */
public enum ImageType {
    JPG("jpg", MediaType.IMAGE_JPEG),
    PNG("png", MediaType.IMAGE_PNG),
    WEBP("webp", MediaType.parseMediaType("image/webp"));

    private final String extension;
    private final MediaType mediaType;

    ImageType(String extension, MediaType mediaType) {
        this.extension = extension;
        this.mediaType = mediaType;
    }

    /** 저장 이름에 붙이는 확장자(점 없이, 소문자). */
    public String extension() {
        return extension;
    }

    /** 내려 줄 때의 {@code Content-Type}. */
    public MediaType mediaType() {
        return mediaType;
    }

    /** 올린 사람이 붙인 파일 이름의 확장자로 형식을 찾는다. 대소문자를 가리지 않고, {@code .jpeg}도 JPEG로 본다. */
    public static Optional<ImageType> fromFilename(String filename) {
        if (filename == null || filename.lastIndexOf('.') < 0) {
            return Optional.empty();
        }
        String extension = filename.substring(filename.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        return fromExtension("jpeg".equals(extension) ? "jpg" : extension);
    }

    /** 저장 이름의 확장자로 형식을 찾는다. 소문자 그대로만 받는다. */
    public static Optional<ImageType> fromExtension(String extension) {
        return Arrays.stream(values()).filter(type -> type.extension.equals(extension)).findFirst();
    }

    /**
     * 파일 앞 바이트로 실제 형식을 가린다. 올린 사람이 붙인 확장자만 믿지 않고 이것과 함께 확인한다(AGENTS.md 「로그인·보안」,
     * {@link FileStorage#save}가 한다). 앞 12바이트면 된다. 어느 것도 아니면 빈 값.
     */
    public static Optional<ImageType> detect(byte[] head) {
        if (startsWith(head, 0, 0xFF, 0xD8, 0xFF)) {
            return Optional.of(JPG);
        }
        if (startsWith(head, 0, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
            return Optional.of(PNG);
        }
        if (startsWith(head, 0, 'R', 'I', 'F', 'F') && startsWith(head, 8, 'W', 'E', 'B', 'P')) {
            return Optional.of(WEBP);
        }
        return Optional.empty();
    }

    /** {@code bytes}의 {@code offset}부터가 {@code expected}와 같은지 본다. */
    private static boolean startsWith(byte[] bytes, int offset, int... expected) {
        if (bytes == null || bytes.length < offset + expected.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if ((bytes[offset + i] & 0xFF) != expected[i]) {
                return false;
            }
        }
        return true;
    }
}
