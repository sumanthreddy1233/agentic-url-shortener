package dev.sdlc.urlshortener;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Clock;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.Mockito.when;

@SpringBootTest
@AutoConfigureMockMvc
class LinkApiTest {
    private static final String API = "/api/v1/urls";
    @Autowired MockMvc mvc;
    @MockitoBean Clock clock;

    @org.junit.jupiter.api.BeforeEach
    void setTime() {
        when(clock.instant()).thenReturn(Instant.EPOCH);
    }

    @Test
    void generatesBase62Code() throws Exception {
        mvc.perform(post(API).contentType(MediaType.APPLICATION_JSON).content("""
                {"originalUrl":"http://example.org"}
                """)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.shortCode", matchesPattern("[A-Za-z0-9]{8}")));
    }

    @Test
    void redirectsAndDeactivatesWithoutReusingAlias() throws Exception {
        String body = """
                {"originalUrl":"https://example.org/a%20b?q=1#top","customAlias":"docs-1"}
                """;
        mvc.perform(post(API).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(header().string("Location", API + "/docs-1"));
        mvc.perform(get("/docs-1")).andExpect(status().isFound())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("Location", "https://example.org/a%20b?q=1#top"));
        mvc.perform(delete(API + "/docs-1")).andExpect(status().isNoContent());
        mvc.perform(get(API + "/docs-1")).andExpect(jsonPath("$.active").value(false));
        mvc.perform(get("/docs-1")).andExpect(status().isNotFound());
        mvc.perform(post(API).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict());
    }

    @Test
    void distinguishesExpiredAndUnknown() throws Exception {
        mvc.perform(post(API).contentType(MediaType.APPLICATION_JSON).content("""
                {"originalUrl":"https://example.org","customAlias":"limited","expiresAt":"2025-01-01T00:00:00Z"}
                """)).andExpect(status().isCreated());
        when(clock.instant()).thenReturn(Instant.parse("2025-01-01T00:00:00Z"));
        mvc.perform(get("/limited")).andExpect(status().isGone());
        mvc.perform(get("/unknown")).andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{", """
            {"originalUrl":"javascript:alert(1)"}
            """, """
            {"originalUrl":"https://user:secret@example.org"}
            """, """
            {"originalUrl":"https://example.org","customAlias":"actuator"}
            """, """
            {"originalUrl":"https://example.org","customAlias":"a/b"}
            """, """
            {"originalUrl":"https://example.org","expiresAt":"1970-01-01T00:00:00Z"}
            """, """
            {"originalUrl":"https://example.org","expiresAt":"invalid"}
            """})
    void rejectsInvalidInput(String body) throws Exception {
        mvc.perform(post(API).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }
}
