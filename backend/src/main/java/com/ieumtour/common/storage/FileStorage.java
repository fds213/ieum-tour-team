package com.ieumtour.common.storage;

import java.io.InputStream;
import java.util.Optional;
import org.springframework.core.io.Resource;

/**
 * 올린 그림을 저장·읽기·지우기 한다(AGENTS.md 「로그인·보안」, docs/api/README.md 3.7). 지금은 서버 디스크의 폴더 하나에
 * 두고({@link LocalFileStorage}), 배포 방식이 정해지면 오브젝트 스토리지 구현으로 바꾼다 — 영역 코드는 이 인터페이스만 쓴다.
 *
 * <p>사용(상품 이미지 A-13 예):
 * <pre>
 * String name = fileStorage.save(file.getInputStream(), file.getOriginalFilename());  // 형식 확인·UUID 이름은 저장소가 한다
 * image.setFileUrl(fileStorage.url(name));                                            // DB에는 주소(/files/{이름})를 둔다
 * </pre>
 */
public interface FileStorage {

    /**
     * 올린 사람이 붙인 이름의 확장자와 내용의 앞 바이트가 같은 그림 형식(JPEG·PNG·WebP)인지 확인하고, 새 이름
     * ({@code UUID.확장자})으로 저장한 뒤 그 이름을 돌려준다. 형식이 아니거나 둘이 다르면 {@code 400 INVALID_IMAGE}.
     */
    String save(InputStream content, String originalFilename);

    /** 저장 이름의 파일을 읽는다. 없거나 저장 이름의 꼴이 아니면 빈 값. */
    Optional<Resource> read(String name);

    /** 저장 이름의 파일을 지운다. 없거나 저장 이름의 꼴이 아니면 아무것도 하지 않는다. */
    void delete(String name);

    /** 고객 화면이 그림을 부를 주소. */
    String url(String name);
}
