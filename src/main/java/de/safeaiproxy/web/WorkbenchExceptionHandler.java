package de.safeaiproxy.web;

import de.safeaiproxy.application.SessionNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Global MVC exception handler ensuring expired sessions redirect gracefully and unexpected errors
 * never expose stack traces, exception messages, or sensitive plaintext.
 */
@ControllerAdvice
public class WorkbenchExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(WorkbenchExceptionHandler.class);

	@ExceptionHandler(SessionNotFoundException.class)
	public String handleSessionNotFound(RedirectAttributes redirectAttributes) {
		redirectAttributes.addFlashAttribute("flashWarning", WorkbenchController.EXPIRED_SESSION_MESSAGE_DE);
		return "redirect:/";
	}

	@ExceptionHandler(Exception.class)
	@ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
	public String handleUnexpectedException(Exception ex, Model model) {
		log.error("Unhandled web exception ({})", ex.getClass().getSimpleName());
		model.addAttribute(
				"errorMessage",
				"Es ist ein unerwarteter Fehler aufgetreten. Bitte versuchen Sie es erneut."
		);
		return "error";
	}
}
