package de.safeaiproxy;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(
		packages = "de.safeaiproxy",
		importOptions = ImportOption.DoNotIncludeTests.class
)
class ArchitectureTest {

	@ArchTest
	static final ArchRule domainDoesNotDependOnOuterLayersOrFrameworks = noClasses()
			.that().resideInAPackage("..domain..")
			.should().dependOnClassesThat().resideInAnyPackage(
					"..application..",
					"..infrastructure..",
					"..web..",
					"org.springframework..",
					"jakarta..",
					"java.sql..",
					"javax.sql..",
					"org.apache.pdfbox.."
			)
			.allowEmptyShould(true);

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
