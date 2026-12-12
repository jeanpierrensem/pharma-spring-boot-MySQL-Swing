package com.officine.losto.s7.pilotage.abc;

import com.officine.losto.s7.pilotage.abc.AbcClassifier.Criterion;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/** Rattaché à {@code /api/pilotage/**} : mêmes droits que le tableau de bord. */
@RestController
@RequestMapping(value = "/api/pilotage/classification-abc", produces = "application/json")
public class AbcController {

	private final AbcService service;

	public AbcController(AbcService service) {
		this.service = service;
	}

	/**
	 * @param critere CA (défaut) ou MARGE
	 * @param seuilA  part cumulée (%) de la classe A, défaut {@code officine.abc.threshold-a}
	 * @param seuilB  part cumulée (%) de la classe B, défaut {@code officine.abc.threshold-b}
	 */
	@GetMapping
	public AbcClassifier.Result classify(
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dtDebut,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dtFin,
			@RequestParam(required = false) Long siteId,
			@RequestParam(defaultValue = "CA") Criterion critere,
			@RequestParam(required = false) Double seuilA,
			@RequestParam(required = false) Double seuilB) {
		return service.classify(dtDebut, dtFin, siteId, critere, seuilA, seuilB);
	}
}
