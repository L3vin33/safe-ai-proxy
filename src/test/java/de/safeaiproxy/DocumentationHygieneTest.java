package de.safeaiproxy;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentationHygieneTest {

	private static final List<Path> REQUIRED_FILES = List.of(
			Path.of("README.md"),
			Path.of("README.en.md"),
			Path.of("LICENSE"),
			Path.of("docs/adr/001-onion-architecture.md"),
			Path.of("docs/adr/002-hybrid-detection-and-deterministic-span-merger.md"),
			Path.of("docs/adr/003-ram-only-sessions-and-zero-plaintext-audit-log.md"),
			Path.of("docs/adr/004-server-side-thymeleaf-and-zero-setup-demo-mode.md")
	);

	private static final List<String> FORBIDDEN_MARKERS = List.of(
			"/Users/",
			"C:\\Users\\",
			"file:///",
			"AGENTS.md",
			"ki.md",
			".ai/",
			".agents/"
	);

	private static final Pattern FENCE_OPEN_PATTERN = Pattern.compile("^\\s*(`{3,}|~{3,}).*$");
	private static final Pattern MARKDOWN_LINK_PATTERN = Pattern.compile("\\[[^\\]]+]\\(([^)]+)\\)");

	@Test
	void requiredPortfolioAndAdrFilesExist() {
		for (Path required : REQUIRED_FILES) {
			assertThat(required)
					.as("Required documentation file must exist: %s", required)
					.isRegularFile();
		}
	}

	@Test
	void readmesHaveMutualLanguageSwitchers() throws IOException {
		String german = Files.readString(Path.of("README.md"), StandardCharsets.UTF_8);
		String english = Files.readString(Path.of("README.en.md"), StandardCharsets.UTF_8);

		assertThat(extractRelativeLinkTargets(german)).contains("README.en.md");
		assertThat(extractRelativeLinkTargets(english)).contains("README.md");
	}

	@Test
	void allRelativeMarkdownLinksResolveToExistingFilesIgnoringFencedBlocksExternalUrlsAndAnchors() throws IOException {
		for (Path markdownFile : allDocumentationMarkdownFiles()) {
			List<String> targets = extractRelativeLinkTargets(Files.readString(markdownFile, StandardCharsets.UTF_8));
			Path parentDir = markdownFile.toAbsolutePath().getParent();

			for (String rawTarget : targets) {
				int hashIndex = rawTarget.indexOf('#');
				String pathPart = hashIndex >= 0 ? rawTarget.substring(0, hashIndex) : rawTarget;
				if (pathPart.isBlank()) {
					continue;
				}
				Path resolved = parentDir.resolve(pathPart).normalize();
				assertThat(Files.exists(resolved))
						.as("Relative link '%s' in %s must resolve to existing path %s", rawTarget, markdownFile, resolved)
						.isTrue();
			}
		}
	}

	@Test
	void documentationContainsNoLocalMachinePathsOrInternalAiArtifacts() throws IOException {
		List<Path> filesToCheck = new ArrayList<>(allDocumentationMarkdownFiles());
		filesToCheck.add(Path.of("LICENSE"));

		for (Path file : filesToCheck) {
			String content = Files.readString(file, StandardCharsets.UTF_8);
			for (String forbidden : FORBIDDEN_MARKERS) {
				assertThat(content)
						.as("Documentation file %s must not contain forbidden marker '%s'", file, forbidden)
						.doesNotContain(forbidden);
			}
		}
	}

	private static List<Path> allDocumentationMarkdownFiles() throws IOException {
		List<Path> files = new ArrayList<>();
		files.add(Path.of("README.md"));
		files.add(Path.of("README.en.md"));
		Path adrDir = Path.of("docs/adr");
		try (Stream<Path> walk = Files.list(adrDir)) {
			walk.filter(path -> Files.isRegularFile(path) && path.toString().endsWith(".md"))
					.sorted()
					.forEach(files::add);
		}
		return files;
	}

	private static List<String> extractRelativeLinkTargets(String markdown) {
		List<String> targets = new ArrayList<>();
		char activeFenceChar = 0;
		int activeFenceLength = 0;

		for (String line : markdown.split("\\R", -1)) {
			if (activeFenceChar != 0) {
				String trimmed = line.stripLeading();
				if (isClosingFence(trimmed, activeFenceChar, activeFenceLength)) {
					activeFenceChar = 0;
					activeFenceLength = 0;
				}
				continue;
			}

			Matcher fenceMatcher = FENCE_OPEN_PATTERN.matcher(line);
			if (fenceMatcher.matches()) {
				String marker = fenceMatcher.group(1);
				activeFenceChar = marker.charAt(0);
				activeFenceLength = marker.length();
				continue;
			}

			Matcher linkMatcher = MARKDOWN_LINK_PATTERN.matcher(line);
			while (linkMatcher.find()) {
				String target = normalizeLinkTarget(linkMatcher.group(1));
				if (target.isEmpty()
						|| target.startsWith("#")
						|| target.startsWith("http://")
						|| target.startsWith("https://")
						|| target.startsWith("mailto:")) {
					continue;
				}
				targets.add(target);
			}
		}
		return targets;
	}

	private static boolean isClosingFence(String trimmedLine, char fenceChar, int minLength) {
		int count = 0;
		while (count < trimmedLine.length() && trimmedLine.charAt(count) == fenceChar) {
			count++;
		}
		return count >= minLength && trimmedLine.substring(count).isBlank();
	}

	private static String normalizeLinkTarget(String raw) {
		String target = raw.trim();
		if (target.startsWith("<")) {
			int closing = target.indexOf('>');
			if (closing > 0) {
				target = target.substring(1, closing).trim();
			}
		} else {
			int whitespace = indexOfWhitespace(target);
			if (whitespace >= 0) {
				target = target.substring(0, whitespace).trim();
			}
		}
		return target;
	}

	private static int indexOfWhitespace(String value) {
		for (int i = 0; i < value.length(); i++) {
			if (Character.isWhitespace(value.charAt(i))) {
				return i;
			}
		}
		return -1;
	}
}
