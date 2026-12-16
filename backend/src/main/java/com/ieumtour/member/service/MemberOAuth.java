package com.ieumtour.member.service;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.converter.FormHttpMessageConverter;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.endpoint.RestClientAuthorizationCodeTokenResponseClient;
import org.springframework.security.oauth2.client.http.OAuth2ErrorResponseErrorHandler;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatusCode;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.security.oauth2.client.registration.*;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.util.StringUtils;
import org.springframework.util.LinkedMultiValueMap;

@Configuration(proxyBeanMethods = false)
public class MemberOAuth implements OAuth2AuthorizedClientRepository {

    /** 로그인 중 제공자가 늦어도 세션을 무기한 기다리게 두지 않는다. */
    private SimpleClientHttpRequestFactory requests() {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(5000);
        return factory;
    }

    /** 네이버의 토큰 발급 요청에도 검증한 로그인 요청의 state를 보낸다. */
    public RestClientAuthorizationCodeTokenResponseClient tokenClient() {
        var client = new RestClientAuthorizationCodeTokenResponseClient();
        client.setRestClient(RestClient.builder().requestFactory(requests())
                .configureMessageConverters(converters -> {
                    converters.addCustomConverter(new FormHttpMessageConverter());
                    converters.addCustomConverter(new OAuth2AccessTokenResponseHttpMessageConverter());
                })
                .defaultStatusHandler(HttpStatusCode::isError, (req, res) ->
                        new OAuth2ErrorResponseErrorHandler().handleError(req.getURI(), req.getMethod(), res)).build());
        client.addParametersConverter(grant -> {
            var params = new LinkedMultiValueMap<String, String>();
            if ("naver".equals(grant.getClientRegistration().getRegistrationId())) {
                params.set("state", grant.getAuthorizationExchange().getAuthorizationRequest().getState());
            }
            return params;
        });
        return client;
    }

    /** 인증 객체의 이름에 네이버의 response 전체가 남지 않도록 검증한 번호만 넘긴다. */
    public OAuth2UserService<OAuth2UserRequest, OAuth2User> users() {
        var rest = RestClient.builder().requestFactory(requests()).build();
        return request -> {
            var registration = request.getClientRegistration();
            Map<String, Object> body;
            try {
                body = rest.get().uri(registration.getProviderDetails().getUserInfoEndpoint().getUri())
                        .headers(headers -> headers.setBearerAuth(request.getAccessToken().getTokenValue()))
                        .retrieve().body(new ParameterizedTypeReference<>() {});
            } catch (RestClientException invalid) {
                throw new OAuth2AuthenticationException("invalid_user_info_response");
            }
            if (body == null) {
                throw new OAuth2AuthenticationException("invalid_user_info_response");
            }
            Object id = switch (registration.getRegistrationId()) {
                case "kakao" -> body.get("id");
                case "naver" -> "00".equals(body.getOrDefault("resultcode", "00"))
                        && body.get("response") instanceof Map<?, ?> data ? data.get("id") : null;
                default -> null;
            };
            if (id instanceof Long || id instanceof Integer) {
                id = id.toString();
            }
            if (!(id instanceof String value) || value.isBlank()) {
                throw new OAuth2AuthenticationException("invalid_user_info_response");
            }
            return new DefaultOAuth2User(java.util.List.of(), Map.of("id", value), "id");
        };
    }

    /** 구글은 서명·발급자·nonce를 검증하는 OIDC, 나머지는 사용자 번호만 읽는 OAuth2다. */
    @Bean
    public ClientRegistrationRepository registrations(Environment env) {
        return new InMemoryClientRegistrationRepository(
                register(env, "google", CommonOAuth2Provider.GOOGLE.getBuilder("google").scope("openid")),
                register(env, "kakao", provider("kakao", "https://kauth.kakao.com/oauth/",
                        "https://kapi.kakao.com/v2/user/me", "id")),
                register(env, "naver", provider("naver", "https://nid.naver.com/oauth2.0/",
                        "https://openapi.naver.com/v1/nid/me", "id")));
    }

    /** 프로필과 이메일을 추가로 요청하지 않는다. */
    private ClientRegistration.Builder provider(String id, String base, String userInfo, String attribute) {
        return ClientRegistration.withRegistrationId(id)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST)
                .authorizationUri(base + "authorize").tokenUri(base + "token")
                .userInfoUri(userInfo).userNameAttributeName(attribute);
    }

    /** 키가 비어 있어도 다른 기능을 쓸 수 있게 하고, 이 제공자의 로그인 시작은 막는다. */
    private ClientRegistration register(Environment env, String name, ClientRegistration.Builder builder) {
        String id = env.getProperty("ieum.social." + name + ".id");
        String secret = env.getProperty("ieum.social." + name + ".secret");
        boolean ready = StringUtils.hasText(id) && StringUtils.hasText(secret);
        return builder.clientId(ready ? id : "unset").clientSecret(ready ? secret : "unset")
                .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}").build();
    }

    /** 로그인 뒤 제공자 API를 부르지 않으므로 서버와 세션 어디에도 토큰을 남기지 않는다. */
    @Override
    public void saveAuthorizedClient(OAuth2AuthorizedClient client, Authentication principal,
            HttpServletRequest request, HttpServletResponse response) {}

    /** 다시 꺼낼 토큰이 없다. */
    @Override
    public <T extends OAuth2AuthorizedClient> T loadAuthorizedClient(String id, Authentication principal,
            HttpServletRequest request) {
        return null;
    }

    /** 보관하지 않으므로 지울 토큰도 없다. */
    @Override
    public void removeAuthorizedClient(String id, Authentication principal,
            HttpServletRequest request, HttpServletResponse response) {}
}
