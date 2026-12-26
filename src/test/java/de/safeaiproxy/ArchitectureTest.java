package de.safeaiproxy;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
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
					"java.net.http.."
			);

	@ArchTest
	static final ArchRule topLevelPackagesAreFreeOfCycles = slices()
			.matching("de.safeaiproxy.(*)..")
			.should().beFreeOfCycles();

	@ArchTest
	static final ArchRule applicationDoesNotDependOnInfrastructureOrWeb = noClasses()
			.that().resideInAPackage("..application..")
			.should().dependOnClassesThat().resideInAnyPackage(
					"..infrastructure..",
					"..web.."
			)
			.allowEmptyShould(true);

	@ArchTest
	static final ArchRule webDoesNotDependOnInfrastructure = noClasses()
			.that().resideInAPackage("..web..")
			.should().dependOnClassesThat().resideInAPackage("..infrastructure..")
			.allowEmptyShould(true);
}
