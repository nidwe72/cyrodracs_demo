package sciens.cyrodracs.expression;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import sciens.cyrodracs.appconfig.ExpressionType;
import sciens.cyrodracs.appconfig.InjectableBaseClass;
import sciens.cyrodracs.expression.CompileCheckService.CompileCheckResult;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The compile check of the config editor's expression editor (line numbers
 * counted from the user's code, the entity-type warning) and the source
 * builder's imports of the model package, on the demo's model (playground
 * phase D7a, moved from photracs).
 */
@SpringBootTest
class CompileCheckServiceTest {

    @Autowired CompileCheckService compileCheckService;
    @Autowired InjectableSourceBuilder sourceBuilder;
    @Autowired ExpressionTypeResolver typeResolver;
    @Autowired sciens.cyrodracs.appconfig.EntityTypeRegistry registry;

    @Test
    void validClassCompiles() {
        CompileCheckResult result = compileCheckService.check(
                ExpressionType.INJECTABLE_CLASS,
                InjectableBaseClass.FILTER,
                """
                @Override
                public void execute() {
                    setResult(comparison("id", FilterOperator.EQUALS, 1L));
                }""",
                null);

        assertTrue(result.valid(), "Valid INJECTABLE_CLASS should compile");
        assertTrue(result.errors().isEmpty());
    }

    @Test
    void validSnippetCompiles() {
        CompileCheckResult result = compileCheckService.check(
                ExpressionType.INJECTABLE_SNIPPET,
                InjectableBaseClass.FILTER,
                "setResult(comparison(\"id\", FilterOperator.EQUALS, 1L));",
                null);

        assertTrue(result.valid(), "Valid INJECTABLE_SNIPPET should compile");
        assertTrue(result.errors().isEmpty());
    }

    @Test
    void syntaxErrorReturnsLineNumber() {
        CompileCheckResult result = compileCheckService.check(
                ExpressionType.INJECTABLE_CLASS,
                InjectableBaseClass.FILTER,
                """
                @Override
                public void execute() {
                    setResul(null);
                }""",
                null);

        assertFalse(result.valid(), "Syntax error should fail compilation");
        assertFalse(result.errors().isEmpty(), "Should have at least one error");

        var error = result.errors().get(0);
        assertTrue(error.line() > 0, "Error should have a positive line number, got: " + error.line());
        assertTrue(error.message().contains("setResul"),
                "Error message should mention the misspelled method, got: " + error.message());
    }

    @Test
    void entityTypeMismatchProducesWarning() {
        CompileCheckResult result = compileCheckService.check(
                ExpressionType.INJECTABLE_CLASS,
                InjectableBaseClass.FILTER,
                """
                @Override
                public void execute() {
                    Object p = getInjectionContext().getEditorEntity(Address.class);
                    setResult(null);
                }""",
                "CONTACT");

        assertTrue(result.valid(), "Should compile successfully");
        assertFalse(result.warnings().isEmpty(), "Should have entity type mismatch warning");
        assertTrue(result.warnings().get(0).message().contains("Address.class"),
                "Warning should mention Address.class");
        assertTrue(result.warnings().get(0).message().contains("CONTACT"),
                "Warning should mention expected entity type");
    }

    @Test
    void matchingEntityTypeNoWarning() {
        CompileCheckResult result = compileCheckService.check(
                ExpressionType.INJECTABLE_CLASS,
                InjectableBaseClass.FILTER,
                """
                @Override
                public void execute() {
                    Object p = getInjectionContext().getEditorEntity(Contact.class);
                    setResult(null);
                }""",
                "CONTACT");

        assertTrue(result.valid());
        assertTrue(result.warnings().isEmpty(), "Matching entity type should produce no warning");
    }

    @Test
    void scaffoldLineCountsAreCorrect() {
        // Verify the computed line counts match expectations
        assertTrue(sourceBuilder.classScaffoldLines() > 0,
                "classScaffoldLines should be positive");
        assertTrue(sourceBuilder.snippetScaffoldLines() > sourceBuilder.classScaffoldLines(),
                "SNIPPET should have more scaffold lines than CLASS (adds @Override + execute)");
        // package, blank line, the import lines, blank line, class line
        assertEquals(sourceBuilder.importedPackages().size() + 4, sourceBuilder.classScaffoldLines());
    }

    @Test
    void errorLineIsCountedFromTheUsersCode() {
        CompileCheckResult result = compileCheckService.check(
                ExpressionType.INJECTABLE_SNIPPET,
                InjectableBaseClass.FILTER,
                "int a = 1;\nint b = 2;\nnoSuchMethod();",
                null);

        assertFalse(result.valid());
        assertEquals(3, result.errors().get(0).line(), result.errors().toString());
    }

    @Test
    void theBeanImportsTheModelPackageOfTheSettingAndUsesTheModelClassLoader() {
        assertTrue(sourceBuilder.importsDisplay().lines()
                        .anyMatch(l -> l.equals("import " + registry.modelPackage() + ".*;")),
                sourceBuilder.importsDisplay());
        assertSame(registry.modelClassLoader(), sourceBuilder.classLoader());
        assertSame(registry.classOf("CONTACT").getClassLoader(), sourceBuilder.classLoader());
    }

    @Test
    void theTypeResolverFindsModelClassesAndEnumsThroughTheModelLoader() {
        Class<?> phone = typeResolver.resolveClass("PhoneNumber");
        assertSame(registry.classOf("PHONE_NUMBER"), phone);
        Class<?> kind = typeResolver.resolveClass("ContactKind");
        assertNotNull(kind, "enums of the model package are found by the wildcard import");
        assertTrue(kind.isEnum());
        assertEquals(registry.modelPackage(), kind.getPackageName());
        assertSame(java.util.List.class, typeResolver.resolveClass("List<String>"));
        assertSame(String.class, typeResolver.resolveClass("String"));
    }

    @Test
    void theNoArgumentBuilderImportsOnlyFrameworkAndJavaPackages() {
        InjectableSourceBuilder plain = new InjectableSourceBuilder();
        assertEquals(java.util.List.of("sciens.cyrodracs.expression", "sciens.cyrodracs.appconfig",
                "java.util", "java.time"), plain.importedPackages());
        assertEquals(sourceBuilder.classScaffoldLines() - 1, plain.classScaffoldLines());
    }
}
