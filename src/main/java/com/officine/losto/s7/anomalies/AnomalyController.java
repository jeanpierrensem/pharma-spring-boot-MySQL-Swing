package com.officine.losto.s7.anomalies;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Rattaché à {@code /api/pilotage/**} : mêmes droits que le tableau de bord. */
@RestController
@RequestMapping(value = "/api/pilotage/anomalies", produces = "application/json")
public class AnomalyController {

	public record AnomalyDto(
			String type, String category, String severity, LocalDate date, String subject, String reference,
			BigDecimal value, BigDecimal baseline, Double score) {
	}

	private final AnomalyService service;

	public AnomalyController(AnomalyService service) {
		this.service = service;
	}

	/** @param days fenêtre à contrôler, en jours (7 à 90, défaut 30) ; l'historique antérieur sert de référence */
	@GetMapping
	public List<AnomalyDto> list(@RequestParam(required = false) Integer days) {
		return service.detect(days).stream()
				.map(a -> new AnomalyDto(a.type().name(), a.type().category().name(), a.severity().name(), a.date(),
						a.subject(), a.reference(), a.value(), a.baseline(), a.score()))
				.toList();
	}
}
