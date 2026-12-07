package com.ieumtour.member.service;

import com.ieumtour.common.security.LoginAdmin;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.util.WebUtils;

/**
 * 관리자 세션에 담긴 로그인 정보({@link LoginAdmin})를 읽고·바꾸고·끝낸다 — 세션 확인 필터({@link AdminSessionFilter})와 비밀번호
 * 바꾸기가 같이 쓴다(이슈 #47 2).
 *
 * <p>Legacy와 다른 점: Spring Security 6부터는 요청 중에 로그인 정보를 바꿔도 세션에 저절로 저장되지 않는다. 바꾼 뒤 직접 저장한다.
 */
public final class AdminSessions {

    /** 세션에 로그인 정보를 저장하는 곳. 세션이 이미 끝났으면 새 세션을 만들지 않는다 — 끝난 세션은 다시 로그인하는 쪽으로 둔다. */
    private static final HttpSessionSecurityContextRepository SESSION_REPOSITORY = sessionRepository();

    private AdminSessions() {}

    /** 세션 저장소를 만든다. */
    private static HttpSessionSecurityContextRepository sessionRepository() {
        HttpSessionSecurityContextRepository repository = new HttpSessionSecurityContextRepository();
        repository.setAllowSessionCreation(false);
        return repository;
    }

    /**
     * 세션에 지금 저장된 관리자 로그인 정보. 이 요청이 시작할 때 읽은 것보다 새것일 수 있다 — 같은 세션의 비밀번호 바꾸기가 그 사이 새
     * 판 번호를 저장했을 때. 세션이 없거나 끝났거나 관리자 로그인 정보가 아니면 빈 값.
     */
    public static Optional<LoginAdmin> storedLoginAdmin(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return Optional.empty();
        }
        Object stored;
        try {
            stored = session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        } catch (IllegalStateException alreadyInvalidated) {
            return Optional.empty();
        }
        if (stored instanceof SecurityContext context
                && context.getAuthentication() != null
                && context.getAuthentication().getPrincipal() instanceof LoginAdmin loginAdmin) {
            return Optional.of(loginAdmin);
        }
        return Optional.empty();
    }

    /**
     * 세션에 저장된 로그인 정보가 이 요청이 들고 있는 것보다 새것이면(같은 관리자 · 다른 판 번호) 그것. 같은 세션의 비밀번호 바꾸기가
     * 이 요청보다 먼저 끝나 새 판 번호를 저장한 때다(이슈 #47 2). 그 정보가 아직 쓸 수 있는지는 부르는 쪽이 DB와 견줘 본다.
     */
    public static Optional<LoginAdmin> newerStoredLoginAdmin(HttpServletRequest request, LoginAdmin current) {
        return storedLoginAdmin(request)
                .filter(stored -> stored.getId().equals(current.getId())
                        && stored.getSessionVersion() != current.getSessionVersion());
    }

    /** 이 요청이 남은 처리(컨트롤러 등)에서 이 로그인 정보를 쓰게 한다. 세션에는 저장하지 않는다. */
    public static void useForThisRequest(LoginAdmin loginAdmin) {
        SecurityContextHolderStrategy holder = SecurityContextHolder.getContextHolderStrategy();
        holder.setContext(newContext(holder, loginAdmin.toAuthentication()));
    }

    /**
     * 이 요청과 그 세션의 로그인 정보를 바꾸고 세션 번호(JSESSIONID)를 새로 바꾼다 — 비밀번호를 바꾼 세션에 새 판 번호를 담는다
     * (member.md 1.5, 이슈 #82). 번호를 바꾸면 세션에 담긴 값은 그대로이고 응답이 새 번호의 쿠키를 준다. 옛 번호를 훔쳐 쓰던 사람은
     * 이 세션을 더 찾지 못한다. 로그인할 때 Spring Security가 세션 번호를 바꾸는 것과 같은 서블릿 기능({@code changeSessionId})이다.
     * 같은 세션의 다른 요청이 그 사이 세션을 끝냈으면 저장하지도 번호를 바꾸지도 않는다(새 세션을 만들지 않는다). 그때 화면은 다음
     * 요청의 401로 다시 로그인한다.
     *
     * <p>한 세션의 저장·번호 바꾸기는 한 요청씩 한다. 같은 세션에서 비밀번호 바꾸기 둘이 거의 같은 때 성공하면 번호 바꾸기가 겹칠 수
     * 있는데, 내장 Tomcat은 옛 번호를 지우고 새 번호를 넣는 일을 따로 해서 겹치면 앞서 준 번호도 이 세션을 계속 가리킬 수 있다.
     */
    public static void replace(HttpServletRequest request, HttpServletResponse response, LoginAdmin loginAdmin) {
        SecurityContextHolderStrategy holder = SecurityContextHolder.getContextHolderStrategy();
        SecurityContext context = newContext(holder, loginAdmin.toAuthentication());
        holder.setContext(context);
        HttpSession session = request.getSession(false);
        if (session == null) {
            return; // 이미 끝났다. 위와 같이 다시 로그인하는 쪽이다.
        }
        try {
            synchronized (WebUtils.getSessionMutex(session)) {
                SESSION_REPOSITORY.saveContext(context, request, response);
                // 끝난 세션이면 저장소가 아무것도 하지 않고 넘어가므로, 바꿀 세션이 남아 있는지 보고 번호를 바꾼다.
                if (request.getSession(false) != null) {
                    request.changeSessionId();
                }
            }
        } catch (IllegalStateException alreadyInvalidated) {
            // 저장하거나 번호를 바꾸는 순간 같은 세션의 다른 요청이 세션을 끝냈다. 위와 같이 다시 로그인하는 쪽이다.
        }
    }

    /** 세션만 끝낸다. 로그아웃 처리기를 부르지 않는다 — 그러면 XSRF-TOKEN 쿠키까지 지운다(쿠키는 세션과 따로다). */
    public static void end(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            try {
                session.invalidate();
            } catch (IllegalStateException alreadyInvalidated) {
                // 같은 세션의 다른 요청이 먼저 끝냈다(화면이 API 여럿을 한꺼번에 부를 때). 이미 끝난 것이니 그대로다.
            }
        }
        SecurityContextHolder.getContextHolderStrategy().clearContext();
    }

    /** 이 인증으로 새 로그인 정보 묶음을 만든다. 세션에 담긴 묶음을 고쳐 쓰지 않는다 — 같은 세션의 다른 요청이 같은 묶음을 들고 있다. */
    private static SecurityContext newContext(SecurityContextHolderStrategy holder, Authentication authentication) {
        SecurityContext context = holder.createEmptyContext();
        context.setAuthentication(authentication);
        return context;
    }
}
