package com.ieumtour.product;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.function.Executable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** 상품 저장 둘을 겹친다. 로그인한 시험 스레드에서 두 번째 요청을 보내고 실제 잠금 대기를 확인한 뒤 첫 요청을 커밋한다. */
record ProductWriteRace(TransactionTemplate tx, JdbcTemplate jdbc) {

    /** 두 번째 요청이 첫 트랜잭션의 잠금을 기다리지 않으면 실패한다. */
    void run(Runnable first, Executable second) throws Throwable {
        var changed = new CountDownLatch(1);
        try (var pool = Executors.newSingleThreadExecutor()) {
            var result = pool.submit(() -> tx.executeWithoutResult(transaction -> {
                first.run();
                changed.countDown();
                awaitBlockedWriter();
            }));
            assertThat(changed.await(10, TimeUnit.SECONDS)).isTrue();
            try {
                second.execute();
            } finally {
                result.get(10, TimeUnit.SECONDS);
            }
        }
    }

    /** 이 연결이 막고 있는 다른 연결이 있는지 PostgreSQL에서 직접 확인한다. */
    private void awaitBlockedWriter() {
        for (int i = 0; i < 200; i++) {
            if (Boolean.TRUE.equals(jdbc.queryForObject("""
                    select exists(select 1 from pg_stat_get_backend_idset() as b(id)
                        where pg_backend_pid() = any(pg_blocking_pids(pg_stat_get_backend_pid(b.id))))
                    """, Boolean.class))) {
                return;
            }
            try {
                Thread.sleep(25);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
        }
        throw new AssertionError("먼저 바꾼 상품의 잠금을 기다리는 요청이 없습니다.");
    }
}
