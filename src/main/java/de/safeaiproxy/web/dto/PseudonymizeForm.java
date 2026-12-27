package de.safeaiproxy.web.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * Form DTO capturing the span indices selected by the user for pseudonymization.
 */
public class PseudonymizeForm {

	private List<Integer> selectedSpanIndices = new ArrayList<>();

	public List<Integer> getSelectedSpanIndices() {
		return selectedSpanIndices;
	}

	public void setSelectedSpanIndices(List<Integer> selectedSpanIndices) {
		this.selectedSpanIndices = selectedSpanIndices == null ? new ArrayList<>() : new ArrayList<>(selectedSpanIndices);
	}
}
