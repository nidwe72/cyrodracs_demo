package sciens.cyrodracs.appconfig;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.graphql.ExecutionGraphQlResponse;
import org.springframework.graphql.ExecutionGraphQlService;
import org.springframework.graphql.support.DefaultExecutionGraphQlRequest;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A SELECT or RADIO_GROUP bound to an enum attribute gets the enum's
 * constants as its options (FC2, `dataForms.md`), on the demo (playground
 * phase D7b, moved from photracs): the SELECT addressForm.type
 * (Address.type, AddressType) and the RADIO_GROUP phoneNumberForm.type
 * (PhoneNumber.type, PhoneType). Other elements get none.
 */
@SpringBootTest
class EnumOptionsTest {

    @Autowired AppConfigStore store;
    @Autowired ExecutionGraphQlService graphQl;

    private DataFormElement element(String form, String code) {
        return store.getAppConfig().getDataForms().get(form).getElements().get(code);
    }

    @Test
    void aSelectAndARadioGroupBoundToAnEnumGetItsConstants() {
        assertEquals(List.of("HOME", "WORK", "POSTAL", "OTHER"), element("addressForm", "type").getOptions());
        assertEquals(List.of("MOBILE", "LANDLINE", "FAX"), element("phoneNumberForm", "type").getOptions());
    }

    @Test
    void otherElementsGetNoOptions() {
        assertEquals(List.of(), element("addressForm", "city").getOptions(), "text field");
        assertEquals(List.of(), element("addressForm", "contact").getOptions(), "entity select");
    }

    @Test
    @SuppressWarnings("unchecked")
    void theOptionsAreAFieldOfTheConfigurationQuery() {
        var request = new DefaultExecutionGraphQlRequest(
                "{ appConfig { dataForms { code elements { code options } } } }",
                null, Map.of(), Map.of(), "enum-options", Locale.ENGLISH);
        ExecutionGraphQlResponse response = graphQl.execute(request).block();
        assertNotNull(response);
        assertTrue(response.getErrors().isEmpty(), response.getErrors().toString());
        List<Map<String, Object>> forms = response.field("appConfig.dataForms").getValue();
        Map<String, Object> form = forms.stream().filter(f -> "phoneNumberForm".equals(f.get("code")))
                .findFirst().orElseThrow();
        Map<String, Object> radio = ((List<Map<String, Object>>) form.get("elements")).stream()
                .filter(e -> "type".equals(e.get("code"))).findFirst().orElseThrow();
        assertEquals(List.of("MOBILE", "LANDLINE", "FAX"), radio.get("options"));
    }
}
