package de.safeaiproxy.web;

import de.safeaiproxy.application.SessionNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.FlashMap;
import org.springframework.web.servlet.FlashMapManager;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.RequestContextUtils;

/**
 * Global MVC exception handler ensuring expired sessions and oversized uploads redirect gracefully
 * and unexpected errors never expose stack traces, exception messages, or sensitive plaintext.
 */
@ControllerAdvice
public class WorkbenchExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(WorkbenchExceptionHandler.class);

	@ExceptionHandler(SessionNotFoundException.class)
	public String handleSessionNotFound(RedirectAttributes redirectAttributes) {
		redirectAttributes.addFlashAttribute("flashWarning", WorkbenchController.EXPIRED_SESSION_MESSAGE_DE);
		return "redirect:/";
	}

	@ExceptionHandler(MaxUploadSizeExceededException.class)
	public String handleMaxUploadSizeExceeded(
			MaxUploadSizeExceededException ex,
			HttpServletRequest request,
			HttpServletResponse response
	) {
		log.warn("Rejected oversized upload ({})", ex.getClass().getSimpleName());
		FlashMap flashMap = RequestContextUtils.getOutputFlashMap(request);
		flashMap.put("flashWarning", WorkbenchController.PDF_TOO_LARGE_MESSAGE_DE);
		flashMap.setTargetRequestPath("/");
		FlashMapManager flashMapManager = RequestContextUtils.getFlashMapManager(request);
		if (flashMapManager != null) {
			flashMapManager.saveOutputFlashMap(flashMap, request, response);
		}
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
