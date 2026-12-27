package de.safeaiproxy;

import de.safeaiproxy.application.SessionStore;
import de.safeaiproxy.web.WorkbenchController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class DemoProfileIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SessionStore sessionStore;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@BeforeEach
	void cleanAuditLog() {
		jdbcTemplate.update("DELETE FROM audit_log");
	}

	@Test
	void executesFullDemoWorkflowWithMultiTurnConsistencyHallucinationWarningAndImmediateDelete() throws Exception {
		// 1. Landing page & WebJars
		mockMvc.perform(get("/"))
				.andExpect(status().isOk());
		mockMvc.perform(get("/webjars/bootstrap/css/bootstrap.min.css"))
				.andExpect(status().isOk());
		mockMvc.perform(get("/webjars/bootstrap/js/bootstrap.bundle.min.js"))
				.andExpect(status().isOk());

		MockHttpSession httpSession = new MockHttpSession();

		// 2. First analysis in demo profile with explicit HEALTHCARE_CUSTOMER_SERVICE policy
		String firstInput = "Herr Max Mustermann von der Musterwerk GmbH aus Berlin, max@example.org";
		mockMvc.perform(post("/analyze")
						.session(httpSession)
						.param("policyProfile", "HEALTHCARE_CUSTOMER_SERVICE")
						.param("text", firstInput))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));

		String rawId = (String) httpSession.getAttribute(WorkbenchController.SESSION_ATTR_PROXY_ID);
		assertThat(rawId).isNotBlank();
		UUID sessionId = UUID.fromString(rawId);

		// 3. Add manual span for "Musterwerk GmbH" override
		mockMvc.perform(post("/spans/manual")
						.session(httpSession)
						.param("term", "Musterwerk GmbH")
						.param("entityType", "ORGANIZATION")
						.param("matchAllOccurrences", "true"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));

		// 4. Pseudonymize all detected spans
		mockMvc.perform(post("/pseudonymize")
						.session(httpSession)
						.param("selectedSpanIndices", "0", "1", "2", "3"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));

		String firstPseudoHtml = mockMvc.perform(get("/").session(httpSession))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		assertThat(firstPseudoHtml)
				.contains("Demo-Modus")
				.contains("[PERSON_1]")
				.contains("[EMAIL_1]");

		// 5. Second analysis in same session preserves [PERSON_1] mapping (multi-turn consistency)
		String secondInput = "Folge-Notiz: Frau Erika Beispiel und Herr Max Mustermann";
		mockMvc.perform(post("/analyze").session(httpSession).param("text", secondInput))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));
		mockMvc.perform(post("/pseudonymize")
						.session(httpSession)
						.param("selectedSpanIndices", "0", "1"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));

		String secondPseudoHtml = mockMvc.perform(get("/").session(httpSession))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		assertThat(secondPseudoHtml)
				.contains("[PERSON_1]")
				.contains("[PERSON_2]");

		// 6. Re-hydrate with known placeholder + hallucinated placeholder
		String rehydrateHtml = mockMvc.perform(post("/rehydrate")
						.session(httpSession)
						.param("aiResponse", "Hallo [PERSON_1], bitte informiere [PERSON_99]."))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		assertThat(rehydrateHtml)
				.contains("Max Mustermann")
				.contains("[PERSON_99]");

		// 7. Immediate session delete wipes RAM store immediately
		mockMvc.perform(post("/session/delete").session(httpSession))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));
		assertThat(sessionStore.findById(sessionId)).isEmpty();

		// 8. Stale session ID on POST /rehydrate shows friendly German warning instead of HTTP 500
		httpSession.setAttribute(WorkbenchController.SESSION_ATTR_PROXY_ID, sessionId.toString());
		mockMvc.perform(post("/rehydrate")
						.session(httpSession)
						.param("aiResponse", "Hallo [PERSON_1]"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"))
				.andExpect(flash().attributeExists("flashWarning"));

		// 9. Dashboard reflects recorded demo runs and supports filtering
		String dashboardHtml = mockMvc.perform(get("/dashboard"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		assertThat(dashboardHtml)
				.contains("Zero-Plaintext Metrik-Dashboard")
				.contains("Gesundheitsdaten / Kundenservice")
				.contains("DSGVO-Standard")
				.contains("Demo-Modus");

		String filteredHtml = mockMvc.perform(get("/dashboard").param("mode", "DEMO"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		assertThat(filteredHtml).contains("Demo-Modus");
	}
}
