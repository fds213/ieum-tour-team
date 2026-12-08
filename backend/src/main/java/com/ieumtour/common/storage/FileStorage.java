package com.ieumtour.common.storage;

import java.io.InputStream;
import java.util.Optional;
import org.springframework.core.io.Resource;

/**
 * 올린 그림을 저장·읽기·지우기 한다(AGENTS.md 「로그인·보안」, docs/architecture.md 7장). 지금은 서버 디스크의 폴더 하나에
 * 두고({@link LocalFileStorage}), 배포 방식이 정해지면 오브젝트 스토리지 구현으로 바꾼다 — 영역 코드는 이 인터페이스만 쓴다.
 *
 * <p>사용(상품 이미지 A-13 예):
 * <pre>
 * ImageType type = ImageType.detect(앞 12바이트).orElseThrow(...);   // 실제 형식 확인은 부르는 쪽이 한다
 * String name = fileStorage.save(file.getInputStream(), type);      // 이름은 저장소가 UUID로 새로 만든다
 * image.setFileUrl(fileStorage.url(name));                          // DB에는 주소(/files/{이름})를 둔다
 * </pre>
 */
public interface FileStorage {

    /** 내용을 새 이름({@code UUID.확장자})으로 저장하고 그 이름을 돌려준다. */
    String save(InputStream content, ImageType type);

    /** 저장 이름의 파일을 읽는다. 없거나 저장 이름의 꼴이 아니면 빈 값. */
    Optional<Resource> read(String name);

    /** 저장 이름의 파일을 지운다. 없거나 저장 이름의 꼴이 아니면 아무것도 하지 않는다. */
    void delete(String name);

    /** 고객 화면이 그림을 부를 주소. */
    String url(String name);
}
