package app.lyra.kabinet;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** A client's city is needed for one thing only: matching them with events happening where they are. */
class ClientCityTest extends IntegrationTest {

    @Test
    void known_city_resolves_to_region_code() throws Exception {
        Res r = created("/api/clients", Map.of("name", "Оксана", "city", "Харків"));
        assertThat(r.str("city")).isEqualTo("Харків");
        assertThat(r.str("country_code")).isEqualTo("UA");
        assertThat(r.str("region_code")).isEqualTo("UA-63");
    }

    @Test
    void unknown_city_leaves_region_empty_and_does_not_fail() throws Exception {
        Res r = created("/api/clients", Map.of("name", "Марія", "city", "Мала Вирівка"));
        assertThat(r.str("city")).isEqualTo("Мала Вирівка");
        assertThat(r.at("region_code").isNull()).isTrue();
    }

    @Test
    void city_is_optional_and_editable() throws Exception {
        long c = client("Андрій");
        assertThat(get("/api/clients/" + c).str("city")).isEmpty();
        assertThat(get("/api/clients/" + c).at("region_code").isNull()).isTrue();

        assertThat(patch("/api/clients/" + c, Map.of("city", " київ ")).str("region_code")).isEqualTo("UA-30");
        // clearing the city clears the region along with it
        assertThat(patch("/api/clients/" + c, Map.of("city", "")).at("region_code").isNull()).isTrue();
    }

    @Test
    void country_outside_ukraine_has_no_region_and_bad_code_is_rejected() throws Exception {
        long c = client("Соломія");
        Res r = patch("/api/clients/" + c, Map.of("city", "Памплона", "country_code", "ES"));
        assertThat(r.str("country_code")).isEqualTo("ES");
        assertThat(r.at("region_code").isNull()).isTrue();

        assertThat(patch("/api/clients/" + c, Map.of("country_code", "Іспанія")).status()).isEqualTo(422);
    }
}
