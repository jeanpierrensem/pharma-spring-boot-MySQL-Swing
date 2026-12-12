package com.officine.losto.s5.reappro.suggest;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping(value = "/api/reappro", produces = "application/json")
public class ReorderSuggestionController {

	private final ReorderSuggestionService service;

	public ReorderSuggestionController(ReorderSuggestionService service) {
		this.service = service;
	}

	/**
	 * @param historyDays fenêtre d'historique des ventes (7 à 365, défaut 90)
	 * @param leadTimeDays délai fournisseur en jours (0 à 90, défaut 7)
	 * @param seasonality tenir compte de la saisonnalité d'après l'an dernier (défaut : {@code officine.reorder.seasonality-enabled})
	 * @param includeOk    inclure aussi les produits qui n'ont pas besoin d'être commandés
	 */
	@GetMapping("/suggestions")
	public List<ReorderSuggestionDto> suggestions(
			@RequestParam(required = false) Integer historyDays,
			@RequestParam(required = false) Integer leadTimeDays,
			@RequestParam(defaultValue = "false") boolean includeOk,
			@RequestParam(required = false) Boolean seasonality) {
		return service.suggest(historyDays, leadTimeDays, includeOk, seasonality);
	}
}
