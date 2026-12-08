package com.ieumtour;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.stereotype.Controller;

/**
 * AGENTS.md 「수정 범위」·「핵심 로직」의 의존 규칙을 서버 코드(시험 코드는 넣지 않음)에서 확인한다.
 * 실패하면 메시지의 because 뒤에 무엇을 어겼고 어떻게 고치는지 적혀 있고, 그 아래 줄마다 어긴 곳(클래스와 파일:줄)이 나온다.
 */
class ArchitectureRulesTest {

    private static final List<String> AREAS = List.of("product", "reservation", "member", "content");
    private static final String SPRING_TRANSACTIONAL = "org.springframework.transaction.annotation.Transactional";
    private static final String JAKARTA_TRANSACTIONAL = "jakarta.transaction.Transactional";
    private static final String TRANSACTIONAL_IN_SERVICE = "@Transactional은 Service에 붙입니다. "
            + "Controller의 @Transactional을 지우고, 그 일을 하는 Service 메서드에 붙여 주세요(AGENTS.md 「핵심 로직」)";

    private static JavaClasses classes;

    @BeforeAll
    static void importClasses() {
        classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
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

    @ParameterizedTest(name = "{0} 영역은 다른 영역의 repository·controller를 쓰지 않는다")
    @ValueSource(strings = {"product", "reservation", "member", "content"})
    void areasDoNotUseOtherAreasRepositoryOrController(String area) {
        String[] otherAreasRepositoryAndController = AREAS.stream()
                .filter(other -> !other.equals(area))
                .flatMap(other -> List.of("com.ieumtour." + other + ".repository..",
                        "com.ieumtour." + other + ".controller..").stream())
                .toArray(String[]::new);

        noClasses().that().resideInAPackage("com.ieumtour." + area + "..")
                .should().dependOnClassesThat().resideInAnyPackage(otherAreasRepositoryAndController)
                .as(area + " 영역은 다른 영역의 repository·controller를 쓰지 않는다")
                .because("다른 영역의 표를 읽고 바꾸는 일은 그 영역 Service의 public 메서드를 불러서 합니다. "
                        + "메서드가 없으면 그 영역 담당에게 이름·입력·반환값을 정리해 요청해 주세요. "
                        + "다른 영역의 엔티티를 조회에서 읽는 것은 됩니다(AGENTS.md 「수정 범위」)")
                .check(classes);
    }

    @Test
    @DisplayName("Controller 클래스에는 @Transactional을 붙이지 않는다")
    void controllerClassesAreNotTransactional() {
        noClasses().that().areMetaAnnotatedWith(Controller.class)
                .should().beMetaAnnotatedWith(SPRING_TRANSACTIONAL)
                .orShould().beMetaAnnotatedWith(JAKARTA_TRANSACTIONAL)
                .as("Controller 클래스에는 @Transactional을 붙이지 않는다")
                .because(TRANSACTIONAL_IN_SERVICE)
                .check(classes);
    }

    @Test
    @DisplayName("Controller 메서드에는 @Transactional을 붙이지 않는다")
    void controllerMethodsAreNotTransactional() {
        noMethods().that().areDeclaredInClassesThat().areMetaAnnotatedWith(Controller.class)
                .should().beMetaAnnotatedWith(SPRING_TRANSACTIONAL)
                .orShould().beMetaAnnotatedWith(JAKARTA_TRANSACTIONAL)
                .as("Controller 메서드에는 @Transactional을 붙이지 않는다")
                .because(TRANSACTIONAL_IN_SERVICE)
                .check(classes);
    }

    // 자기 자신이 아닌 다른 Controller(그 안쪽 클래스 포함)를 쓰는 곳마다 하나씩 센다.
    // @RestController 같은 어노테이션 타입도 @Controller가 붙어 있어 어노테이션은 세지 않는다.
    private static ArchCondition<JavaClass> useOtherControllers() {
        return new ArchCondition<>("use other controllers") {
            @Override
            public void check(JavaClass controller, ConditionEvents events) {
                JavaClass self = topLevel(controller);
                controller.getDirectDependenciesFromSelf().stream()
                        .filter(dependency -> {
                            JavaClass target = topLevel(dependency.getTargetClass());
                            return !target.equals(self) && !target.isAnnotation()
                                    && target.isMetaAnnotatedWith(Controller.class);
                        })
                        .forEach(dependency -> events.add(
                                SimpleConditionEvent.satisfied(dependency, dependency.getDescription())));
            }
        };
    }

    // 배열이면 원소 타입을, 안쪽 클래스면 가장 바깥 클래스를 돌려준다.
    private static JavaClass topLevel(JavaClass javaClass) {
        JavaClass current = javaClass.getBaseComponentType();
        while (current.getEnclosingClass().isPresent()) {
            current = current.getEnclosingClass().get();
        }
        return current;
    }
}
