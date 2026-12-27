(function () {
	"use strict";

	var THEME_STORAGE_KEY = "safeaiproxy-theme";
	var MAX_MANUAL_TERM_LENGTH = 500;

	function normalizeTheme(value) {
		return value === "dark" ? "dark" : "light";
	}

	function applyTheme(theme) {
		var normalized = normalizeTheme(theme);
		document.documentElement.setAttribute("data-bs-theme", normalized);
		var toggleButtons = document.querySelectorAll("[data-theme-toggle]");
		for (var i = 0; i < toggleButtons.length; i++) {
			toggleButtons[i].textContent = normalized === "dark" ? "Hell" : "Dunkel";
			toggleButtons[i].setAttribute(
				"aria-label",
				normalized === "dark" ? "Helles Farbschema aktivieren" : "Dunkles Farbschema aktivieren"
			);
		}
	}

	function initThemeToggle() {
		var stored = null;
		try {
			stored = window.localStorage.getItem(THEME_STORAGE_KEY);
		} catch (ignored) {
			stored = null;
		}
		if (stored === "dark" || stored === "light") {
			applyTheme(stored);
		} else {
			applyTheme("light");
		}

		var toggleButtons = document.querySelectorAll("[data-theme-toggle]");
		for (var i = 0; i < toggleButtons.length; i++) {
			toggleButtons[i].addEventListener("click", function () {
				var current = document.documentElement.getAttribute("data-bs-theme");
				var next = current === "dark" ? "light" : "dark";
				applyTheme(next);
				try {
					window.localStorage.setItem(THEME_STORAGE_KEY, next);
				} catch (ignored) {
					// Storage may be disabled in strict privacy browsers.
				}
			});
		}
	}

	function initCopyButtons() {
		var buttons = document.querySelectorAll("[data-copy-target]");
		for (var i = 0; i < buttons.length; i++) {
			buttons[i].addEventListener("click", function (event) {
				var button = event.currentTarget;
				var targetId = button.getAttribute("data-copy-target");
				var target = targetId ? document.getElementById(targetId) : null;
				if (!target) {
					return;
				}
				var text = typeof target.value === "string" ? target.value : (target.textContent || "");
				if (!navigator.clipboard || typeof navigator.clipboard.writeText !== "function") {
					return;
				}
				var originalLabel = button.textContent;
				navigator.clipboard.writeText(text).then(function () {
					button.textContent = "Kopiert";
					button.disabled = true;
					window.setTimeout(function () {
						button.textContent = originalLabel;
						button.disabled = false;
					}, 1600);
				}).catch(function () {
					// Keep UI silent if clipboard permission is denied.
				});
			});
		}
	}

	function initSelectionHelper() {
		var preview = document.getElementById("original-text-preview");
		var manualInput = document.getElementById("manual-term-input");
		if (!preview || !manualInput) {
			return;
		}
		var syncSelection = function () {
			if (!window.getSelection) {
				return;
			}
			var selection = window.getSelection();
			if (!selection) {
				return;
			}
			var selectedText = selection.toString().trim();
			if (selectedText.length > 0 && selectedText.length <= MAX_MANUAL_TERM_LENGTH) {
				manualInput.value = selectedText;
			}
		};
		preview.addEventListener("mouseup", syncSelection);
		preview.addEventListener("keyup", syncSelection);
	}

	document.addEventListener("DOMContentLoaded", function () {
		initThemeToggle();
		initCopyButtons();
		initSelectionHelper();
	});
}());
