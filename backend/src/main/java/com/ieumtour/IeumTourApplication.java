package com.ieumtour;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 이음여행 서버의 시작점.
 *
 * <p>Legacy와 다른 점: Legacy는 war 파일을 만들어 따로 설치한 Tomcat에 올렸다. Boot는 Tomcat을 안에 품고 있어서
 * 이 main 메서드를 실행하면({@code ./gradlew bootRun}) 서버가 켜진다. XML 설정(web.xml, root-context.xml) 대신
 * {@code application.yml}과 {@code @Configuration} 클래스로 설정한다.
 *
 * <p>패키지는 {@code com.ieumtour.<영역>.<계층>}이다(AGENTS.md 「폴더·이름」). 여러 영역이 함께 쓰는 것은
 * {@code com.ieumtour.common}에 둔다.
 */
@SpringBootApplication
public class IeumTourApplication {

    /** 서버를 켠다. */
    public static void main(String[] args) {
        SpringApplication.run(IeumTourApplication.class, args);
    }
}
