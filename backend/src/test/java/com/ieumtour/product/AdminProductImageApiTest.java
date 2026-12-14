package com.ieumtour.product;

import static com.ieumtour.support.AdminLogin.csrfCookie;
import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.product.service.AdminProductImageService;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@Sql({"/member/fixtures.sql", "/product/itinerary-fixtures.sql"})
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
@WithLoginAdmin
class AdminProductImageApiTest {
    private static final String URL = "/api/admin/products/201/images";
    // 가로세로 한 점짜리 PNG. MockMultipartFile은 읽을 때마다 새 스트림을 준다.
    private final MockMultipartFile png = new MockMultipartFile("file", "test.png", "image/png",
            java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4XmNgYGAAAAAEAAEP0q3kAAAAAElFTkSuQmCC"));
    @TempDir static Path dir;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired AdminProductImageService service;
    @Autowired TransactionTemplate tx;

    /** 실제 파일 저장소를 시험 전용 폴더에 연결한다. */
    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        registry.add("ieum.file-storage.dir", dir::toString);
    }

    /** 파일을 관리자 API로 보낸다. */
    private ResultActions upload(MockMultipartFile... files) throws Exception {
        var cookie = csrfCookie(mvc);
        var request = multipart(URL).cookie(cookie).header("X-XSRF-TOKEN", cookie.getValue());
        for (var file : files) request.file(file);
        return mvc.perform(request);
    }

    /** 사진 배치를 통째로 보낸다. */
    private ResultActions save(String base, String images) throws Exception {
        String json = "{\"base\":" + base + ",\"images\":" + images + "}";
        return mvc.perform(withCsrf(mvc, put(URL).contentType("application/json").content(json)));
    }

    @Test
    @DisplayName("첫 장은 대표다. 대표를 지워도 다른 사진은 그대로이고, 커밋 뒤에만 파일이 사라진다")
    void deleteAfterCommit() throws Exception {
        upload(png).andExpect(status().isOk()).andExpect(jsonPath("$.data[0].imageType").value("THUMBNAIL"));
        var cover = service.list(201).getFirst();
        assertThat(cover.fileUrl()).matches("/files/[a-f0-9-]{36}\\.png");
        Path file = dir.resolve(cover.fileUrl().substring(7));
        assertThat(file).hasBinaryContent(png.getBytes());
        assertThat(db.queryForObject("select updated_by from travel_product where id=201", Long.class)).isEqualTo(9001);
        upload(png).andExpect(status().isOk());
        mvc.perform(withCsrf(mvc, delete("/api/admin/products/202/images/{id}", cover.id())))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("PRODUCT_IMAGE_NOT_FOUND"));
        tx.executeWithoutResult(status -> {
            assertThat(service.delete(201, cover.id(), 9001)).hasSize(1);
            assertThat(file).exists();
            status.setRollbackOnly();
        });
        assertThat(file).exists();
        mvc.perform(withCsrf(mvc, delete(URL + "/{id}", cover.id()))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].imageType", contains("GALLERY")));
        assertThat(file).doesNotExist();
    }

    @Test
    @DisplayName("사진 번호가 겹쳐 INSERT가 실패하면 먼저 올린 파일도 지운다")
    void failedInsert() throws Exception {
        db.update("insert into product_image(id,product_id,image_type,file_url) values (1,201,'GALLERY','/sample')");
        String[] before = dir.toFile().list();
        assertThatThrownBy(() -> service.upload(201, List.of(png), 9001))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(dir.toFile().list()).containsExactlyInAnyOrder(before);
    }

    @Test
    @DisplayName("SVG와 확장자를 바꾼 PNG는 400, 10MB 초과는 413, 한 요청에 두 장은 400")
    void invalidFiles() throws Exception {
        for (var file : List.of(new MockMultipartFile("file", "a.svg", "image/svg+xml", "<svg/>".getBytes()),
                new MockMultipartFile("file", "a.jpg", "image/jpeg", png.getBytes()))) {
            upload(file).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_IMAGE"));
        }
        upload(new MockMultipartFile("file", "a.png", "image/png", new byte[10 * 1024 * 1024 + 1]))
                .andExpect(status().is(413)).andExpect(jsonPath("$.error.code").value("FILE_TOO_LARGE"));
        upload(png, png).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("두 스레드가 동시에 올린 상세 사진의 순서가 겹치지 않는다")
    void concurrentUploads() throws Exception {
        upload(png).andExpect(status().isOk());
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Integer> add = () -> {
                start.await(5, TimeUnit.SECONDS);
                return service.upload(201, List.of(png), 9001).size();
            };
            var a = pool.submit(add);
            var b = pool.submit(add);
            assertThat(List.of(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS))).containsExactlyInAnyOrder(2, 3);
        }
        mvc.perform(get(URL)).andExpect(jsonPath("$.data[*].displayOrder", contains(1, 1, 2)));
    }

    @Test
    @DisplayName("잘못된 목록과 오래된 편집본을 거절하고 최신 목록의 순서와 대체 글을 저장한다")
    void arrange() throws Exception {
        db.update("insert into product_image(id,product_id,image_type,file_url) values "
                + "(1,201,'THUMBNAIL','/a'),(2,201,'GALLERY','/b'),(3,202,'GALLERY','/c')");
        String cover = "{\"id\":1,\"imageType\":\"THUMBNAIL\",\"altText\":%s}";
        String detail = "{\"id\":2,\"imageType\":\"GALLERY\",\"altText\":%s}";
        String first = cover.formatted("\"  \""), second = detail.formatted("\" 제주 \"");
        String base = "[" + cover.formatted("null") + "," + detail.formatted("null") + "]";
        for (String other : List.of(second.replace("GALLERY", "THUMBNAIL"), first, second.replace("2", "3"))) {
            save(base, "[" + first + "," + other + "]").andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.fieldErrors[0].field").value("images"));
        }
        save("null", base).andExpect(status().isBadRequest());
        save(base, "[]").andExpect(status().isBadRequest());
        save(base, "[" + first + ",{\"id\":2,\"imageType\":\"GALLERY\"}]").andExpect(status().isBadRequest());
        save(base, "[" + first + "," + second.replace("제주", "가".repeat(201)) + "]").andExpect(status().isBadRequest());
        save(base, "[" + first + "," + second.replace("제주", "가".repeat(200)) + "]").andExpect(status().isOk());
        String reordered = "[" + second + "," + first.replace("THUMBNAIL", "GALLERY") + "]";
        save(base, reordered).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_IMAGES_CHANGED"));
        String updated = "[" + cover.formatted("null") + "," + detail.formatted("\"" + "가".repeat(200) + "\"") + "]";
        save(updated, reordered).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id", contains(2, 1))).andExpect(jsonPath("$.data[0].altText").value("제주"))
                .andExpect(jsonPath("$.data[1].altText").doesNotExist());
    }

    @Test
    @DisplayName("보관 상품은 조회만 가능하다")
    void archived() throws Exception {
        db.update("update travel_product set status='ARCHIVED' where id=201");
        mvc.perform(get(URL)).andExpect(status().isOk());
        upload(png).andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("PRODUCT_INVALID_STATUS"));
        save("[]", "[]").andExpect(status().isConflict());
        mvc.perform(withCsrf(mvc, delete(URL + "/1"))).andExpect(status().isConflict());
    }

    @Test
    @DisplayName("로그인한 관리자도 CSRF 토큰이 없으면 사진 올리기·배치 저장·지우기가 모두 403이다")
    void csrfRequired() throws Exception {
        mvc.perform(multipart(URL).file(png)).andExpect(status().isForbidden());
        mvc.perform(put(URL).contentType("application/json").content("{\"base\":[],\"images\":[]}")).andExpect(status().isForbidden());
        mvc.perform(delete(URL + "/1")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "MEMBER")
    @DisplayName("관리자 권한이 없으면 네 요청 모두 403이다")
    void forbidden() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isForbidden());
        upload(png).andExpect(status().isForbidden());
        save("[]", "[]").andExpect(status().isForbidden());
        mvc.perform(withCsrf(mvc, delete(URL + "/1"))).andExpect(status().isForbidden());
    }
}
