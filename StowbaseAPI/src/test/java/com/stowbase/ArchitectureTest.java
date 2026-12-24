package com.stowbase;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.simpleNameEndingWith;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.freeze.FreezingArchRule.freeze;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.stereotype.Controller;

/** 패키지 경계. `freeze` 규칙은 이미 있는 위반(src/test/resources/archunit)은 두고 새 위반만 막는다 */
@AnalyzeClasses(packages = "com.stowbase", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    private static final DescribedPredicate<JavaClass> BUSINESS = resideInAPackage("com.stowbase..")
            .and(DescribedPredicate.not(resideInAnyPackage("com.stowbase.common..", "com.stowbase.jooq..")))
            .as("업무 코드");

    /** 요청·응답을 다루는 쪽. 컨트롤러는 모듈마다 {@code adapter.in.web} 에 둔다(api 는 아직 옮기지 않은 것) */
    private static final String[] WEB = {"com.stowbase.api..", "com.stowbase.*.adapter.in.web.."};

    @ArchTest
    static final ArchRule common_은_업무_코드를_모른다 = noClasses()
            .that()
            .resideInAPackage("com.stowbase.common..")
            .should()
            .dependOnClassesThat(BUSINESS);

    @ArchTest
    static final ArchRule 컨트롤러는_저장소를_직접_부르지_않는다 = noClasses()
            .that()
            .areMetaAnnotatedWith(Controller.class)
            .should()
            .dependOnClassesThat(BUSINESS.and(simpleNameEndingWith("Repository")));

    @ArchTest
    static final ArchRule S3_SDK_는_스토리지만_쓴다 = freeze(noClasses()
            .that()
            .resideOutsideOfPackage("com.stowbase.drive.storage..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("software.amazon.awssdk..")
            .as("S3 SDK 는 스토리지만 쓴다"));

    @ArchTest
    static final ArchRule Kafka_는_리스너와_설정만_안다 = noClasses()
            .that()
            .resideOutsideOfPackage("com.stowbase.common.outbox..")
            .and()
            .haveSimpleNameNotEndingWith("Listener")
            .and()
            .haveSimpleNameNotEndingWith("Config")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("org.apache.kafka..", "org.springframework.kafka..");

    @ArchTest
    static final ArchRule 업무_로직은_요청_응답_형식을_모른다 = freeze(noClasses()
            .that()
            .resideOutsideOfPackages(WEB)
            .and()
            .resideOutsideOfPackages("com.stowbase.openapi..", "com.stowbase.mcp..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(WEB)
            .as("업무 로직은 요청·응답 형식을 모른다"));
}
