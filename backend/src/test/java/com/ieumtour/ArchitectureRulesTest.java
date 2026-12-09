package com.ieumtour;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

import com.ieumtour.product.entity.Departure;
import com.ieumtour.product.service.DepartureSeatService;
import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.stereotype.Controller;

/**
 * AGENTS.md 「수정 범위」·「핵심 로직」의 의존 규칙을 서버 코드(시험 코드는 넣지 않음)에서 확인한다.
 * 실패하면 메시지의 because 뒤에 무엇을 어겼고 어떻게 고치는지 적혀 있고, 그 아래 줄마다 어긴 곳이 나온다
 * (부른 곳은 파일:줄이 나온다. 줄이 0이면 필드·매개변수·선언이라 메시지에 나온 클래스·메서드·필드 이름으로 찾는다).
 */
class ArchitectureRulesTest {

    private static final String SPRING_TRANSACTIONAL = "org.springframework.transaction.annotation.Transactional";
    private static final String JAKARTA_TRANSACTIONAL = "jakarta.transaction.Transactional";
    private static final String TRANSACTIONAL_IN_SERVICE = "@Transactional은 Service에 붙입니다. "
            + "Service 밖(Controller·Repository 등)의 @Transactional을 지우고, 그 일을 하는 Service 메서드에 붙여 주세요(AGENTS.md 「핵심 로직」)";

    private static JavaClasses classes;

    @BeforeAll
    static void importClasses() {
        // IDE(STS 등)가 시험 코드를 bin/test에 컴파일해도 서버 코드만 읽게 그 폴더도 건너뛴다.
        classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .withImportOption(location -> !location.contains("/bin/test/"))
                .importPackages("com.ieumtour");
    }

    @Test
    @DisplayName("Controller는 다른 Controller를 쓰지 않는다")
    void controllersDoNotUseOtherControllers() {
        noClasses().that().areMetaAnnotatedWith(Controller.class)
                .should(useOtherControllers())
                .as("Controller는 다른 Controller를 쓰지 않는다")
                .because("Controller끼리 부르지 않습니다. 필요한 기능은 그 영역 Service의 public 메서드를 불러 주세요. "
                        + "메서드가 없으면 그 영역 담당에게 이름·입력·반환값을 정리해 요청합니다(AGENTS.md 「수정 범위」)")
                .check(classes);
    }

    @ParameterizedTest(name = "com.ieumtour.{0} 패키지는 다른 영역(common 포함)의 repository·controller를 쓰지 않는다", quoteTextArguments = false)
    @ValueSource(strings = {"product", "reservation", "member", "content", "common"})
    void areasDoNotUseOtherAreasRepositoryOrController(String area) {
        String[] otherAreasRepositoryAndController = Stream.of("product", "reservation", "member", "content", "common")
                .filter(other -> !other.equals(area))
                .flatMap(other -> Stream.of("com.ieumtour." + other + ".repository..",
                        "com.ieumtour." + other + ".controller.."))
                .toArray(String[]::new);

        noClasses().that().resideInAPackage("com.ieumtour." + area + "..")
                .should().dependOnClassesThat().resideInAnyPackage(otherAreasRepositoryAndController)
                .as("com.ieumtour." + area + " 패키지는 다른 영역(common 포함)의 repository·controller를 쓰지 않는다")
                .because("다른 영역의 repository·controller를 직접 쓰지 않습니다. 다른 영역의 기능이 필요하면 그 영역 Service의 "
                        + "public 메서드를 불러 주세요. 메서드가 없거나, 그 Service가 돌려주는 값의 타입이 그 영역의 "
                        + "repository·controller 패키지에 있으면 그 영역 담당에게 요청합니다(이름·입력·반환값을 정리하고, 반환 타입은 dto 패키지로). "
                        + "다른 영역의 표를 조회에서 읽는 것(엔티티 연관·JOIN)은 됩니다(AGENTS.md 「수정 범위」)")
                .check(classes);
    }

    @ParameterizedTest(name = "Departure.{0}(int)는 DepartureSeatService에서만 쓴다", quoteTextArguments = false)
    @ValueSource(strings = {"occupy", "release"})
    void onlySeatServiceChangesReservedPax(String methodName) {
        JavaMethod seatMethod = classes.get(Departure.class).tryGetMethod(methodName, int.class)
                .orElseThrow(() -> new AssertionError("Departure." + methodName
                        + "(int)를 찾지 못했습니다. 좌석 메서드를 바꿨다면 이 시험의 이름과 매개변수도 맞춰 주세요."));

        assertThat(seatMethod.getAccessesToSelf().stream()
                .filter(access -> !access.getOriginOwner().isEquivalentTo(DepartureSeatService.class))
                .map(JavaAccess::getDescription))
                .as("Departure.%s(int)는 DepartureSeatService에서만 쓸 수 있습니다. 좌석을 잡거나 풀 때는 이 서비스의 메서드를 불러 주세요.", methodName)
                .isEmpty();
    }

    // @Transactional은 붙인 클래스·메서드(인터페이스 포함)가 선언된 패키지로 본다. service 패키지 안의 다른 역할 클래스는 가리지 않는다.
    @Test
    @DisplayName("@Transactional을 붙인 클래스는 Service 패키지에만 있다")
    void transactionalClassesAreInService() {
        classes().that().areMetaAnnotatedWith(SPRING_TRANSACTIONAL).or().areMetaAnnotatedWith(JAKARTA_TRANSACTIONAL)
                .and().areNotAnnotations()
                .should().resideInAPackage("..service..")
                .allowEmptyShould(true)
                .as("@Transactional을 붙인 클래스는 Service 패키지에만 있다")
                .because(TRANSACTIONAL_IN_SERVICE)
                .check(classes);
    }

    @Test
    @DisplayName("@Transactional을 붙인 메서드는 Service 패키지의 클래스에만 있다")
    void transactionalMethodsAreInService() {
        methods().that().areMetaAnnotatedWith(SPRING_TRANSACTIONAL).or().areMetaAnnotatedWith(JAKARTA_TRANSACTIONAL)
                .should().beDeclaredInClassesThat().resideInAPackage("..service..")
                .allowEmptyShould(true)
                .as("@Transactional을 붙인 메서드는 Service 패키지의 클래스에만 있다")
                .because(TRANSACTIONAL_IN_SERVICE)
                .check(classes);
    }

    // 자기 자신이 아닌 다른 Controller를 쓰는 곳마다 하나씩 센다. 다른 Controller 안에 둔 record 같은 타입은 세지 않는다.
    // @RestController 같은 어노테이션 타입도 @Controller가 붙어 있어 어노테이션은 세지 않는다.
    private static ArchCondition<JavaClass> useOtherControllers() {
        return new ArchCondition<>("use other controllers") {
            @Override
            public void check(JavaClass controller, ConditionEvents events) {
                controller.getDirectDependenciesFromSelf().stream()
                        .filter(dependency -> {
                            JavaClass target = dependency.getTargetClass().getBaseComponentType();
                            return !target.equals(controller) && !target.isAnnotation()
                                    && target.isMetaAnnotatedWith(Controller.class);
                        })
                        .forEach(dependency -> events.add(
                                SimpleConditionEvent.satisfied(dependency, dependency.getDescription())));
            }
        };
    }
}
