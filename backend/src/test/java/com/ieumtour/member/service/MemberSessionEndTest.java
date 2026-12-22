package com.ieumtour.member.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.ieumtour.member.service.MemberService.LoginMember;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.util.WebUtils;

class MemberSessionEndTest {
    @Test
    @DisplayName("로그인이 세션 잠금을 잡은 동안 이전 요청의 종료가 기다리고 새 인증을 다시 대조한다")
    void compareUnderLoginLock() throws Exception {
        var session = new MockHttpSession();
        var request = new MockHttpServletRequest();
        request.setSession(session);
        String key = HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY;
        var login = new LoginMember(71, Instant.EPOCH, 0);
        var before = UsernamePasswordAuthenticationToken.authenticated(login, null, List.of());
        var after = UsernamePasswordAuthenticationToken.authenticated(login, null, List.of());
        var newer = new SecurityContextImpl(after);
        session.setAttribute(key, new SecurityContextImpl(before));
        Object mutex = new Object();
        session.setAttribute(WebUtils.SESSION_MUTEX_ATTRIBUTE, mutex);
        var end = new FutureTask<Void>(() -> MemberSessions.endIfCurrent(request, before), null);
        synchronized (mutex) {
            var thread = Thread.ofPlatform().start(end);
            Awaitility.await().atMost(5, TimeUnit.SECONDS).until(() -> thread.getState() == Thread.State.BLOCKED);
            session.setAttribute(key, newer);
        }
        end.get(5, TimeUnit.SECONDS);
        assertThat(session.getAttribute(key)).isSameAs(newer);
    }
}
