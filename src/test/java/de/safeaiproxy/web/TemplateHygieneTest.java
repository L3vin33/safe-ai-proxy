package de.safeaiproxy.web;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class TemplateHygieneTest {

	private static final Path TEMPLATES_DIR = Path.of("src/main/resources/templates");
	private static final List<String> FORBIDDEN_CDN_MARKERS = List.of(
			"http://",
			"https://",
			"//cdn",
			"jsdelivr",
			"unpkg",
			"cdnjs"
	);

	@Autowired
	private MockMvc mockMvc;

	@Test
	void rawTemplatesContainNoUtextInlineJsInlineStyleOrCdnLinks() throws IOException {
		List<Path> templates;
		try (Stream<Path> walk = Files.walk(TEMPLATES_DIR)) {
			templates = walk
					.filter(path -> Files.isRegularFile(path) && path.toString().endsWith(".html"))
					.toList();
		}
		assertThat(templates).isNotEmpty();

		for (Path template : templates) {
			String content = Files.readString(template, StandardCharsets.UTF_8);
			assertThat(content)
					.as("Template %s must not use th:utext or th:style", template)
					.doesNotContain("th:utext")
					.doesNotContain("th:style");

			Document doc = Jsoup.parse(content);
			assertDomHygiene(doc, template.toString());
		}
	}

	@Test
	void servesBootstrapWebJarsWithHttp200() throws Exception {
		MvcResult cssResult = mockMvc.perform(get("/webjars/bootstrap/css/bootstrap.min.css"))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(cssResult.getResponse().getContentType()).contains("css");

		mockMvc.perform(get("/webjars/bootstrap/js/bootstrap.bundle.min.js"))
				.andExpect(status().isOk());
	}

	@Test
	void renderedWorkbenchEscapesXssPayloadsAndMeetsStrictHygiene() throws Exception {
		String xssPayload = "<script>alert('xss')</script><img src=x onerror=alert(1)>";
		String input = "Herr Max Mustermann " + xssPayload + " mail@example.org";
		MockHttpSession session = new MockHttpSession();

		// Empty landing page
		String emptyHtml = mockMvc.perform(get("/"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		Document emptyDoc = Jsoup.parse(emptyHtml);
		assertDomHygiene(emptyDoc, "GET /");
		assertThat(emptyHtml).contains("DSGVO-Standard");
		Element pdfForm = emptyDoc.selectFirst("form[action=/analyze/pdf]");
		assertThat(pdfForm).isNotNull();
		assertThat(pdfForm.attr("enctype")).isEqualTo("multipart/form-data");
		assertThat(pdfForm.selectFirst("#pdf-policy-select")).isNotNull();
		assertThat(pdfForm.selectFirst("#pdf-file-input")).isNotNull();

		// Analyze with XSS payload
		mockMvc.perform(post("/analyze").session(session).param("text", input))
				.andExpect(status().is3xxRedirection());

		String reviewHtml = mockMvc.perform(get("/").session(session))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		Document reviewDoc = Jsoup.parse(reviewHtml);
		assertDomHygiene(reviewDoc, "GET / (review)");
		assertThat(reviewDoc.select("img")).isEmpty();
		assertThat(reviewHtml)
				.contains("Demo-Modus")
				.contains("Sitzung sofort löschen")
				.doesNotContain("<script>alert('xss')</script>");

		// Add manual term with XSS payload
		mockMvc.perform(post("/spans/manual")
						.session(session)
						.param("term", xssPayload)
						.param("entityType", "ORGANIZATION")
						.param("matchAllOccurrences", "true"))
				.andExpect(status().is3xxRedirection());

		// Pseudonymize all spans (indices 0, 1, 2)
		mockMvc.perform(post("/pseudonymize")
						.session(session)
						.param("selectedSpanIndices", "0", "1", "2"))
				.andExpect(status().is3xxRedirection());

		String pseudoHtml = mockMvc.perform(get("/").session(session))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		assertDomHygiene(Jsoup.parse(pseudoHtml), "GET / (pseudonymized)");

		// Re-hydrate with hallucinated placeholder and XSS payload
		String aiResponse = "Antwort für [PERSON_1], unbekannt: [PERSON_99] " + xssPayload;
		String rehydrateHtml = mockMvc.perform(post("/rehydrate")
						.session(session)
						.param("aiResponse", aiResponse))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		Document rehydrateDoc = Jsoup.parse(rehydrateHtml);
		assertDomHygiene(rehydrateDoc, "POST /rehydrate");
		assertThat(rehydrateDoc.select("img")).isEmpty();
		assertThat(rehydrateHtml)
				.contains("[PERSON_99]")
				.contains("Max Mustermann")
				.doesNotContain("<script>alert('xss')</script>");
	}

	@Test
	void renderedDashboardMeetsStrictDomHygiene() throws Exception {
		mockMvc.perform(post("/analyze").param("text", "Herr Max Mustermann, mail@example.org"))
				.andExpect(status().is3xxRedirection());

		String dashboardHtml = mockMvc.perform(get("/dashboard"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		assertDomHygiene(Jsoup.parse(dashboardHtml), "GET /dashboard");
		assertThat(dashboardHtml)
				.contains("Zero-Plaintext Metrik-Dashboard")
				.contains("Workbench")
				.contains("Dashboard");

		String filteredHtml = mockMvc.perform(get("/dashboard").param("policy", "GDPR_STANDARD"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		assertDomHygiene(Jsoup.parse(filteredHtml), "GET /dashboard?policy=GDPR_STANDARD");
	}

	@Test
	void renderedEvalViewMeetsStrictDomHygiene() throws Exception {
		String overviewHtml = mockMvc.perform(get("/eval"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		assertDomHygiene(Jsoup.parse(overviewHtml), "GET /eval");
		assertThat(overviewHtml)
				.contains("Evaluation: Java-only vs. Hybrid")
				.contains("Evaluation starten")
				.contains("Evaluation");

		String resultHtml = mockMvc.perform(post("/eval/run"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		assertDomHygiene(Jsoup.parse(resultHtml), "POST /eval/run");
		assertThat(resultHtml)
				.contains("Strict Exact Match")
				.contains("1:1 Overlap-Match")
				.contains("Demo-Modus");
	}

	private static void assertDomHygiene(Document doc, String sourceLabel) {
		for (Element script : doc.select("script")) {
			assertThat(script.data().trim())
					.as("Inline script body forbidden in %s", sourceLabel)
					.isEmpty();
			assertThat(script.hasAttr("src") || script.hasAttr("th:src"))
					.as("Every <script> in %s must reference an external src", sourceLabel)
					.isTrue();
		}

		for (Element element : doc.getAllElements()) {
			assertThat(element.hasAttr("style"))
					.as("Inline style forbidden in %s on <%s>", sourceLabel, element.tagName())
					.isFalse();

			for (Attribute attr : element.attributes()) {
				String name = attr.getKey().toLowerCase(Locale.ROOT);
				String val = attr.getValue().toLowerCase(Locale.ROOT).trim();

				assertThat(name.startsWith("on"))
						.as("Inline event handler %s forbidden in %s", name, sourceLabel)
						.isFalse();

				if (name.equals("href") || name.equals("src") || name.equals("action")
						|| name.equals("th:href") || name.equals("th:src") || name.equals("th:action")) {
					assertThat(val)
							.as("javascript: URL forbidden in %s (%s)", sourceLabel, name)
							.doesNotStartWith("javascript:");
					for (String forbidden : FORBIDDEN_CDN_MARKERS) {
						assertThat(val)
								.as("External CDN/URL (%s) forbidden in %s (%s=%s)", forbidden, sourceLabel, name, val)
								.doesNotContain(forbidden);
					}
				}
			}
		}
	}
}
