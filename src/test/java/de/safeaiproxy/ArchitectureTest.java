package de.safeaiproxy;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.transaction.annotation.Transactional;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

@AnalyzeClasses(
		packages = "de.safeaiproxy",
		importOptions = ImportOption.DoNotIncludeTests.class
)
class ArchitectureTest {

	@ArchTest
	static final ArchRule domainDependsOnlyOnDomainAndCoreJava = classes()
			.that().resideInAPackage("de.safeaiproxy.domain..")
			.should().onlyDependOnClassesThat().resideInAnyPackage(
					"de.safeaiproxy.domain..",
					"java.."
			);

	@ArchTest
	static final ArchRule domainDoesNotDependOnForbiddenJdkPackages = noClasses()
			.that().resideInAPackage("de.safeaiproxy.domain..")
			.should().dependOnClassesThat().resideInAnyPackage(
					"java.sql..",
					"javax.sql..",
					"java.net.http.."
			);

	@ArchTest
	static final ArchRule applicationDependsOnlyOnApplicationDomainAndCoreJava = classes()
			.that().resideInAPackage("de.safeaiproxy.application..")
			.should().onlyDependOnClassesThat().resideInAnyPackage(
					"de.safeaiproxy.application..",
					"de.safeaiproxy.domain..",
					"java.."
			);

	@ArchTest
	static final ArchRule applicationDoesNotDependOnForbiddenJdkPackages = noClasses()
			.that().resideInAPackage("de.safeaiproxy.application..")
			.should().dependOnClassesThat().resideInAnyPackage(
					"java.sql..",
					"javax.sql..",
					"java.net.http.."
			);

	@ArchTest
	static final ArchRule topLevelPackagesAreFreeOfCycles = slices()
			.matching("de.safeaiproxy.(*)..")
			.should().beFreeOfCycles();

	@ArchTest
	static final ArchRule webDoesNotDependOnInfrastructure = noClasses()
			.that().resideInAPackage("de.safeaiproxy.web..")
			.should().dependOnClassesThat().resideInAPackage("de.safeaiproxy.infrastructure..");

	@ArchTest
	static final ArchRule transactionalOnlyInInfrastructure = methods()
			.that().areAnnotatedWith(Transactional.class)
			.should().beDeclaredInClassesThat().resideInAPackage("de.safeaiproxy.infrastructure..");

	@ArchTest
	static final ArchRule transactionalClassesOnlyInInfrastructure = noClasses()
			.that().resideOutsideOfPackage("de.safeaiproxy.infrastructure..")
			.should().beAnnotatedWith(Transactional.class);

	@ArchTest
	static final ArchRule domainAndApplicationDoNotDependOnPdfBox = noClasses()
			.that().resideInAnyPackage("de.safeaiproxy.domain..", "de.safeaiproxy.application..")
			.should().dependOnClassesThat().resideInAPackage("org.apache.pdfbox..");
}
